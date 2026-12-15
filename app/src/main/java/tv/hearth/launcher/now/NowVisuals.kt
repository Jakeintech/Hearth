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
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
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
    Orbs("orbs", R.string.style_orbs),
    Marble("marble", R.string.style_marble),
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


/**
 * Bars that rise and fall with the music: bass in the middle, treble to the sides, each jumping on the beat
 * and sinking in quiet passages. Where the sound cannot be measured they are drawn to a made-up rhythm,
 * as high as the lyrics say the song is lively.
 */
@Composable
fun Bars(seed: Int, playing: Boolean, colours: NowColours, modifier: Modifier = Modifier, count: Int = 48, pulse: Pulse = Pulse.Drawn, alpha: Float = 0.92f) {
    val time = rememberTicker(playing, if (pulse.live) 33 else 50)
    // The little cap of each bar: jumps up with the bar, then sinks slowly, as on an analyser.
    val caps = remember(count) { FloatArray(count) }
    Box(
        modifier.drawBehind {
            val t = time.value / 1000f
            val gap = size.width / count
            val width = gap * 0.62f
            val brush = Brush.horizontalGradient(colours.trio, 0f, size.width)
            val lively = pulse.energy()
            val beat = pulse.beat()
            for (i in 0 until count) {
                val away = (i - (count - 1) / 2f) / (count * 0.27f)
                val measured = pulse.band(abs(i - (count - 1) / 2f) / (count / 2f))
                val level = if (measured != null) {
                    // Measured: the band's own loudness, lifted by the beat, nearly flat when silent.
                    (measured * (1f + 0.12f * beat)).coerceIn(0f, 1f)
                } else {
                    val envelope = exp(-away * away)
                    val wobble = if (playing) 0.3f + 0.7f * abs(sin(t * (1.4f + ((i * 7 + seed).mod(5)) * 0.37f) + i * 0.9f)) else 0.22f
                    envelope * wobble * lively
                }
                val h = (size.height * (0.06f + 0.94f * level)).coerceAtLeast(width)
                drawRoundRect(
                    brush, Offset(i * gap + (gap - width) / 2, size.height - h), Size(width, h),
                    CornerRadius(width / 2), alpha = alpha,
                )
                if (measured != null) {
                    caps[i] = if (level >= caps[i]) level else (caps[i] - 0.011f).coerceAtLeast(level)
                    val capY = size.height - size.height * (0.06f + 0.94f * caps[i]) - width * 0.9f
                    if (caps[i] > level + 0.03f) drawCircle(Color.White.copy(alpha = alpha * 0.7f), width * 0.32f, Offset(i * gap + gap / 2, capY))
                }
            }
        },
    )
}

/**
 * Liquid glass: nearly clear, a little lighter at the top and darker at the foot, tinted by [tint] (a
 * colour of the cover), with a bright rim that fades round the edge as light would, and a soft glow
 * where it catches. What is behind shows through, so the glass changes with the song; [shade] darkens
 * the body for the places where the picture behind is busy.
 */
