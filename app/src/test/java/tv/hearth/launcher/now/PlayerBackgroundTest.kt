package tv.hearth.launcher.now

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Each background is really drawn, in software: it finds a drawing call an older Android lacks, not a slow or wrong picture. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-mdpi")
class PlayerBackgroundTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val cover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
        eraseColor(0xFFB03A2E.toInt())
        for (x in 0 until 32) for (y in 0 until 64) setPixel(x, y, 0xFF2E6FB0.toInt())
    }

    @Test fun everyBackground_draws() {
        // Its loops run for ever, so the clock is moved by hand.
        rule.mainClock.autoAdvance = false
        var style by mutableStateOf(PlayerStyle.Colours)
        rule.setContent {
            PlayerBackground(style, cover, cover, seed = 7, playing = true, animated = true, colours = NowColours.Neutral, modifier = Modifier.fillMaxSize())
        }
        for (next in PlayerStyle.entries) {
            rule.runOnUiThread { style = next }
            rule.mainClock.advanceTimeBy(400)
            val drawn = rule.runOnUiThread {
                val view = rule.activity.window.decorView
                Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            }
            val pixels = IntArray(drawn.width * drawn.height).also { drawn.getPixels(it, 0, drawn.width, 0, 0, drawn.width, drawn.height) }
            assertTrue("$next drew nothing", pixels.toSet().size > 1)
        }
    }
}
