package tv.hearth.launcher.now

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class MelodyTest {
    /** What is heard of a note with a few overtones, over captures that lie over one another as the TV's do. */
    private fun hear(midi: Int, beside: Double = 0.0): Tune? {
        val hz = 440 * Math.pow(2.0, (midi - 69) / 12.0)
        val m = Melody()
        for (n in 0 until 60) {
            val from = n * 432
            m.hear(ByteArray(Ear.SAMPLES) { i ->
                val t = (from + i) / 48_000.0
                val v = (1..4).sumOf { h -> sin(2 * PI * hz * h * t) / (h * 1.4) } + beside * sin(2 * PI * 61 * t)
                (128 + 45 * v / (1 + beside)).toInt().coerceIn(0, 255).toByte()
            }, 1f, 432 / 48_000f)
        }
        return m.tune
    }

    @Test fun itNamesTheNote_lowAndHigh() {
        for (midi in listOf(52, 57, 60, 64, 69, 72, 76, 81)) {
            val t = hear(midi)
            assertTrue("$midi heard as ${t?.midi}", t != null && abs(t.midi - midi) <= 1)
        }
    }

    @Test fun aBassUnderneath_doesNotHideIt() {
        for (midi in listOf(60, 67, 74)) assertTrue("$midi as ${hear(midi, 0.8)?.midi}", abs((hear(midi, 0.8)?.midi ?: 0) - midi) <= 1)
    }
}
