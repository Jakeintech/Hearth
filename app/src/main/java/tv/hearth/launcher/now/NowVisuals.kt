package tv.hearth.launcher.now

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.delay
import tv.hearth.launcher.R

/** The moving picture behind the full-screen player. Picked from a strip, kept until changed. */
enum class PlayerStyle(val id: String, @StringRes val label: Int) {
    Colours("colours", R.string.style_colours),
    Earth("earth", R.string.style_earth),
    Waves("waves", R.string.style_waves),
    Spectrum("spectrum", R.string.style_spectrum),
    Still("still", R.string.style_still);

    companion object {
        fun of(id: String?): PlayerStyle = entries.firstOrNull { it.id == id } ?: Colours
    }
}

/** Milliseconds that have passed while [active]; changes every [every] ms. Read it in a draw block. */
@Composable
internal fun rememberTicker(active: Boolean, every: Long = 40): State<Long> {
    val time = remember { mutableLongStateOf(0L) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        val start = SystemClock.uptimeMillis() - time.longValue
        while (true) {
            time.longValue = SystemClock.uptimeMillis() - start
            delay(every)
        }
    }
    return time
}

private val Bar = listOf(Color(0xFF8EA2FF), Color(0xFFFF8FD0), Color(0xFFFFB56B))
private val Ribbon = listOf(Color(0xFFFFE6C4), Color(0xFFFF9FD2), Color(0xFFA5B5FF))

/**
 * Bars that rise and fall with the song's beat, tallest in the middle. They are drawn, not
 * measured: Android gives a launcher no way to hear what another app plays.
 */
@Composable
fun Bars(seed: Int, playing: Boolean, modifier: Modifier = Modifier, count: Int = 48) {
    val time = rememberTicker(playing, 50)
    Box(
        modifier.drawBehind {
            val t = time.value / 1000f
            val gap = size.width / count
            val width = gap * 0.62f
            val brush = Brush.horizontalGradient(Bar, 0f, size.width)
            for (i in 0 until count) {
                val away = (i - (count - 1) / 2f) / (count * 0.27f)
                val envelope = exp(-away * away)
                val beat = if (playing) 0.3f + 0.7f * abs(sin(t * (1.4f + ((i * 7 + seed).mod(5)) * 0.37f) + i * 0.9f)) else 0.22f
                val h = (size.height * (0.1f + 0.9f * envelope * beat)).coerceAtLeast(width)
                drawRoundRect(
                    brush, Offset(i * gap + (gap - width) / 2, size.height - h), Size(width, h),
                    CornerRadius(width / 2), alpha = 0.92f,
                )
            }
        },
    )
}

/** The frosted look: the artwork shrunk to a few pixels and stretched back, a tint and a lit rim. */
internal fun Modifier.frosted(frost: BitmapShader?, corner: Dp, lit: Boolean = false, tint: Color = Color(0x4D000000)): Modifier {
    val matrix = Matrix()
    return drawBehind {
        val radius = CornerRadius(if (corner == Dp.Infinity) min(size.width, size.height) / 2 else corner.toPx())
        if (frost != null) {
            matrix.setScale(size.width / FROST, size.height / FROST)
            frost.setLocalMatrix(matrix)
            drawRoundRect(ShaderBrush(frost), cornerRadius = radius)
        } else {
            drawRoundRect(Color(0xFF2A2A2E), cornerRadius = radius)
        }
        drawRoundRect(if (lit) Color(0x40FFFFFF) else tint, cornerRadius = radius)
        drawRoundRect(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = if (lit) 0.85f else 0.45f), Color.White.copy(alpha = 0.08f))),
            cornerRadius = radius, style = Stroke(1.dp.toPx()),
        )
    }
}

/**
 * The picture behind the player. [animated] false freezes it, for the small previews in the strip.
 * [photo] is for Earth only.
 */
