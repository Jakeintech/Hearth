package tv.hearth.launcher.ui

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SmoothCornersTest {
    @Test fun smoothRectPath_staysInsideItsRect() {
        val b = smoothRectPath(Rect(0f, 0f, 200f, 100f), 24f).getBounds()
        assertTrue("$b", b.left >= -0.5f && b.top >= -0.5f && b.right <= 200.5f && b.bottom <= 100.5f)
        assertTrue("$b", b.width > 199f && b.height > 99f)
    }
}
