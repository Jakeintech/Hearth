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
        onChange(index?.let { describe(watched[it], seen[it]) })
    }

    private fun describe(controller: MediaController, session: Session): NowPlaying {
        val metadata = controller.metadata!!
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

    override fun open() {
        val opened = runCatching { controller.sessionActivity!!.send() }.isSuccess
        if (!opened) {
            context.packageManager.getLeanbackLaunchIntentForPackage(controller.packageName)
                ?.let { runCatching { context.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
    }
}
