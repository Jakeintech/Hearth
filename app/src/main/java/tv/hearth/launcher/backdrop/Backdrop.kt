package tv.hearth.launcher.backdrop

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import tv.hearth.launcher.apps.AppEntry

private data class Scene(val app: AppEntry?, val icon: Bitmap?, val image: File?)

/** What fills the screen behind Home: the owner's picture, or colours and art made from the icon. */
@Composable
fun Backdrop(app: AppEntry?, icon: Bitmap?, image: File?, modifier: Modifier = Modifier) {
    Crossfade(Scene(app, icon, image), modifier.fillMaxSize(), tween(400), label = "backdrop") { scene ->
        val picture by produceState<Bitmap?>(null, scene.image, scene.image?.lastModified()) {
            value = scene.image?.let { withContext(Dispatchers.IO) { decodeBackdrop(it) } }
        }
        picture?.let {
            Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } ?: Generated(scene.icon)
    }
}

@Composable
private fun Generated(icon: Bitmap?) {
    val colors = remember(icon) { backdropColors(icon?.samples() ?: IntArray(0)) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(colors.top), Color(colors.bottom))))) {
        if (icon != null) {
            Image(
                icon.asImageBitmap(), null,
                Modifier.align(Alignment.TopEnd).padding(top = 48.dp, end = 80.dp).size(280.dp).alpha(0.35f),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

/** A 32 by 32 reading of the icon: enough for its colour, cheap on every focus move. */
private fun Bitmap.samples(): IntArray {
    val soft = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
    val small = Bitmap.createScaledBitmap(soft, 32, 32, true)
    return IntArray(32 * 32).also { small.getPixels(it, 0, 32, 0, 0, 32, 32) }
}