internal fun Modifier.liquidGlass(corner: Dp, tint: Color, lit: Boolean = false, shade: Float = 0.16f): Modifier = drawBehind {
    val radius = CornerRadius(if (corner == Dp.Infinity) min(size.width, size.height) / 2 else corner.toPx())
    // Four draws, no more: the TV is short of fill rate. A dark body with the cover colour in it, a lift from
    // the upper left fading to a shade at the foot, and an edge lit unevenly, brightest at the upper left.
    drawRoundRect(tint.copy(alpha = if (lit) 0.30f else 0.14f).compositeOver(Color.Black.copy(alpha = shade)), cornerRadius = radius)
    drawRoundRect(
        Brush.linearGradient(
            0f to Color.White.copy(alpha = if (lit) 0.26f else 0.14f), 0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.2f),
            start = Offset.Zero, end = Offset(size.width * 0.35f, size.height),
        ),
        cornerRadius = radius,
    )
    drawRoundRect(
        Brush.sweepGradient(
            0f to Color.White.copy(alpha = 0.11f), 0.125f to Color.White.copy(alpha = 0.06f), 0.375f to Color.White.copy(alpha = 0.18f),
            0.625f to Color.White.copy(alpha = 0.55f), 0.875f to Color.White.copy(alpha = 0.16f), 1f to Color.White.copy(alpha = 0.11f),
            center = Offset(size.width / 2, size.height / 2),
        ),
        cornerRadius = radius, style = Stroke(1.2.dp.toPx()),
    )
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
    colours: NowColours,
    modifier: Modifier = Modifier,
    pulse: Pulse = Pulse.Drawn,
    /** Quieter, for tabs with words on them. */
    calm: Boolean = false,
    lyrics: List<Lyric>? = null,
    position: () -> Long = { 0L },
) {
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
        HalfRes {
        if (style == PlayerStyle.Marble) MarbleSky(remember(colours) { marblePalette(colours) }, animated, pulse) else Mesh(colours, animated && style != PlayerStyle.Still, pulse)
        if (style != PlayerStyle.Still && style != PlayerStyle.Marble) Light(colours, animated, pulse, ring = style != PlayerStyle.Orbs)
        when (style) {
            PlayerStyle.Waves -> Waves(seed, playing && animated, animated, colours, pulse)
            PlayerStyle.Spectrum -> Bars(
                seed, playing && animated, colours,
                Modifier.fillMaxSize().graphicsLayer { translationY = size.height * 0.1f; scaleY = 0.55f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) },
                count = 64, pulse = pulse,
            )
            PlayerStyle.Orbs -> Orbs(seed, colours, animated, pulse)
            else -> Unit
        }
        }
        if (style == PlayerStyle.Marble) Marble(colours, seed, animated, pulse, calm, lyrics, playing, position)
    }
}

/**
 * The room the marble falls through: a dark diagonal gradient from the cover's three colours, three slow clouds of
 * light drifting across it (brighter on the beat), and a soft dark edge. Smooth where the mesh was busy.
 */
@Composable
private fun MarbleSky(colours: NowColours, animated: Boolean, pulse: Pulse) {
    val time = rememberTicker(animated, 100)
    Canvas(Modifier.fillMaxSize()) {
        val t = time.value / 1000f
        fun dark(c: Color, by: Float) = androidx.compose.ui.graphics.lerp(c, Color(0xFF05060C), by)
        drawRect(
            Brush.linearGradient(
                listOf(dark(colours.trio[0], 0.82f), dark(colours.trio[1], 0.72f), dark(colours.trio[2], 0.8f)),
                Offset.Zero, Offset(size.width, size.height),
            ),
        )
        val kick = pulse.beat()
        for (i in 0..2) {
            val centre = Offset(
                size.width * (0.28f + 0.22f * i + 0.07f * sin(t * 0.07f * (i + 1) + i)),
                size.height * (0.30f + 0.20f * ((i + 1) % 3) + 0.07f * kotlin.math.cos(t * 0.06f * (i + 2))),
            )
            val radius = size.width * (0.30f + 0.12f * i)
            drawCircle(
                Brush.radialGradient(listOf(colours.trio[i].copy(alpha = 0.22f + 0.14f * kick), Color.Transparent), centre, radius),
                radius, centre,
            )
        }
        drawRect(Brush.radialGradient(0.5f to Color.Transparent, 1f to Color(0x66000000), center = Offset(size.width * 0.6f, size.height * 0.5f), radius = size.width * 0.75f))
    }
}

/**
 * Draws [content] at half the width and height into its own texture, then stretches it back over the
 * screen. Soft light does not need the pixels, and the TV is short of fill rate: this is a quarter of the
 * work for the same picture.
 */
@Composable
internal fun HalfRes(content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content = { Box(Modifier.fillMaxSize()) { content() } }) { measurables, constraints ->
        val half = androidx.compose.ui.unit.Constraints.fixed((constraints.maxWidth / 2).coerceAtLeast(1), (constraints.maxHeight / 2).coerceAtLeast(1))
        val placeables = measurables.map { it.measure(half) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEach {
                it.placeWithLayer(0, 0) {
                    scaleX = 2f
                    scaleY = 2f
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                }
            }
        }
    }
}

