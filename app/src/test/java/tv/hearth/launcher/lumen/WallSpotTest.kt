package tv.hearth.launcher.lumen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallSpotTest {
    @Test fun whateverTheLine_itIsWhollyOnTheScreen_andOffTheTitle() {
        for (across in listOf(0.1f, 0.5f, 0.94f)) for (down in listOf(0.2f, 0.4f, 0.92f)) {
            val size = WallSpot.size(across, down)
            val wide = size * across
            val high = size * down * WallSpot.TALL
            for ((x, y) in WallSpot.PLACES) {
                // With the little it may be carried from its place.
                assertTrue("$x $across", x - wide - 0.05f > -0.97f && x + wide + 0.05f < 0.97f)
                assertTrue("$y $down", y - high - 0.04f > -0.95f && y + high + 0.04f < 0.95f)
                // The title and its cover are at the top left.
                assertTrue(x - wide - 0.05f > -0.30f || y + high + 0.04f < 0.35f)
            }
        }
    }

    @Test fun itGoesWhereTheTrackIsNot() {
        // A track across the upper right.
        val things = FloatArray(30 * 3) { val k = it / 3; when (it % 3) { 0 -> -0.1f + k * 0.04f; 1 -> 0.46f; else -> 0.35f } }
        val hidden = WallSpot.hidden(things, 30, 0.45f, 0.3f)
        assertTrue("${hidden.toList()}", hidden[0] > 0.6f && hidden[1] < 0.1f)
        assertEquals(1, WallSpot.choose(hidden, 0, 0.08f))
        assertEquals(1, WallSpot.choose(hidden, -1, 0.08f))
    }

    @Test fun itStaysWhereItIs_forASmallGain() {
        assertEquals(1, WallSpot.choose(floatArrayOf(0.1f, 0.3f, 0.2f), 1, 0.35f))
        assertEquals(0, WallSpot.choose(floatArrayOf(0.1f, 0.3f, 0.2f), 1, 0.08f))
        assertEquals(0, WallSpot.choose(floatArrayOf(0f, 0f, 0f), -1, 0.08f))
    }
}
