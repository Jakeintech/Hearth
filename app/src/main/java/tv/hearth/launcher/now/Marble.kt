package tv.hearth.launcher.now

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import tv.hearth.launcher.R

/** The pictures of the run. Made in Blender by `tools/blender/render_instrument.py`. */
private class Kit(val wall: ImageBitmap, val tube: ImageBitmap, val lit: ImageBitmap, val glow: ImageBitmap, val marble: ImageBitmap) {
    private val tints = HashMap<Tone, Tint>()
    private val wires = HashMap<Ride, Wire>()

    /**
     * Filters for a colour, for the lit tube's picture (which holds shares of colour and of white): the tube lit, and the glint
     * a lit tube leaves on a dark one beside it. And one for the glow.
     */
    class Tint(val lit: ColorFilter, val glint: ColorFilter, val glow: ColorFilter)

    fun tint(tone: Tone): Tint = tints.getOrPut(tone) {
        if (tints.size > 200) tints.clear()
        val c = Color.hsl(tone.hue.coerceIn(0f, 360f), tone.saturation, tone.lightness)
        fun mix(of: Float, white: Float) = floatArrayOf(of, white, 0f, 0f, 0f)
        val alpha = floatArrayOf(0f, 0f, 0f, 1f, 0f)
        Tint(
            ColorFilter.colorMatrix(ColorMatrix(mix(c.red, 1f) + mix(c.green, 1f) + mix(c.blue, 1f) + alpha)),
            ColorFilter.colorMatrix(ColorMatrix(mix(0.22f * c.red, 1.6f * c.red) + mix(0.22f * c.green, 1.6f * c.green) + mix(0.22f * c.blue, 1.6f * c.blue) + alpha)),
            ColorFilter.tint(c, BlendMode.Modulate),
        )
    }

    /** The picture of a wire, drawn once when it is first seen. The last few are kept. */
    fun wire(ride: Ride): Wire = wires.getOrPut(ride) {
        if (wires.size > 4) wires.clear()
        Wire(ride)
    }
}

/** A two-rail wire track under a [ride], as a picture: rails, the ties between them and the pegs that hold it to the wall. */
private class Wire(ride: Ride) {
    val x = min(ride.ax, ride.bx) - PAD
    val y = ride.ay - PAD
    val w = abs(ride.bx - ride.ax) + 2 * PAD
    val h = ride.by - ride.ay + 2 * PAD
    val picture: ImageBitmap

