package tv.hearth.launcher.now

import android.graphics.Bitmap

/** What the remote can ask of whatever is playing. */
interface Controls {
    fun playPause()
    fun next()
    fun previous()
    fun open()

    /** Plays the queue entry [id]. */
    fun skipTo(id: Long) {}

    /** Jumps to [positionMillis] in the song. */
    fun seekTo(positionMillis: Long) {}

    /** Whether the app lets the remote jump within a song; if not, the arrows skip songs. */
    val canSeek: Boolean get() = false
}

/** How far a single press of Left or Right jumps within a song. */
const val SKIP_MILLIS = 15_000L

/**
 * What Left or Right does on the player, as on Apple TV: one press jumps 15 seconds, or goes to the next song when
 * fewer than 15 seconds are left (back: to the start of the song, or the one before, when fewer than 15 seconds
 * have played). A second press straight after the first goes to the next (or previous) song.
 */
fun arrowSkip(now: NowPlaying, forward: Boolean, doubleTap: Boolean, clockMillis: Long) {
    val controls = now.controls
    if (doubleTap || !controls.canSeek) {
        if (forward) controls.next() else controls.previous()
        return
    }
    val at = positionAt(now.positionMillis, now.updatedAt, now.speed, now.playing, now.durationMillis, clockMillis)
    val length = now.durationMillis
    if (forward) {
        if (length != null && length - at > SKIP_MILLIS) controls.seekTo(at + SKIP_MILLIS) else controls.next()
    } else {
        if (at > SKIP_MILLIS) controls.seekTo(at - SKIP_MILLIS) else controls.previous()
    }
}

/** One song in the app's queue. */
data class QueueEntry(val id: Long, val title: String, val artist: String)

data class NowPlaying(
    val packageName: String,
    val title: String,
    val artist: String,
    val art: Bitmap?,
    /** Where the picture is, for an app that gives an address rather than the picture. */
    val artUrl: String?,
    val playing: Boolean,
    val positionMillis: Long,
    /** When [positionMillis] was true, in milliseconds since the TV started. */
    val updatedAt: Long,
    val speed: Float,
    val durationMillis: Long?,
    val controls: Controls,
    val album: String? = null,
    /** What comes next, where the app shares its queue; empty where it does not. */
    val upNext: List<QueueEntry> = emptyList(),
)

/** One app's session, as far as choosing between them goes. */
data class Session(val packageName: String, val playing: Boolean, val paused: Boolean, val title: String?, val idleMillis: Long)

private const val PAUSED_STAYS_MILLIS = 10 * 60_000L

/**
 * Which session to show: the one playing; else one paused that was already showing or was paused a
 * short while ago. A film paused this morning is not "now playing".
 */
fun chooseSession(sessions: List<Session>, shown: String?): Int? {
    val named = sessions.withIndex().filter { !it.value.title.isNullOrBlank() }
    return (
        named.firstOrNull { it.value.playing }
            ?: named.firstOrNull { it.value.paused && (it.value.packageName == shown || it.value.idleMillis < PAUSED_STAYS_MILLIS) }
        )?.index
}

fun positionAt(position: Long, updatedAt: Long, speed: Float, playing: Boolean, duration: Long?, now: Long): Long {
    val moved = if (playing) position + ((now - updatedAt) * speed).toLong() else position
    return moved.coerceIn(0, duration ?: Long.MAX_VALUE)
}

/**
 * The sound leaves the speaker a moment after the player reports a position (the TV's mixer alone holds about
 * 90 ms, measured on a TCL), so what is heard now is a little behind [positionAt]. Words and hits drawn for the
 * song use this, so they land with what is heard rather than just before it.
 */
const val OUTPUT_LAG_MILLIS = 90L

fun heardPositionAt(position: Long, updatedAt: Long, speed: Float, playing: Boolean, duration: Long?, now: Long): Long =
    (positionAt(position, updatedAt, speed, playing, duration, now) - OUTPUT_LAG_MILLIS).coerceAtLeast(0)

/** "3:05", or "1:02:05" past an hour. */
fun clockText(millis: Long): String {
    val seconds = (millis / 1000).coerceAtLeast(0)
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