/**
 * The room: the cover's deep colour with its three vivid colours as large soft lights drifting over
 * it, and the foot darkened so words stay readable. Three gradients, not a picture: it stays crisp
 * and costs next to nothing.
 */
@Composable
private fun Mesh(colours: NowColours, animated: Boolean, pulse: Pulse) {
    val time = rememberTicker(animated, 100)
    Canvas(Modifier.fillMaxSize()) {
        val t = time.value / 1000f * (0.7f + 0.6f * pulse.energy())
        drawRect(colours.deep)
        val kick = pulse.beat()
        val reach = maxOf(size.width, size.height) * (0.72f + 0.08f * kick)
        colours.trio.forEachIndexed { i, colour ->
            val centre = Offset(
                size.width * (0.5f + 0.42f * sin(t * (0.11f + 0.04f * i) + i * 2.1f)),
                size.height * (0.5f + 0.38f * sin(t * (0.09f + 0.05f * i) + i * 1.3f + 1f)),
            )
            drawCircle(
                Brush.radialGradient(listOf(colour.copy(alpha = (0.78f + 0.12f * kick).coerceAtMost(1f)), colour.copy(alpha = 0.26f + 0.1f * kick), Color.Transparent), centre, reach),
                reach, centre,
            )
        }
        drawRect(Color.Black.copy(alpha = 0.3f))
        drawRect(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.5f)))
    }
}

/**
 * A few pieces of light over the mesh, from smooth white textures made with an image model and
 * bundled as small grey pictures: two ribbons and a halo ring. Each is tinted with a colour
 * of the cover and added to what is behind it, so it is only ever light, and each is pinned to the song:
 * the ring swells on every beat and the ribbons brighten and speed up with the loudness. Few and plain
 * on purpose: the TV has little fill rate to spare.
 */
@Composable
private fun Light(colours: NowColours, animated: Boolean, pulse: Pulse, ring: Boolean) {
    val ribbon = ImageBitmap.imageResource(R.drawable.fx_ribbon)
    val halo = ImageBitmap.imageResource(R.drawable.fx_ring)
    val time = rememberTicker(animated, 40)
    // Smooth the kick so the ring swells and settles rather than flickering.
    val swell = remember { floatArrayOf(0f) }
    Canvas(Modifier.fillMaxSize()) {
        val lively = pulse.energy()
        val t = time.value / 1000f * (0.6f + 0.8f * lively)
        val kick = pulse.beat()
        swell[0] = if (kick > swell[0]) kick else swell[0] * 0.9f
        val side = size.width
        fun DrawScope.layer(
            picture: ImageBitmap, colour: Color, alpha: Float, width: Float, height: Float,
            cx: Float, cy: Float, turn: Float = 0f,
        ) {
            if (alpha <= 0.01f) return
            rotate(turn, Offset(cx, cy)) {
                translate(cx - width / 2, cy - height / 2) {
                    drawImage(
                        picture, dstSize = androidx.compose.ui.unit.IntSize(width.toInt(), height.toInt()), alpha = alpha.coerceAtMost(1f),
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(colour, BlendMode.Modulate),
                        blendMode = BlendMode.Plus,
                    )
                }
            }
        }
        val a = lighten(colours.accent)
        val b = lighten(colours.second)
        val c = lighten(colours.third)
        val w = size.width
        val h = size.height
        layer(ribbon, a, 0.16f + 0.22f * lively, w * 1.3f, w * 1.3f, w * 0.5f + sin(t * 0.07f) * w * 0.05f, h * 0.5f + kotlin.math.cos(t * 0.05f) * h * 0.08f, 12f * sin(t * 0.04f))
        layer(ribbon, b, 0.11f + 0.15f * lively, w * 1.8f, w * 1.8f, w * 0.5f - sin(t * 0.05f) * w * 0.06f, h * 0.55f, 180f + 10f * sin(t * 0.03f))
        if (ring) {
            val breathe = if (pulse.live) 0f else 0.5f + 0.5f * sin(t * 0.9f)
            val grow = 1f + 0.12f * swell[0] + 0.03f * breathe
            layer(halo, a, 0.16f + 0.5f * swell[0] + 0.06f * breathe, h * 1.25f * grow, h * 1.25f * grow, w * 0.5f, h * 0.5f)
        }
    }
}