    init {
        val bitmap = Bitmap.createBitmap((w * SIZE).toInt(), (h * SIZE).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.scale(SIZE, SIZE)
        canvas.translate(-x, -y)
        // The far rail is nearer the wall, so up and to the right; the marble sits down between the two.
        fun rail(dx: Float, dy: Float) = Path().apply {
            for (i in 0..40) {
                val t = i / 40f
                if (i == 0) moveTo(ride.x(t) + dx, ride.y(t) + dy) else lineTo(ride.x(t) + dx, ride.y(t) + dy)
            }
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        fun stroke(path: Path, colour: Int, width: Float) { paint.color = colour; paint.strokeWidth = width; canvas.drawPath(path, paint) }
        val far = rail(FAR_X, FAR_Y)
        val near = rail(NEAR_X, NEAR_Y)
        canvas.save()
        canvas.translate(0.012f, 0.014f)
        stroke(far, 0x40101214, 0.007f)
        stroke(near, 0x40101214, 0.007f)
        canvas.restore()
        val ties = max(2, (ride.length / 0.085f).roundToInt())
        for (k in 0 until ties) {
            val t = ride.at((k + 0.5f) / ties)
            val cx = ride.x(t)
            val cy = ride.y(t)
            val tie = Path().apply { moveTo(cx + NEAR_X, cy + NEAR_Y); lineTo(cx + FAR_X, cy + FAR_Y); lineTo(cx + FAR_X + 0.012f, cy + FAR_Y - 0.010f) }
            stroke(tie, 0xFF25282B.toInt(), 0.0038f)
            stroke(tie, 0xFF7C8186.toInt(), 0.0018f)
        }
        for (path in listOf(far, near)) {
            stroke(path, 0xFF25282B.toInt(), 0.0056f)
            stroke(path, 0xFF8A9096.toInt(), 0.0036f)
            canvas.save()
            canvas.translate(-0.0004f, -0.0008f)
            stroke(path, 0xFFD3D8DC.toInt(), 0.0014f)
            canvas.restore()
        }
        // Where a wire meets a tube: a bracket across the rails, its foot on the glass, and a clamp round each rail's end.
        for (t in floatArrayOf(0f, 1f)) {
            val cx = ride.x(t)
            val cy = ride.y(t)
            val foot = Path().apply { moveTo(cx + FAR_X, cy + FAR_Y); lineTo(cx + NEAR_X, cy + NEAR_Y); lineTo(cx + NEAR_X - 0.004f, cy + NEAR_Y + 0.012f) }
            stroke(foot, 0xFF1B1D20.toInt(), 0.0064f)
            stroke(foot, 0xFF9AA0A5.toInt(), 0.0030f)
            paint.style = Paint.Style.FILL
            for ((dx, dy) in listOf(FAR_X to FAR_Y, NEAR_X to NEAR_Y)) {
                paint.color = 0xFF1B1D20.toInt()
                canvas.drawCircle(cx + dx, cy + dy, 0.0050f, paint)
                paint.color = 0xFFC3C8CC.toInt()
                canvas.drawCircle(cx + dx - 0.0006f, cy + dy - 0.0008f, 0.0030f, paint)
            }
            paint.style = Paint.Style.STROKE
        }
        picture = bitmap.asImageBitmap()
    }

    private companion object {
        const val PAD = 0.07f

        /** The rails from the marble's centre. They stand a little over half its width apart. */
        const val FAR_X = 0.011f
        const val FAR_Y = 0.012f
        const val NEAR_X = -0.011f
        const val NEAR_Y = 0.050f
        const val SIZE = 1080f
    }
}

/**
 * The marble run as the picture behind the player: a red and white marble on a wall of glass tubes, landing on one
 * with every beat and lighting it, with a wire to ride where the music turns. The song sets how the run is laid.
 */
@Composable
internal fun Marble(
    art: Bitmap?, seed: Int, animated: Boolean, pulse: Pulse, calm: Boolean,
    /** Whether words are to stand on the left; the run then keeps to the rest of the screen. */
    beside: Boolean = false,
    lyrics: List<Lyric>? = null, playing: Boolean = true, position: () -> Long = { 0L }, modifier: Modifier = Modifier,
) {
    val where = rememberUpdatedState(position)
    val track = remember(lyrics) { lyrics?.let { WordTrack.of(it) }?.takeIf { !it.isEmpty() } }
    val wall = ImageBitmap.imageResource(R.drawable.fx_wall)
    val tube = ImageBitmap.imageResource(R.drawable.fx_tube)
    val lit = ImageBitmap.imageResource(R.drawable.fx_tubelit)
    val glow = ImageBitmap.imageResource(R.drawable.fx_tubeglow)
    val ball = ImageBitmap.imageResource(R.drawable.fx_marble)
    val kit = remember(wall, tube, lit, glow, ball) { Kit(wall, tube, lit, glow, ball) }
    // Looked up as it is drawn, so the run takes the cover's colours the moment the cover has loaded.
    val shades = remember(art) { art?.let { shadesOf(sampleOf(it, 40)) } ?: Shades.Pearl }
    val time = rememberTicker(animated, 16)
    // Room is made for the words from the start of a song, and given up if none have come after a while. Should they come later
    // still, or be switched on, the run starts again beside them: a tube never moves, so it could not make way.
    var starts by remember(seed) { mutableIntStateOf(0) }
    var narrow by remember(seed) { mutableStateOf(beside) }
    LaunchedEffect(seed, beside, track != null) {
        if (beside && !narrow) { narrow = true; starts++ }
        if (beside && track == null) { delay(WAIT_FOR_WORDS); narrow = false } else if (!beside) narrow = false
    }
    val world = remember(seed, animated, starts) { if (animated) MarbleWorld(seed, beside = narrow) else MarbleWorld.preview(seed) }
    world.words = track
    if (animated && world.beside != narrow) world.beside = narrow
    if (animated) {
        DisposableEffect(pulse) {
            pulse.follow(true)
            onDispose { pulse.follow(false) }
        }
        DisposableEffect(seed) {
            pulse.newSong()
            onDispose { }
        }
    }
    val last = remember { longArrayOf(0L) }
    Canvas(modifier.fillMaxSize()) {
        val tick = time.value
        if (animated && tick != last[0]) {
            val dt = (tick - last[0]).coerceIn(0L, 100L) / 1000f
            last[0] = tick
            val now = SystemClock.uptimeMillis() / 1000.0
            val grid = pulse.grid
            // With nothing to hear, a steady pulse at the pace the player makes up elsewhere.
            val idle = 60.0 / (82 + 40 * pulse.energy())
            val landed = world.step(now, dt, grid, pulse.feel, if (track != null) where.value() else -1L, playing, idle)
            // Developer aid: `setprop log.tag.HearthSync DEBUG` logs every landing beside the beat it was meant for.
            if (landed > 0 && Log.isLoggable("HearthSync", Log.DEBUG)) {
                val off = grid?.let { val b = (now - it.at) / it.period; (b - Math.rint(b)) * it.period * 1000 }
                Log.d("HearthSync", "land pad=${world.pad} up=${(now * 1000).toLong()} off=${off?.roundToInt()} period=${grid?.period} sure=${grid?.sure} part=${pulse.feel.part} energy=${pulse.feel.energy} ride=${world.course.stops[world.pad].ride}")
            }
        }
        scene(world, kit, shades)
        // Behind a page of words, the run steps back.
        if (calm) drawRect(Color(0x99101113))
    }
}

/** Draws [picture] centred on ([x], [y]) at [w] by [h], all in pixels. */
private fun DrawScope.put(picture: ImageBitmap, x: Float, y: Float, w: Float, h: Float, alpha: Float = 1f, filter: ColorFilter? = null, blend: BlendMode = BlendMode.SrcOver) {
    if (alpha <= 0.01f || x + w / 2 < 0 || y + h / 2 < 0 || x - w / 2 > size.width || y - h / 2 > size.height) return
    drawImage(
        picture, dstOffset = IntOffset((x - w / 2).roundToInt(), (y - h / 2).roundToInt()), dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
        alpha = alpha.coerceAtMost(1f), colorFilter = filter, blendMode = blend, filterQuality = FilterQuality.Low,
    )
}

private fun DrawScope.scene(world: MarbleWorld, kit: Kit, shades: Shades) {
    fun tint(s: Stop) = kit.tint(shades.tone(s.row, s.place, when (s.part) { Part.Quiet -> 0f; Part.Normal -> 0.5f; Part.Chorus -> 1f }))
    val h = size.height
    val shift = (size.width - WIDE * h) / 2
    val unit = h * world.zoom
    fun sx(x: Float) = shift + world.screenX(x) * h
    fun sy(y: Float) = world.screenY(y) * h
    drawImage(kit.wall, dstSize = IntSize(size.width.roundToInt(), h.roundToInt()), filterQuality = FilterQuality.Low)

    val stops = world.course.stops
    val first = max(0, world.pad - 14)
    var end = world.pad
    while (end < stops.lastIndex && world.screenY(stops[end + 1].y - TUBE_HALF_H) < 1.05f) end++

    // The light the lit tubes throw on the wall, under everything.
    for (j in first..world.pad) {
        val light = world.light(j)
        if (light <= 0.02f) continue
        val s = stops[j]
        val most = if (s.part == Part.Chorus) 0.23f else 0.18f
        put(kit.glow, sx(s.x), sy(s.y), GLOW_W * unit, GLOW_H * unit, light * most + 0.22f * world.flash(j), tint(s).glow, BlendMode.Plus)
    }
    // The lowest first: each tube's open end comes towards us, over the back of the next one down.
    for (j in end downTo first) {
        val s = stops[j]
        val x = sx(s.x)
        val y = sy(s.y)
        val light = world.light(j)
        if (light < 0.995f) put(kit.tube, x, y, TUBE_W * unit, TUBE_H * unit)
        if (light > 0.01f) put(kit.lit, x, y, TUBE_W * unit, TUBE_H * unit, light, tint(s).lit)
        if (j > world.pad) {
            // The nearest lit tube shows in the side of a dark one.
            var near = 0f
            var from = -1
            for (k in max(0, world.pad - 5)..world.pad) {
                val away = hypot(stops[k].x - s.x, stops[k].y - s.y)
                val shine = world.light(k) * (1f - away / GLINT)
                if (shine > near) { near = shine; from = k }
            }
            if (from >= 0) put(kit.lit, x, y, TUBE_W * unit, TUBE_H * unit, 0.45f * near, tint(stops[from]).glint, BlendMode.Plus)
        }
    }
    // The wires stand off the wall, in front of the tubes they join.
    for (j in first..end) {
        val ride = world.course.ride(j) ?: continue
        val wire = kit.wire(ride)
        put(wire.picture, sx(wire.x + wire.w / 2), sy(wire.y + wire.h / 2), wire.w * unit, wire.h * unit)
    }
    val r = MARBLE_RADIUS * unit
    val frame = ((world.roll - floor(world.roll)) * FRAMES).toInt().coerceIn(0, FRAMES - 1)
    val cell = kit.marble.width / 8
    val across = 2 * r * MARBLE_CELL
    drawImage(
        kit.marble, srcOffset = IntOffset(frame % 8 * cell, frame / 8 * cell), srcSize = IntSize(cell, cell),
        dstOffset = IntOffset((sx(world.x) - across / 2).roundToInt(), (sy(world.y) - across / 2).roundToInt()),
        dstSize = IntSize(across.roundToInt().coerceAtLeast(1), across.roundToInt().coerceAtLeast(1)), filterQuality = FilterQuality.Low,
    )
}

// The sizes of the pictures on a screen one high, as `pack_instrument.py` made them.
private const val TUBE_W = 400f / 1080f
private const val TUBE_H = 352f / 1080f
private const val GLOW_W = 600f / 1080f
private const val GLOW_H = 552f / 1080f
private const val MARBLE_CELL = 87.5f / 84f
private const val FRAMES = 48

/** How long to keep room for words that have not come, in milliseconds. */
private const val WAIT_FOR_WORDS = 8_000L

/** How near a lit tube must be to show in a dark one. */
private const val GLINT = 0.36f
