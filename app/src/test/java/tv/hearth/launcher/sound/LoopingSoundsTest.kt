package tv.hearth.launcher.sound

import android.os.Handler
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/** The scroll sound is a loop: it runs while the remote is moving and fades once it stops. */
@RunWith(RobolectricTestRunner::class)
class LoopingSoundsTest {
    private val log = mutableListOf<String>()
    private var on = true
    private val speaker = object : Speaker {
        override fun play(name: String, loop: Boolean): Int { log += if (loop) "loop $name" else "once $name"; return 7 }
        override fun volume(stream: Int, level: Float) { log += "volume %.2f".format(level) }
        override fun stop(stream: Int) { log += "stop" }
    }
    private var now = 0L
    private val sounds = LoopingSounds(speaker, Handler(Looper.getMainLooper()), { on }, { now })

    private fun pass(millis: Long) {
        now += millis
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
    }

    @Test fun movingOn_keepsOneLoopGoing_thenItFadesAndStops() {
        sounds.moved(); pass(100); sounds.moved(); pass(100); sounds.moved()
        assertEquals(1, log.count { it == "loop scroll" })
        assertEquals(0, log.count { it == "stop" })
        pass(1_000)
        assertEquals(listOf("volume 0.60", "volume 0.25", "stop"), log.takeLast(3))
        sounds.moved()
        assertEquals("loop scroll", log.last())
    }

    @Test fun choosingAndGoingBack_playOnce_andNothingPlaysWhenSoundsAreOff() {
        sounds.selected(); sounds.back()
        assertEquals(listOf("once select", "once back"), log)
        on = false; log.clear()
        sounds.moved(); sounds.selected(); sounds.back()
        assertEquals(emptyList<String>(), log)
    }

    @Test fun focusArrivingAsAScreenOpens_isNotAMove() {
        sounds.hush(500)
        sounds.moved()
        assertEquals(emptyList<String>(), log)
        pass(600); sounds.moved()
        assertEquals("loop scroll", log.last())
    }
}