/**
 * Large glass orbs in the cover's colours, drifting and bouncing off each other and the edges, their
 * light adding where they overlap; the livelier the song, the quicker they move, and each knock makes
 * the two glow.
 */
@Composable
private fun Orbs(seed: Int, colours: NowColours, animated: Boolean, pulse: Pulse) {
    val time = rememberTicker(animated, 33)
    val field = remember(seed) { OrbField(seed).also { it.warm(6f) } }
    var last = remember { longArrayOf(0L) }
    Canvas(Modifier.fillMaxSize()) {
        val now = time.value
        if (animated && now != last[0]) {
            field.step(((now - last[0]).coerceIn(0L, 100L)) / 1000f * (0.4f + 0.8f * pulse.energy()))
            last[0] = now
            // A hit in the sound strikes the pad that plays that part of the spectrum, and its neighbours softly.
            pulse.takeOnset()?.let { hit ->
                field.orbs.forEachIndexed { i, orb ->
                    val near = abs((i + 0.5f) / field.orbs.size - hit.band)
                    if (near < 0.2f) orb.flash = maxOf(orb.flash, (1f - near / 0.2f) * (0.6f + 0.4f * hit.strength))
                }
            }
        }
        val unit = size.height / OrbField.HEIGHT
        val white = Color.White
        field.orbs.forEachIndexed { i, orb ->
            // Each orb is one pad of a synth: it holds one part of the spectrum (the largest the bass, the smallest the
            // treble) and swells and brightens as the song plays that part.
            val voice = pulse.band((i + 0.5f) / field.orbs.size)
            val level = voice ?: (0.35f + 0.25f * sin(time.value / 1000f * (0.6f + 0.17f * i) + i))
            val colour = colours.trio[orb.colour % 3]
            val centre = Offset(orb.x * unit, orb.y * unit)
            val radius = orb.r * unit * (1f + 0.2f * level + 0.1f * orb.flash)
            val strength = (0.12f + 0.62f * level + 0.5f * orb.flash).coerceAtMost(1f)
            // No edge: a soft body that is bright at the centre and thins to nothing, and a wide halo. Light adds
            // where pads overlap, as chords do.
            drawCircle(
                Brush.radialGradient(
                    listOf(lighten(colour).copy(alpha = strength), colour.copy(alpha = strength * 0.6f), colour.copy(alpha = strength * 0.16f), Color.Transparent),
                    centre, radius * 1.05f,
                ),
                radius * 1.05f, centre, blendMode = androidx.compose.ui.graphics.BlendMode.Plus,
            )
            drawCircle(
                Brush.radialGradient(listOf(colour.copy(alpha = 0.34f * strength), Color.Transparent), centre, radius * 1.9f),
                radius * 1.9f, centre, blendMode = androidx.compose.ui.graphics.BlendMode.Plus,
            )
            if (orb.flash > 0.05f) {
                drawCircle(
                    Brush.radialGradient(listOf(white.copy(alpha = 0.55f * orb.flash), Color.Transparent), centre - Offset(radius * 0.1f, radius * 0.15f), radius * 0.55f),
                    radius * 0.55f, centre - Offset(radius * 0.1f, radius * 0.15f), blendMode = androidx.compose.ui.graphics.BlendMode.Plus,
                )
            }
        }
    }
}

internal class Orb(var x: Float, var y: Float, var vx: Float, var vy: Float, val r: Float, val colour: Int, var flash: Float = 0f)

/** The physics of [Orbs], in a 16 by 9 box: elastic knocks between orbs, bounces off the walls. */
internal class OrbField(seed: Int) {
    val orbs: List<Orb>

