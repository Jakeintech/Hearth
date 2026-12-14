package tv.hearth.launcher.saver

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.format.DateFormat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tv.hearth.launcher.ui.Type
import java.util.Date

private const val SHOWN_MILLIS = 20_000
private const val FADE_MILLIS = 2_000
private const val FOLDER = "saver"

fun saverImages(context: Context): List<String> = context.assets.list(FOLDER).orEmpty().sorted()

fun loadSaverImage(context: Context, name: String): Bitmap? =
    runCatching { context.assets.open("$FOLDER/$name").use(BitmapFactory::decodeStream) }.getOrNull()

/** The bundled photographs, one after another, each drifting slowly closer, with the time. */
@Composable
fun Saver() {
    val context = LocalContext.current
    val images = remember { saverImages(context) }
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (images.size > 1) {
            delay(SHOWN_MILLIS.toLong())
            index = (index + 1) % images.size
        }
    }
    val time by produceState("") {
        while (true) {
            value = DateFormat.getTimeFormat(context).format(Date())
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Crossfade(images.getOrNull(index), Modifier.fillMaxSize(), tween(FADE_MILLIS), label = "saver") { name ->
            val picture by produceState<Bitmap?>(null, name) {
                value = name?.let { withContext(Dispatchers.IO) { loadSaverImage(context, it) } }
            }
            val zoom = remember { Animatable(1f) }
            LaunchedEffect(picture) {
                if (picture != null) zoom.animateTo(1.08f, tween(SHOWN_MILLIS + FADE_MILLIS, easing = LinearEasing))
            }
            picture?.let {
                Image(
                    it.asImageBitmap(), null,
                    Modifier.fillMaxSize().graphicsLayer { scaleX = zoom.value; scaleY = zoom.value },
                    contentScale = ContentScale.Crop,
                )
            }
        }
        BasicText(time, Modifier.align(Alignment.BottomEnd).padding(48.dp), style = Type.SmallClock.copy(fontSize = 28.sp))
    }
}
