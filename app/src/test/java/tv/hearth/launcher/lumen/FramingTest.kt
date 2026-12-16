package tv.hearth.launcher.lumen

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.hearth.launcher.now.Shades

class FramingTest {
    private val up = V(0f, 0f, 1f)

    @Test fun theMarble_isAlwaysInThePicture() {
        val random = java.util.Random(5)
        fun any(k: Float) = V((random.nextFloat() - 0.5f) * k, (random.nextFloat() - 0.5f) * k, (random.nextFloat() - 0.5f) * k)
        var out = 0
        repeat(4000) {
            val ball = any(1f)
            // An eye up to a metre and a half off, not straight over the marble, that looks somewhere near where the marble was.
            val eye = ball + V(0.5f + random.nextFloat(), random.nextFloat() - 0.5f, random.nextFloat() - 0.3f)
            val look = ball + any(2.2f)
            val at = Framing.keep(eye, look, up, 0.40f, 0.08f, ball)
            val place = Framing.place(eye, at, up, 0.40f, 0.08f, ball)
            if (place == null || abs(place.first) > 0.80f || abs(place.second) > 0.80f) out++
        }
        assertTrue("$out of 4000 out of the picture", out == 0)
    }

    @Test fun aMarbleThatIsWellIn_isLeftAlone() {
        val look = V(0f, 0.1f, 0f)
        assertTrue((Framing.keep(V(1f, 0f, 0.2f), look, up, 0.4f, 0f, V(0f, 0f, 0f)) - look).length < 1e-6f)
    }

    @Test fun theWords_areNeitherOfTheTracksColours() {
        fun gap(a: Float, b: Float) = abs(a - b).mod(360f).let { minOf(it, 360 - it) }
        for (mood in Mood.entries) {
            val s = Shades(mood.hues, bold = true)
            val p = s.paint().hue
            assertTrue("$mood $p against ${s.side(0).hue} and ${s.side(1).hue}", gap(p, s.side(0).hue) > 55 && gap(p, s.side(1).hue) > 55)
        }
        assertEquals(12f, Shades.Pearl.paint().hue, 0.1f)
    }
}
