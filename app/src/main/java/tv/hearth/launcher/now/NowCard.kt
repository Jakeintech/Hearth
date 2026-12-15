package tv.hearth.launcher.now

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import tv.hearth.launcher.R
import tv.hearth.launcher.shelf.PosterImages
import tv.hearth.launcher.shelf.ProgressBar
import tv.hearth.launcher.ui.Pressable
import tv.hearth.launcher.ui.Type

/**
 * What is playing, on frosted glass tinted by its own artwork. The frost is the artwork shrunk to a
 * few pixels and stretched back: it reads as a heavy blur and costs one small picture per song.
 */
@Composable
fun NowCard(now: NowPlaying, width: Dp, requester: FocusRequester?, modifier: Modifier = Modifier, onOpen: (() -> Unit)? = null) {
    val art = rememberNowArt(now, 200)
    val frost = remember(art) { art?.let { BitmapShader(it.frost(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) } }
    val matrix = remember { Matrix() }
    val clock = rememberNowClock(now)
    val label = stringResource(R.string.now_playing, now.title)
    // Control Center is narrow: a smaller picture, and a long title slides past.
    val narrow = width < 250.dp
    Pressable(
        onOpen ?: now.controls::playPause, modifier.size(width, 76.dp),
        onLongClick = now.controls::open, focusRequester = requester, focusedScale = 1.06f, label = label,
    ) { press ->
        Row(
            Modifier.fillMaxSize().drawBehind {
                val corner = CornerRadius(18.dp.toPx())
                if (frost != null) {
                    matrix.setScale(size.width / FROST, size.height / FROST)
                    frost.setLocalMatrix(matrix)
                    drawRoundRect(ShaderBrush(frost), cornerRadius = corner)
                } else {
                    drawRoundRect(Color(0xFF2A2A2E), cornerRadius = corner)
                }
                drawRoundRect(if (press.focused) Color(0x33FFFFFF) else Color(0x73000000), cornerRadius = corner)
                drawRoundRect(
                    Color.White.copy(alpha = if (press.focused) 0.6f else 0.18f),
                    cornerRadius = corner, style = Stroke(1.dp.toPx()),
                )
            }.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(if (narrow) 40.dp else 56.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x22FFFFFF))) {
                art?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(
                    now.title, if (narrow) Modifier.basicMarquee(iterations = 3) else Modifier,
                    style = Type.Headline, maxLines = 1, overflow = if (narrow) TextOverflow.Clip else TextOverflow.Ellipsis,
                )
                BasicText(now.artist, style = Type.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(
                    Modifier.padding(top = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val done = now.durationMillis?.let {
                        positionAt(now.positionMillis, now.updatedAt, now.speed, now.playing, it, clock).toFloat() / it
                    }
                    Box(Modifier.weight(1f).height(4.dp)) { if (done != null) ProgressBar(done, Modifier.fillMaxWidth()) }
                    Glyph(if (now.playing) R.drawable.ic_pause else R.drawable.ic_play)
                }
            }
        }
    }
}

/** The artwork: the picture the app gave, or the one at its address, no wider than [width]. */
@Composable
internal fun rememberNowArt(now: NowPlaying, width: Int): Bitmap? {
    val context = LocalContext.current
    val images = remember { PosterImages(File(context.cacheDir, "posters")) }
    val art by produceState<Bitmap?>(now.art, now.art, now.artUrl) {
        value = now.art ?: now.artUrl?.let { withContext(Dispatchers.IO) { images.load(it, width = width) } }
    }
    return art
}

/** The TV's clock, moving every second while something plays, for working out how far in it is. */
@Composable
internal fun rememberNowClock(now: NowPlaying): Long {
    var clock by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(now) {
        while (true) {
            clock = SystemClock.elapsedRealtime()
            if (!now.playing) break
            delay(1_000)
        }
    }
    return clock
}

@Composable
private fun Glyph(icon: Int, modifier: Modifier = Modifier) {
    Image(painterResource(icon), null, modifier.size(13.dp))
}

internal const val FROST = 32f

internal fun Bitmap.frost(): Bitmap {
    val soft = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
    return Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(soft, 4, 4, true), FROST.toInt(), FROST.toInt(), true)
}
