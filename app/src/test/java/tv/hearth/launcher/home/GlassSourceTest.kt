package tv.hearth.launcher.home

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import tv.hearth.launcher.backdrop.BackdropColors

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassSourceTest {
    private val colors = BackdropColors(0xFF800000.toInt(), 0xFF000000.toInt())

    @Test fun glassSource_isTiny_whateverThePicture() {
        val big = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        for (source in listOf(glassSource(big, colors), glassSource(null, colors))) {
            assertEquals(120, source.width)
            assertEquals(68, source.height)
        }
    }

    @Test fun glassSource_withoutAPicture_followsTheBackdropColours() {
        val source = glassSource(null, colors)
        val top = source.getPixel(60, 0) shr 16 and 0xFF
        val bottom = source.getPixel(60, 67) shr 16 and 0xFF
        assertEquals(true, top > 100 && bottom < 30)
    }
}