@Composable
fun PlayerBackground(
    style: PlayerStyle,
    art: Bitmap?,
    photo: Bitmap?,
    seed: Int,
    playing: Boolean,
    animated: Boolean,
    modifier: Modifier = Modifier,
) {
    val field = remember(art) { art?.frost() }
    Box(modifier.fillMaxSize()) {
        if (style == PlayerStyle.Earth && photo != null) {
            val zoom = if (animated) {
                val transition = rememberInfiniteTransition(label = "earth")
                transition.animateFloat(1.04f, 1.2f, infiniteRepeatable(tween(60_000, easing = LinearEasing), RepeatMode.Reverse), label = "zoom").value
            } else {
                1.1f
            }
            Image(
                photo.asImageBitmap(), null,
                Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom },
                contentScale = ContentScale.Crop,
            )
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(0x59000000)) })
            return@Box
        }
        if (field == null) {
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(0xFF2A2A2E)) })
        } else if (style == PlayerStyle.Still) {
            Image(field.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            // Two copies of the field drifting against each other read as slow, flowing colour.
            val transition = rememberInfiniteTransition(label = "drift")
            val a = if (animated) transition.animateFloat(-1f, 1f, infiniteRepeatable(tween(46_000, easing = LinearEasing), RepeatMode.Reverse), label = "a").value else 0f
            val b = if (animated) transition.animateFloat(1f, -1f, infiniteRepeatable(tween(61_000, easing = LinearEasing), RepeatMode.Reverse), label = "b").value else 0f
            Image(
                field.asImageBitmap(), null,
                Modifier.fillMaxSize().graphicsLayer { scaleX = 1.7f; scaleY = 1.7f; translationX = a * size.width * 0.2f; translationY = b * size.height * 0.12f },
                contentScale = ContentScale.Crop,
            )
            Image(
                field.asImageBitmap(), null,
                Modifier.fillMaxSize().graphicsLayer { scaleX = -1.9f; scaleY = 1.9f; translationX = b * size.width * 0.18f; translationY = a * size.height * 0.15f; alpha = 0.55f },
                contentScale = ContentScale.Crop,
            )
        }
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(0x66000000)) })
        when (style) {
            PlayerStyle.Waves -> Waves(seed, playing && animated, animated)
            PlayerStyle.Spectrum -> Bars(
                seed, playing && animated,
                Modifier.fillMaxSize().graphicsLayer { translationY = size.height * 0.1f; scaleY = 0.55f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) },
                count = 64,
            )
            else -> Unit
        }
    }
}

/** Ribbons of light that roll across the screen, quicker while the song plays. */
@Composable
private fun Waves(seed: Int, playing: Boolean, animated: Boolean) {
    val time = rememberTicker(playing, 48)
    Canvas(Modifier.fillMaxSize()) {
        val t = if (animated) time.value / 1000f else 2.0f
        for (ribbon in 0 until 3) {
            val centre = size.height * (0.3f + 0.17f * ribbon)
            val amplitude = size.height * (0.11f + 0.025f * ribbon) * (if (playing || !animated) 1f else 0.4f)
            for (line in 0 until 5) {
                wave(centre, amplitude, 1.1f + ribbon * 0.45f + (seed % 3) * 0.1f, t * (0.35f + ribbon * 0.12f) + ribbon * 1.7f + line * 0.16f, Ribbon[ribbon], if (line == 2) 0.9f else 0.42f)
            }
        }
    }
}

private fun DrawScope.wave(centre: Float, amplitude: Float, cycles: Float, phase: Float, color: Color, alpha: Float) {
    val path = Path()
    var x = 0f
    val step = size.width / 70
    while (x <= size.width + step) {
        val u = x / size.width
        val y = centre + amplitude * sin(u * 2 * PI.toFloat() * cycles + phase) * (0.6f + 0.4f * sin(u * 5f - phase * 0.7f))
        if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
        x += step
    }
    drawPath(path, color.copy(alpha = alpha), style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round))
}
