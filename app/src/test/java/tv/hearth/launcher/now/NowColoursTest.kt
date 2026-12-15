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

    private fun rgb(h: Float, s: Float, v: Float) = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))
    private fun gap(a: Float, b: Float) = Math.abs(a - b).let { if (it > 180) 360 - it else it }
    private fun walk(s: Shades) = (0 until 12).flatMap { row -> (0..4).map { s.tone(row, it / 4f) } }

    @Test fun anOrangeSkyOverDarkTrees_isLitInOranges_notInGreens() {
        // Sky two thirds, dusky mauve cloud a fifth, dark green leaves the rest.
        val s = shadesOf(IntArray(300) { if (it < 200) rgb(30f, 0.7f, 0.85f) else if (it < 260) rgb(22f, 0.35f, 0.5f) else rgb(110f, 0.6f, 0.2f) })
        assertTrue("${s.hues}", s.hues.size == 1)
        for (t in walk(s)) assertTrue("$t", t.hue in 8f..46f)
        // The colours of the words and the other backgrounds leave the leaves out as well.
        val trio = coloursOf(IntArray(300) { if (it < 200) rgb(30f, 0.7f, 0.85f) else if (it < 260) rgb(22f, 0.35f, 0.5f) else rgb(110f, 0.6f, 0.2f) }).trio
        assertTrue("${trio.map(::hue)}", trio.none { hue(it) in 75f..170f })
        // Variations, not one flat colour.
        assertTrue(walk(s).distinct().size >= 5)
        assertTrue(walk(s).maxOf { it.lightness } - walk(s).minOf { it.lightness } > 0.1f)
    }

    @Test fun aCoverOfTwoColours_usesBoth_andNothingBetweenThem() {
        val s = shadesOf(IntArray(200) { if (it < 120) rgb(25f, 0.9f, 1f) else rgb(220f, 0.8f, 0.9f) })
        assertTrue(walk(s).any { gap(it.hue, 25f) < 20f } && walk(s).any { gap(it.hue, 220f) < 20f })
        for (t in walk(s)) assertTrue("$t", gap(t.hue, 25f) < 22f || gap(t.hue, 220f) < 22f)
        // The stronger colour leads: every other row is its own.
        assertTrue((0..8 step 2).all { gap(s.tone(it, 0.5f).hue, 25f) < 22f })
    }

    @Test fun alongARow_neighboursAreRelated() {
        val s = shadesOf(IntArray(100) { rgb(350f, 0.8f, 0.9f) })
        for (row in 0 until 6) for (k in 0 until 4) assertTrue(gap(s.tone(row, k / 4f).hue, s.tone(row, (k + 1) / 4f).hue) < 12f)
    }

    @Test fun aGreyCover_isLitInPearl() {
        for (t in walk(shadesOf(IntArray(100) { 0xFF909090.toInt() }))) assertTrue("$t", t.saturation < 0.2f && t.lightness > 0.6f)
    }

    @Test fun aPaleCover_staysSofterThanAVividOne() {
        fun most(v: Float) = walk(shadesOf(IntArray(100) { rgb(200f, v, 0.95f) })).maxOf { it.saturation }
        assertTrue(most(0.35f) < most(0.95f))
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
