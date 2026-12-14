package tv.hearth.launcher.backdrop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class BackdropColorsTest {
    private fun icon(argb: Long) = IntArray(64) { argb.toInt() }
    private fun r(c: Int) = c shr 16 and 0xFF
    private fun g(c: Int) = c shr 8 and 0xFF
    private fun b(c: Int) = c and 0xFF

    private fun luminance(c: Int): Double {
        fun lin(v: Int) = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * lin(r(c)) + 0.7152 * lin(g(c)) + 0.0722 * lin(b(c))
    }

    @Test fun colors_redIcon_givesRedDominantTop() {
        val top = backdropColors(icon(0xFFE50914)).top
        assertTrue(r(top) > 2 * g(top) && r(top) > 2 * b(top))
    }

    @Test fun colors_mostlyWhiteIconWithSomeBlue_takesTheBlue() {
        val pixels = IntArray(64) { if (it < 48) -1 else 0xFF1A73E8.toInt() }
        val top = backdropColors(pixels).top
        assertTrue(b(top) > r(top) + 30)
    }

    @Test fun colors_transparentOrGreyOrEmptyIcon_givesNeutral() {
        for (pixels in listOf(icon(0x00FF0000), icon(0xFF808080), IntArray(0))) {
            assertEquals(0xFF1C1C1E.toInt(), backdropColors(pixels).top)
        }
    }

    @Test fun colors_whiteOrYellowIcon_keepsWhiteTextReadable() {
        for (argb in listOf(0xFFFFFFFF, 0xFFFFD60A, 0xFF00FFC8)) {
            val c = backdropColors(icon(argb))
            assertTrue(luminance(c.top) <= 0.183)
            assertTrue(luminance(c.bottom) <= 0.183)
        }
    }
}
