package tv.hearth.launcher.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.staticCompositionLocalOf
import tv.hearth.launcher.settings.HearthSettings

interface Sounds {
    fun moved()

    /** True if a sound was played, so the caller need not fall back to the TV's own click. */
    fun selected(): Boolean

    fun back()
}

object Silent : Sounds {
    override fun moved() = Unit
    override fun selected() = false
    override fun back() = Unit
}

val LocalSounds = staticCompositionLocalOf<Sounds> { Silent }

/** Plays a named sound. [play] returns a stream to steer, or 0 if there is no such sound. */
interface Speaker {
    fun play(name: String, loop: Boolean): Int
    fun volume(stream: Int, level: Float)
    fun stop(stream: Int)
}

private const val HOLD_MILLIS = 260L
private const val STEP_MILLIS = 45L

/** The scroll sound is a loop, held while the remote keeps moving and faded once it stops. */
class LoopingSounds(
    private val speaker: Speaker,
    private val handler: Handler,
    private val enabled: () -> Boolean,
    private val now: () -> Long = SystemClock::elapsedRealtime,
) : Sounds {
    private var stream = 0
    private var quietUntil = 0L

    private val fade = Runnable { fadeTo(listOf(0.6f, 0.25f)) }

    /** Focus landing as a screen opens is not a move. */
    fun hush(millis: Long) {
        quietUntil = now() + millis
    }

    override fun moved() {
        if (!enabled() || now() < quietUntil) return
        handler.removeCallbacksAndMessages(this)
        handler.removeCallbacks(fade)
        if (stream == 0) stream = speaker.play("scroll", loop = true) else speaker.volume(stream, 1f)
        handler.postDelayed(fade, HOLD_MILLIS)
    }

    private fun fadeTo(levels: List<Float>) {
        if (stream == 0) return
        val level = levels.firstOrNull()
        if (level == null) {
            speaker.stop(stream)
            stream = 0
        } else {
            speaker.volume(stream, level)
            handler.postAtTime({ fadeTo(levels.drop(1)) }, this, SystemClock.uptimeMillis() + STEP_MILLIS)
        }
    }

    override fun selected(): Boolean = enabled() && speaker.play("select", loop = false) != 0

    override fun back() {
        if (enabled()) speaker.play("back", loop = false)
    }
}

/**
 * The sounds in assets/sounds, if the build has any: scroll.wav, select.wav and back.wav. The
 * project ships none, so that everyone brings sounds they have the right to use.
 */
private class PoolSpeaker(context: Context) : Speaker {
    private val pool = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val ids = listOf("scroll", "select", "back").mapNotNull { name ->
        runCatching { context.assets.openFd("sounds/$name.wav").use { name to pool.load(it, 1) } }.getOrNull()
    }.toMap()

    override fun play(name: String, loop: Boolean): Int =
        ids[name]?.let { pool.play(it, 1f, 1f, 1, if (loop) -1 else 0, 1f) } ?: 0

    override fun volume(stream: Int, level: Float) = pool.setVolume(stream, level, level)

    override fun stop(stream: Int) = pool.stop(stream)
}

private var shared: LoopingSounds? = null

/** Hearth's own switch, not the TV's "system sounds", which some TVs ship turned off. */
fun soundsWanted(context: Context): Boolean = HearthSettings(context).sounds

/** One per process. */
fun appSounds(context: Context): LoopingSounds = shared ?: context.applicationContext.let { app ->
    LoopingSounds(
        PoolSpeaker(app), Handler(Looper.getMainLooper()),
        { soundsWanted(app) },
    ).also { shared = it }
}
