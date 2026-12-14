package tv.hearth.launcher.home

import android.content.ComponentName
import android.util.DisplayMetrics
import android.graphics.drawable.VectorDrawable
import android.content.pm.PackageManager
import tv.hearth.launcher.ui.LocalReducedMotion
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import tv.hearth.launcher.ui.smoothBorder
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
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
import androidx.compose.ui.graphics.Color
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
    val icon = pm.getActivityIcon(component).render(384, 384)
    val banner = sharpBanner(pm, component) ?: pm.getActivityBanner(component) ?: pm.getApplicationBanner(app.key)
    // Hardware copies reach the GPU on this thread, so no frame waits for an upload.
    fun Bitmap.uploaded() = copy(Bitmap.Config.HARDWARE, false) ?: this
    Art(
        (banner?.let {
            val width = bannerWidth(it.pixels(), vector = it is VectorDrawable)
            it.render(width, width * 9 / 16)
        } ?: icon).uploaded(),
        icon, banner != null,
    )
}.getOrNull()

/**
 * The picture for the large card behind Home, kept apart from the tile's: a small banner blurs when
 * it is shown that big, so an app with a large icon gets that there instead. An app with neither
 * gets its banner, at its own size.
 */
fun loadHero(context: Context, app: AppEntry): Bitmap? = runCatching {
    val pm = context.packageManager
    val component = ComponentName(app.key, app.activity)
    val banner = sharpBanner(pm, component) ?: pm.getActivityBanner(component) ?: pm.getApplicationBanner(app.key)
    val icon = sharpIcon(pm, component) ?: pm.getActivityIcon(component)
    val size = iconPixels(icon.pixels(), scalable = icon is VectorDrawable || icon is AdaptiveIconDrawable)
    val fills = banner != null && bannerFillsCard(banner.pixels(), banner is VectorDrawable)
    val picture = if (banner == null || cardTakesIcon(fills, hasBanner = true, iconPixels = size)) {
        icon.render(size, size)
    } else {
        val width = bannerWidth(banner.pixels(), vector = banner is VectorDrawable)
        banner.render(width, width * 9 / 16)
    }
    picture.copy(Bitmap.Config.HARDWARE, false) ?: picture
}.getOrNull()

@Composable
fun rememberHero(app: AppEntry?): Bitmap? {
    val context = LocalContext.current
    val hero by produceState<Bitmap?>(null, app?.key, app?.activity) {
        value = app?.let { withContext(Dispatchers.IO) { loadHero(context, it) } }
    }
    return hero
}

private fun sharpIcon(pm: PackageManager, component: ComponentName): Drawable? = runCatching {
    val activity = pm.getActivityInfo(component, 0)
    val id = activity.iconResource
    if (id == 0) null else pm.getResourcesForApplication(activity.applicationInfo)
        .getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null)
}.getOrNull()

/** The pixels a picture really has: its reported size is scaled to the screen's density. */
private fun Drawable.pixels(): Int = (this as? BitmapDrawable)?.bitmap?.width ?: intrinsicWidth

/** 380 pixels is the card at its full height. */
fun cardTakesIcon(bannerFills: Boolean, hasBanner: Boolean, iconPixels: Int): Boolean =
    !hasBanner || (!bannerFills && iconPixels >= 380)

fun bannerFillsCard(pixels: Int, vector: Boolean): Boolean = vector || pixels >= 640

fun iconPixels(pixels: Int, scalable: Boolean): Int = if (scalable) 512 else pixels.coerceIn(1, 512)

/** The largest banner the app carries: Android otherwise hands a TV the small one. */
private fun sharpBanner(pm: PackageManager, component: ComponentName): Drawable? = runCatching {
    val activity = pm.getActivityInfo(component, 0)
    val id = activity.banner.takeIf { it != 0 } ?: activity.applicationInfo.banner
    if (id == 0) null else pm.getResourcesForApplication(activity.applicationInfo)
        .getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null)
}.getOrNull()

/** The width to draw a banner at: what the app ships, from a tile's worth up to the big card's. */
fun bannerWidth(intrinsic: Int, vector: Boolean): Int = if (vector) 720 else intrinsic.coerceIn(320, 720)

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

private val TileShape = RoundedCornerShape(14.dp)

@Composable
fun AppTile(
    app: AppEntry,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onLongClick: (() -> Unit)? = null,
    moving: Boolean = false,
    /** A folder's apps, for the little pictures on its tile; null for an app. */
    inside: List<AppEntry>? = null,
) {
    val art = rememberArt(app.takeIf { inside == null })
    // A held tile rocks, as on tvOS. With motion reduced it keeps still and takes an outline.
    val still = LocalReducedMotion.current
    val rock = remember { Animatable(0f) }
    LaunchedEffect(moving, still) {
        if (moving && !still) {
            rock.animateTo(1.2f, tween(90))
            rock.animateTo(-1.2f, infiniteRepeatable(tween(180, easing = LinearEasing), RepeatMode.Reverse))
        } else {
            rock.snapTo(0f)
        }
    }
    Pressable(
        onClick, modifier.aspectRatio(5f / 3f),
        onLongClick = onLongClick, focusRequester = focusRequester, focusedScale = 1.21f, label = app.label,
    ) { state ->
        if (state.focused) onFocus()
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { rotationZ = rock.value }
                .shadow(if (state.focused) 18.dp else 0.dp, TileShape)
                .clip(TileShape)
                .background(Color(0xFF3A3A3C))
                .then(if (moving && still) Modifier.smoothBorder(3.dp, Palette.Focus, 14.dp) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            when {
                inside != null -> FolderPicture(inside)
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

/** Up to nine of a folder's apps, three across, as on tvOS. */
@Composable
private fun FolderPicture(apps: List<AppEntry>) {
    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (row in 0 until 3) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (column in 0 until 3) {
                    val art = rememberArt(apps.getOrNull(row * 3 + column))
                    Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(3.dp))) {
                        art?.let {
                            Image(it.image.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                }
            }
        }
    }
}