    init {
        val random = java.util.Random(seed.toLong())
        orbs = List(7) { i ->
            val r = 0.9f + random.nextFloat() * 1.3f
            val angle = random.nextFloat() * 2 * PI.toFloat()
            val speed = 0.22f + random.nextFloat() * 0.4f
            Orb(
                r + random.nextFloat() * (WIDTH - 2 * r), r + random.nextFloat() * (HEIGHT - 2 * r),
                kotlin.math.cos(angle) * speed, sin(angle) * speed, r, i,
            )
        }.sortedByDescending { it.r }
    }

    fun warm(seconds: Float) {
        var left = seconds
        while (left > 0f) { step(0.05f); left -= 0.05f }
    }

    fun step(dt: Float) {
        for (o in orbs) {
            o.x += o.vx * dt
            o.y += o.vy * dt
            if (o.x < o.r) { o.x = o.r; o.vx = abs(o.vx) } else if (o.x > WIDTH - o.r) { o.x = WIDTH - o.r; o.vx = -abs(o.vx) }
            if (o.y < o.r) { o.y = o.r; o.vy = abs(o.vy) } else if (o.y > HEIGHT - o.r) { o.y = HEIGHT - o.r; o.vy = -abs(o.vy) }
            o.flash = (o.flash - dt * 1.4f).coerceAtLeast(0f)
        }
        for (i in orbs.indices) for (j in i + 1 until orbs.size) knock(orbs[i], orbs[j])
    }

    private fun knock(a: Orb, b: Orb) {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val gap = a.r + b.r
        val d2 = dx * dx + dy * dy
        if (d2 >= gap * gap || d2 == 0f) return
        val d = kotlin.math.sqrt(d2)
        val nx = dx / d
        val ny = dy / d
        val ma = a.r * a.r
        val mb = b.r * b.r
        // Pull them apart, then trade the speed along the line between them (mass is the area).
        val push = (gap - d) / 2
        a.x -= nx * push; a.y -= ny * push; b.x += nx * push; b.y += ny * push
        val approach = (a.vx - b.vx) * nx + (a.vy - b.vy) * ny
        if (approach <= 0f) return
        val impulse = 2 * approach / (ma + mb)
        a.vx -= impulse * mb * nx; a.vy -= impulse * mb * ny
        b.vx += impulse * ma * nx; b.vy += impulse * ma * ny
        a.flash = 1f; b.flash = 1f
    }

    companion object {
        const val WIDTH = 16f
        const val HEIGHT = 9f
    }
}

/** Ribbons of light that roll across the screen, quicker while the song plays. */
@Composable
private fun Waves(seed: Int, playing: Boolean, animated: Boolean, colours: NowColours, pulse: Pulse) {
    val time = rememberTicker(playing, if (pulse.live) 33 else 48)
    Canvas(Modifier.fillMaxSize()) {
        val lively = (pulse.energy() + 0.3f * pulse.beat()).coerceAtMost(1f)
        val t = if (animated) time.value / 1000f * (0.6f + 0.8f * lively) else 2.0f
        for (ribbon in 0 until 3) {
            val centre = size.height * (0.3f + 0.17f * ribbon)
            val amplitude = size.height * (0.11f + 0.025f * ribbon) * (0.35f + 0.65f * lively) * (if (playing || !animated) 1f else 0.4f)
            for (line in 0 until 5) {
                wave(centre, amplitude, 1.1f + ribbon * 0.45f + (seed % 3) * 0.1f, t * (0.35f + ribbon * 0.12f) + ribbon * 1.7f + line * 0.16f, colours.trio[ribbon].let { Color(0xFFFFFFFF).copy(alpha = 0f).let { _ -> lighten(it) } }, if (line == 2) 0.9f else 0.42f)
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

/** The ribbon colours are the cover's, lifted towards white so they glow. */
private fun lighten(c: Color) = Color(c.red + (1f - c.red) * 0.45f, c.green + (1f - c.green) * 0.45f, c.blue + (1f - c.blue) * 0.45f)
