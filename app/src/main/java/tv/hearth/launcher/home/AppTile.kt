package tv.hearth.launcher.home

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.hearth.launcher.apps.AppEntry
import tv.hearth.launcher.ui.Palette
import tv.hearth.launcher.ui.Pressable
import tv.hearth.launcher.ui.Type

/** An app's picture: its TV banner fills a tile; an icon sits in the middle of a plate. */
class Art(val image: Bitmap, val icon: Bitmap, val isBanner: Boolean)

fun loadArt(context: Context, app: AppEntry): Art? = runCatching {
    val pm = context.packageManager
    val component = ComponentName(app.key, app.activity)
    val icon = pm.getActivityIcon(component).render(192, 192)
    val banner = pm.getActivityBanner(component) ?: pm.getApplicationBanner(app.key)
    Art(banner?.render(320, 180) ?: icon, icon, banner != null)
}.getOrNull()

private fun Drawable.render(width: Int, height: Int): Bitmap =
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
        setBounds(0, 0, width, height)
        draw(Canvas(it))
    }

@Composable
fun rememberArt(app: AppEntry?): Art? {
    val context = LocalContext.current
    val art by produceState<Art?>(null, app?.key, app?.activity) {
        value = app?.let { withContext(Dispatchers.IO) { loadArt(context, it) } }
    }
    return art
}

private val TileShape = RoundedCornerShape(10.dp)

@Composable
fun AppTile(
    app: AppEntry,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    val art = rememberArt(app)
    Pressable(onClick, modifier.aspectRatio(16f / 9f), focusRequester = focusRequester, focusedScale = 1.12f, label = app.label) { state ->
        if (state.focused) onFocus()
        Box(
            Modifier.fillMaxSize()
                .shadow(if (state.focused) 18.dp else 0.dp, TileShape)
                .clip(TileShape)
                .background(Palette.FillStrong),
            contentAlignment = Alignment.Center,
        ) {
            when {
                art == null -> BasicText(
                    app.label, Modifier.padding(8.dp),
                    style = Type.Body.copy(textAlign = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                art.isBanner -> Image(art.image.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else -> Image(art.icon.asImageBitmap(), null, Modifier.fillMaxSize().padding(10.dp), contentScale = ContentScale.Fit)
            }
        }
    }
}
