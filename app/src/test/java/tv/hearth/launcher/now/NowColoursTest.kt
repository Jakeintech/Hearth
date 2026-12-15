package tv.hearth.launcher.now

import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NowColoursTest {
    private fun hue(color: androidx.compose.ui.graphics.Color): Float =
        FloatArray(3).also { android.graphics.Color.colorToHSV(color.toArgb(), it) }[0]

    @Test fun aCoverOfOrangeAndBlue_givesOrangeFirst_thenBlue() {
        val pixels = IntArray(100) { if (it < 60) 0xFFFF7A1A.toInt() else if (it < 90) 0xFF2255DD.toInt() else 0xFF808080.toInt() }
        val colours = coloursOf(pixels)
        assertTrue("accent ${hue(colours.accent)}", hue(colours.accent) in 15f..40f)
        assertTrue("second ${hue(colours.second)}", hue(colours.second) in 215f..235f)
    }

    @Test fun aGreyCover_getsTheSilverNeutral() {
        val colours = coloursOf(IntArray(100) { 0xFF909090.toInt() })
        assertEquals(NowColours.Neutral.accent, colours.accent)
        assertEquals(NowColours.Neutral.second, colours.second)
    }

    @Test fun oneHueOnly_stillGivesThreeDifferentColours() {
        val colours = coloursOf(IntArray(100) { 0xFFE03060.toInt() })
        assertTrue(colours.trio.distinct().size == 3)
    }

    @Test fun energy_isLowInAGap_andHigherWhereTheWordsAreDense() {
        val lines = listOf(
            Lyric(0, "one two three four"), Lyric(2_000, "five six seven eight nine"), Lyric(4_000, "ten eleven twelve thirteen"),
            Lyric(6_000, ""), Lyric(30_000, "late line"),
        )
        assertEquals(0.2f, energyAt(lines, 9_000), 0.001f)
        assertTrue(energyAt(lines, 1_000) > 0.6f)
        assertEquals(0.7f, energyAt(emptyList(), 5_000), 0.001f)
    }
}
