package tv.hearth.launcher.now

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** Watches what apps are playing. Says nothing, ever, without the owner's notification access. */
class NowSource(private val context: Context, private val onChange: (NowPlaying?) -> Unit) {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, NowListenerService::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var watched: List<MediaController> = emptyList()
    private var shown: String? = null

    /** What was last said to be playing. */
    private var last: NowPlaying? = null

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onSessionDestroyed() = publish()
    }
    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { watch(it.orEmpty()) }

    fun start() {
        stop()
        runCatching {
            manager.addOnActiveSessionsChangedListener(sessions, listener, handler)
            watch(manager.getActiveSessions(listener))
        }.onFailure { onChange(null) }
    }

    fun stop() {
        runCatching { manager.removeOnActiveSessionsChangedListener(sessions) }
        watched.forEach { it.unregisterCallback(callback) }
        watched = emptyList()
    }

    private fun watch(controllers: List<MediaController>) {
        watched.forEach { it.unregisterCallback(callback) }
        watched = controllers
        watched.forEach { it.registerCallback(callback, handler) }
        publish()
    }

    private fun publish() {
        val now = SystemClock.elapsedRealtime()
        val seen = watched.map { controller ->
            val state = controller.playbackState
            Session(
                controller.packageName,
                playing = state?.state == PlaybackState.STATE_PLAYING || state?.state == PlaybackState.STATE_BUFFERING,
                paused = state?.state == PlaybackState.STATE_PAUSED,
                title = controller.metadata?.title(),
                idleMillis = now - (state?.lastPositionUpdateTime ?: 0),
            )
        }
        val index = chooseSession(seen, shown)
        shown = index?.let { seen[it].packageName }
        val next = index?.let { i ->
            believed(last, describe(watched[i], seen[i]), watched[i].playbackState?.state == PlaybackState.STATE_BUFFERING, SystemClock.elapsedRealtime())
        }
        last = next
        onChange(next)
    }

    private fun describe(controller: MediaController, session: Session): NowPlaying {
        val metadata = controller.metadata!!
        // Developer aid: `adb shell setprop log.tag.HearthNow DEBUG` shows what an app's session gives.
        if (android.util.Log.isLoggable("HearthNow", android.util.Log.DEBUG)) {
            val shown = metadata.keySet().sorted().joinToString("; ") { key ->
                "$key=" + (metadata.getText(key)?.toString()?.take(60) ?: metadata.getLong(key).takeIf { it != 0L } ?: if (metadata.getBitmap(key) != null) "<bitmap>" else "?")
            }
            android.util.Log.d("HearthNow", "${controller.packageName} metadata: $shown")
            android.util.Log.d("HearthNow", "${controller.packageName} extras: ${controller.extras?.keySet()} queue=${controller.queue?.size} actions=${controller.playbackState?.actions}")
        }
        val state = controller.playbackState
        val app = runCatching {
            context.packageManager.run { getApplicationLabel(getApplicationInfo(controller.packageName, 0)).toString() }
        }.getOrDefault("")
        return NowPlaying(
            controller.packageName,
            session.title!!,
            metadata.text(MediaMetadata.METADATA_KEY_ARTIST) ?: metadata.text(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: app,
            art = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON),
            artUrl = metadata.text(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                ?: metadata.text(MediaMetadata.METADATA_KEY_ART_URI)
                ?: metadata.text(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI),
            playing = session.playing,
            positionMillis = state?.position?.coerceAtLeast(0) ?: 0,
            updatedAt = state?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime(),
            speed = state?.playbackSpeed ?: 0f,
            durationMillis = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION).takeIf { it > 0 },
            controls = SessionControls(context, controller),
            album = metadata.text(MediaMetadata.METADATA_KEY_ALBUM),
            upNext = upNext(controller, state),
        )
    }
}

private fun MediaMetadata.text(key: String): String? = getText(key)?.toString()?.takeIf { it.isNotBlank() }

private fun MediaMetadata.title(): String? =
    text(MediaMetadata.METADATA_KEY_TITLE) ?: text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)

private data class SessionControls(private val context: Context, private val controller: MediaController) : Controls {
    override fun playPause() {
        if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) controller.transportControls.pause()
        else controller.transportControls.play()
    }

    override fun next() = controller.transportControls.skipToNext()

    override fun previous() = controller.transportControls.skipToPrevious()

    override fun skipTo(id: Long) = controller.transportControls.skipToQueueItem(id)

    override fun seekTo(positionMillis: Long) = controller.transportControls.seekTo(positionMillis)

    override val canSeek: Boolean get() = (controller.playbackState?.actions ?: 0L) and PlaybackState.ACTION_SEEK_TO != 0L

    /**
     * Opens the app the way its tile does. A session's own "open" link is tried last: apps such as
     * Spotify give one that reports success and shows nothing on a TV.
     */
    override fun open() {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(controller.packageName) ?: pm.getLaunchIntentForPackage(controller.packageName)
        val opened = intent != null && runCatching {
            context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
        }.isSuccess
        if (!opened) runCatching { controller.sessionActivity?.send() }
    }
}

/** The entries after the one playing; all of them if the app does not say which is playing. */
private fun upNext(controller: MediaController, state: PlaybackState?): List<QueueEntry> {
    val queue = controller.queue.orEmpty()
    val at = queue.indexOfFirst { it.queueId == state?.activeQueueItemId }
    return queue.drop(at + 1).mapNotNull { item ->
        val title = item.description.title?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        QueueEntry(item.queueId, title, item.description.subtitle?.toString().orEmpty())
    }.take(12)
}
