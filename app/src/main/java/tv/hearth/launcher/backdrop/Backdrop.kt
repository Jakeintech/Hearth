package tv.hearth.launcher.backdrop

import android.graphics.Bitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import android.graphics.Canvas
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import tv.hearth.launcher.apps.AppEntry

private data class Scene(val app: AppEntry?, val art: Bitmap?, val icon: Bitmap?, val image: File?)

/** What fills the screen behind Home: the owner's picture, or colours and art made from the icon. */
@Composable
fun Backdrop(
    app: AppEntry?,
    art: Bitmap?,
    icon: Bitmap?,
    image: File?,
    modifier: Modifier = Modifier,
    /** A chosen wallpaper, which stands behind every app. */
    wallpaper: Bitmap? = null,
) {
    if (wallpaper != null) {
        Crossfade(wallpaper, modifier.fillMaxSize(), tween(400), label = "wallpaper") {
            Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        return
    }
    Crossfade(Scene(app, art, icon, image), modifier.fillMaxSize(), tween(400), label = "backdrop") { scene ->
        val picture by produceState<Bitmap?>(null, scene.image, scene.image?.lastModified()) {
            value = scene.image?.let { withContext(Dispatchers.IO) { decodeBackdrop(it) } }
        }
        picture?.let {
            Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } ?: Generated(scene.art, scene.icon)
    }
}

/** The big card's height in dp: full size only when the picture has the pixels for it. */
fun cardHeight(pixels: Int, density: Float): Float = minOf(190f, pixels * 1.3f / density)

@Composable
private fun Generated(art: Bitmap?, icon: Bitmap?) {
    val colors = remember(icon) { backdropColors(icon?.samples() ?: IntArray(0)) }
    // The icon shrunk to a few pixels and stretched back is a soft wash of its colours.
    val bloom = remember(icon) { icon?.bloom()?.asImageBitmap() }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(colors.top), Color(colors.bottom))))) {
        if (bloom != null) {
            Image(
                bloom, null,
                Modifier.align(Alignment.TopCenter).offset(y = (-100).dp).size(640.dp).alpha(0.55f),
                contentScale = ContentScale.FillBounds,
                filterQuality = FilterQuality.High,
            )
        }
        if (art != null) {
            val shape = RoundedCornerShape(20.dp)
            Image(
                art.asImageBitmap(), null,
                Modifier.align(Alignment.TopCenter).padding(top = 100.dp)
                    .height(cardHeight(art.height, LocalDensity.current.density).dp).aspectRatio(art.width.toFloat() / art.height)
                    .shadow(28.dp, shape).clip(shape),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

/** A few pixels inside a clear ring, so that stretched up its edges fade to nothing. */
private fun Bitmap.bloom(): Bitmap {
    val soft = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
    var bloom = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawBitmap(Bitmap.createScaledBitmap(soft, 4, 4, true), 3f, 3f, null)
    }
    // Stretching in steps rounds off the squares a single jump would leave.
    for (size in intArrayOf(20, 40, 80)) bloom = Bitmap.createScaledBitmap(bloom, size, size, true)
    return bloom
}

/** A 32 by 32 reading of the icon: enough for its colour, cheap on every focus move. */
fun Bitmap.samples(): IntArray {
    val soft = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
    val small = Bitmap.createScaledBitmap(soft, 32, 32, true)
    return IntArray(32 * 32).also { small.getPixels(it, 0, 32, 0, 0, 32, 32) }
}
