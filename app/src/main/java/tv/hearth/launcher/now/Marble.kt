package tv.hearth.launcher.now

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import tv.hearth.launcher.R

/**
 * The colours the marble run is drawn with: the cover's own, unless the cover has almost none (a grey or black
 * one), when the pads would all be grey. Then a cool blue, violet and pink, as in the reference videos.
 */
internal fun marblePalette(c: NowColours): NowColours {
    val hsv = FloatArray(3)
    val saturation = c.trio.map { android.graphics.Color.colorToHSV(it.toArgb(), hsv); hsv[1] }.average()
    return if (saturation >= 0.22) c else NowColours(Color(0xFF6C8CFF), Color(0xFFB57BFF), Color(0xFFFF7DB6), c.deep)
}

/** A musical note let go by a landing: it rises from the pad, swaying, and fades. */
internal class Note(val pad: Int, val kind: Int, val colour: Int, val size: Float, val phase: Float, var age: Float = 0f)

/** A pad that has just been hit, ringing out. */
internal class Ring(val pad: Int, val colour: Int, var age: Float = 0f)

/**
 * The pads the marble falls through, in world units (one unit is a third of the screen's height), y growing
 * downward. They are laid out the same way every time from the song's seed, alternating left and right, with
 * the drop to each next pad growing with the time the marble has to fall: a long gap makes a long drop.
 *
 * A flight from one pad to the next is a real fall. The marble leaves the pad rising to an apex [apex] above
 * it, then falls under gravity to the next pad. Given the apex and the drop, the gravity that makes the whole
 * flight last exactly [seconds] has a closed form, and the shape of the flight as a share of its time does not
 * depend on it, so [flight] needs only that share.
 */
internal class Course(
    private val seed: Int,
    private val seconds: (Int) -> Float,
    private val rest: (Int) -> Boolean,
    private val weight: (Int) -> Float,
) {
    private val ys = ArrayList<Float>().apply { add(0f) }
    private val phase = seed.mod(628) / 100f

    private fun noise(i: Int, k: Int): Float {
        val v = sin(i * 12.9898 + k * 78.233 + seed * 0.001) * 43758.5453
        return (v - floor(v)).toFloat()
    }

    fun isRest(j: Int) = rest(j)

    fun gliding(j: Int) = rest(j) || rest(j + 1)

    /** How far pad [j + 1] lies below pad [j]. */
    fun drop(j: Int): Float = if (gliding(j)) 0.34f else 0.5f + 0.5f * seconds(j).coerceIn(0.1f, 1f)

    /** How high the marble rises after leaving pad [j]. */
    fun apex(j: Int): Float = if (gliding(j)) 0.03f else 0.10f + 0.24f * weight(j).coerceIn(0f, 1f)

    fun y(j: Int): Float {
        while (ys.size <= j) {
            val k = ys.size - 1
            ys.add(ys[k] + drop(k))
        }
        return ys[j.coerceAtLeast(0)]
    }

    fun x(j: Int): Float {
        val side = if (j.mod(2) == 0) -1f else 1f
        val reach = if (rest(j)) 0.12f else 0.38f + 0.5f * noise(j, 1)
        return side * reach + 0.3f * sin(j * 0.7f + phase)
    }

    /** The slab's turn in radians: alternately one way and the other, about 18 degrees, a little different each. */
    fun tilt(j: Int): Float = (if (j.mod(2) == 0) -1f else 1f) * (0.31f + (noise(j, 2) - 0.5f) * 0.24f)

    fun width(j: Int): Float = if (rest(j)) 0.5f else 0.95f + 0.2f * noise(j, 3)

    fun colour(j: Int): Int = j.mod(3)

    /** Share of the flight spent rising before the fall begins. */
    fun riseShare(j: Int): Float {
        val a = apex(j)
        return sqrt(a) / (sqrt(a) + sqrt(a + drop(j)))
    }

    /** Gravity, in units per second squared, that makes the flight from [j] last [seconds]. */
    fun gravity(j: Int, seconds: Float): Float {
        val a = apex(j)
        val k = (sqrt(2f * a) + sqrt(2f * (a + drop(j)))) / seconds.coerceAtLeast(0.05f)
        return k * k
    }

    /** Fills [out] with the marble's x and y after share [u] of the flight from pad [j] to the next. */
    fun flight(j: Int, u: Float, out: FloatArray) {
        val a = apex(j)
        val dy = drop(j)
        val ua = riseShare(j)
        val y0 = y(j)
        out[1] = if (u < ua) {
            val s = u / ua
            y0 - a * (1f - (1f - s) * (1f - s))
        } else {
            val s = ((u - ua) / (1f - ua)).coerceIn(0f, 1f)
            y0 - a + (a + dy) * s * s
        }
        val ease = u * u * (3f - 2f * u)
        val x0 = x(j)
        out[0] = x0 + (x(j + 1) - x0) * (0.7f * u + 0.3f * ease)
    }
}

/**
 * The marble run as a small simulation. Pads lie below the marble, which falls from one to the next and lands
 * on each as the song says: on a sung word when the lyrics are known ([drive]), otherwise on each hit in the
 * sound ([onset]), landing the instant it is heard.
 */
internal class MarbleWorld(private val seed: Int, val track: WordTrack? = null) {
    private val liveWeights = HashMap<Int, Float>()
    val course: Course = if (track != null) {
        Course(seed, { track.seconds(it) }, { track.isRest(it) }, { track.weight(it) })
    } else {
        Course(seed, { LIVE_SECONDS }, { false }, { liveWeights[it] ?: 0.5f })
    }

    /** The pad the marble last landed on, and how far through its flight to the next it is. */
    var pad = 0
        private set
    var u = 0f
        private set
    private var seconds = LIVE_SECONDS
    private var rate = 1f / LIVE_SECONDS
    private var lastOnsetAt = -1f
    private var landedStrength = 0.5f
    private var landedBand = 0.5f
    private var lastLanded = -1

    val glow = HashMap<Int, Float>()
    val flash = HashMap<Int, Int>()
    val rings = ArrayList<Ring>()
    val notes = ArrayList<Note>()

    /** Specks of light drifting up through the room: x, y (0 to 1 of the screen), rise speed, twinkle phase, size. */
    val dust = Array(44) { i -> floatArrayOf(hash(i, 11), hash(i, 12), 0.4f + hash(i, 13), hash(i, 14) * 6.28f, 0.6f + hash(i, 15)) }

    /** The marble, in world units, at the pad's surface; and the camera that follows it down. */
    var x = 0f
        private set
    var y = 0f
        private set
    var camX = 0f
        private set
    var camY = 0f
        private set
    var clock = 0f
        private set

    /** 1 at the instant of a landing, falling away: the squash of the marble. */
    var squash = 0f
        private set

    /** How lively the song feels, 0 (hushed) to 1 (driving): speeds the camera and the dust, and swells the glow. */
    var mood = 0.5f
    val trail = ArrayDeque<FloatArray>()
    private var trailTimer = 0f
    private val at = FloatArray(2)

    private fun hash(i: Int, k: Int): Float {
        val v = sin(i * 12.9898 + k * 78.233 + seed * 0.001) * 43758.5453
        return (v - floor(v)).toFloat()
    }

    /** The pad the marble is heading for. */
    fun target(): Int = pad + 1

    /** Follow the words: the marble is where [pose] says. A landing lights its pad and lets a note go. */
    fun drive(pose: Pose) {
        pad = pose.pad
        u = pose.u
        seconds = pose.seconds
        if (pose.pad != lastLanded) {
            val first = lastLanded < 0
            lastLanded = pose.pad
            if (!first) landed(pose.pad, pose.weight, pose.gliding, pose.pad.mod(3))
        }
    }

    /** A hit in the sound while the words steer: the pad ahead flares, a little, without moving the marble. */
    fun accent(strength: Float, band: Float) {
        light(target(), 0.2f + 0.3f * strength, bandColour(band), ring = false)
    }

    private fun bandColour(band: Float) = if (band < 0.33f) 0 else if (band < 0.66f) 1 else 2

    /**
     * A hit in the sound with no words to follow: the marble lands on it now. Early in a flight it is only
     * an accent; later the flight is hurried so that the landing falls on the hit, in about 70 ms.
     */
    fun onset(strength: Float, band: Float) {
        if (track != null) return
        if (lastOnsetAt >= 0f) {
            val gap = clock - lastOnsetAt
            if (gap in 0.2f..1.2f) seconds += (gap.coerceIn(0.28f, 0.8f) - seconds) * 0.3f
        }
        lastOnsetAt = clock
        landedStrength = strength
        landedBand = band
        if (u > 0.25f) rate = max(rate, (1f - u) / 0.07f) else light(target(), 0.2f + 0.3f * strength, bandColour(band), ring = false)
    }

    private fun landed(at: Int, weight: Float, gliding: Boolean, colour: Int) {
        squash = if (gliding) 0.3f else 1f
        light(at, if (gliding) 0.25f else 0.5f + 0.45f * weight, colour, ring = !gliding)
        if (!gliding) {
            val kind = if (weight > 0.65f) 2 else if (weight > 0.4f) 0 else 1
            notes.add(Note(at, kind, colour, 0.6f + 0.7f * weight, hash(at, 22) * 6.28f))
            if (notes.size > 4) notes.removeAt(0)
        }
    }

    private fun light(at: Int, amount: Float, colour: Int, ring: Boolean) {
        glow[at] = maxOf(glow[at] ?: 0f, amount)
        flash[at] = colour
        if (ring) {
            rings.add(Ring(at, colour))
            if (rings.size > 4) rings.removeAt(0)
        }
    }

    fun step(dt: Float) {
        clock += dt
        if (track == null) {
            u += rate * dt
            if (u >= 1f) {
                u -= 1f
                pad++
                liveWeights[pad] = landedStrength
                landed(pad, landedStrength, false, bandColour(landedBand))
                rate = 1f / seconds
            }
        }
        course.flight(pad, u.coerceIn(0f, 1f), at)
        x = at[0]
        y = at[1]
        // The camera follows the smooth descent of the course, not each bounce, so the marble is seen to bounce
        // and the world does not shake.
        val base = course.y(pad) + (course.y(pad + 1) - course.y(pad)) * u.coerceIn(0f, 1f)
        val first = clock <= dt * 1.5f
        val follow = if (first) 1f else 1f - exp(-dt / 0.16f)
        camY += (base + 0.25f - camY) * follow
        camX += (x * 0.5f - camX) * (if (first) 1f else 1f - exp(-dt / 0.45f))
        squash *= exp(-dt * 16f)
        val fade = exp(-dt * 3.2f)
        val it = glow.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            e.setValue(e.value * fade)
            if (e.value < 0.01f) it.remove()
        }
        rings.removeAll { (it.age + dt) > 0.9f }
        rings.forEach { it.age += dt }
        notes.removeAll { it.age + dt > 1.1f }
        notes.forEach { it.age += dt }
        for (d in dust) {
            d[1] -= d[2] * dt * (0.03f + 0.07f * mood)
            if (d[1] < -0.05f) d[1] = 1.05f
        }
        trailTimer += dt
        if (trailTimer > 0.03f) {
            trailTimer = 0f
            trail.addFirst(floatArrayOf(x, y))
            if (trail.size > 8) trail.removeLast()
        }
    }

    companion object {
        const val LIVE_SECONDS = 0.45f

        /** A world a moment into a tune, for a still picture. */
        fun preview(seed: Int): MarbleWorld = MarbleWorld(seed).also { w ->
            repeat(60) { n ->
                if (n % 9 == 4) w.onset(0.7f, (n % 3) / 2f)
                w.step(0.05f)
            }
        }
    }
}

/**
 * The marble run as the picture behind the player: a glass marble falling down the screen from glowing glass
 * pad to pad, landing on each as the song says, with the camera following it down.
 */
@Composable
internal fun Marble(
    colours: NowColours, seed: Int, animated: Boolean, pulse: Pulse, calm: Boolean,
    lyrics: List<Lyric>? = null, playing: Boolean = true, position: () -> Long = { 0L }, modifier: Modifier = Modifier,
) {
    val where = androidx.compose.runtime.rememberUpdatedState(position)
    val track = remember(lyrics) { lyrics?.let { WordTrack.of(it) }?.takeIf { !it.isEmpty() } }
    val ball = ImageBitmap.imageResource(R.drawable.fx_marble)
    val notes = listOf(R.drawable.fx_note1, R.drawable.fx_note2, R.drawable.fx_note3, R.drawable.fx_note4).map { ImageBitmap.imageResource(it) }
    val time = rememberTicker(animated, 16)
    val world = remember(seed, animated, track) { if (animated) MarbleWorld(seed, track) else MarbleWorld.preview(seed) }
    val last = remember { longArrayOf(0L, 0L) }
    val palette = remember(colours) { marblePalette(colours) }
    androidx.compose.foundation.layout.Box(modifier.fillMaxSize()) {
        // The soft things (blooms, specks, the far pads) at half resolution: the TV is short of fill rate and
        // they do not need the pixels. The sharp things (pads, notes, marble) are drawn after, at full size.
        HalfRes {
            Canvas(Modifier.fillMaxSize()) {
                time.value
                scene(world, palette, ball, notes, pulse.beat(), pulse.brightness(), calm, back = true)
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val now = time.value
            if (animated && now != last[0]) {
                val dt = ((now - last[0]).coerceIn(0L, 100L)) / 1000f
                last[0] = now
                val heard = pulse.takeOnset()
                if (track != null) {
                    // The words steer; the sound adds accents.
                    world.drive(track.pose(where.value(), playing))
                    if (heard != null) world.accent(heard.strength, heard.band)
                } else if (heard != null) {
                    world.onset(heard.strength, heard.band)
                } else if (!pulse.live && now - last[1] > (60_000f / (82f + 40f * pulse.energy())).toLong()) {
                    // Nothing to hear: keep a gentle drawn pulse going.
                    last[1] = now
                    world.onset(0.55f, ((now / 700) % 3) / 2f)
                }
                world.mood += (pulse.energy().coerceIn(0f, 1f) - world.mood) * (1f - exp(-dt * 1.2f))
                world.step(dt)
            }
            scene(world, palette, ball, notes, pulse.beat(), pulse.brightness(), calm, back = false)
        }
    }
}

private fun DrawScope.scene(world: MarbleWorld, colours: NowColours, ball: ImageBitmap, noteArt: List<ImageBitmap>, beat: Float, brightness: Float, calm: Boolean, back: Boolean) {
    val w = size.width
    val h = size.height
    if (calm) drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), androidx.compose.ui.graphics.Paint().apply { alpha = 0.45f })
    val course = world.course
    val unit = h * 0.30f * (1f + 0.018f * beat)
    val spread = 1.5f
    val anchorX = w * 0.62f
    val anchorY = h * 0.42f
    fun sx(x: Float) = anchorX + (x - world.camX) * unit * spread
    fun sy(y: Float) = anchorY + (y - world.camY) * unit

    if (back) {
        // Light blooming round the pads that were just hit: large, soft, added to what is behind.
        val glows = world.glow.entries.sortedByDescending { it.value }.take(2)
        for (g in glows) {
            val centre = Offset(sx(course.x(g.key)), sy(course.y(g.key)))
            val radius = unit * 2.0f
            val tint = colours.trio[world.flash[g.key] ?: 0]
            drawCircle(
                Brush.radialGradient(listOf(lighten(tint).copy(alpha = (0.42f * g.value).coerceAtMost(0.5f)), Color.Transparent), centre, radius),
                radius, centre, blendMode = BlendMode.Plus,
            )
        }

        // Specks of light rising through the room: livelier songs fill it, brighter ones make more of them.
        val speck = lighten(colours.third)
        val shown = (12 + 16 * brightness).toInt().coerceAtMost(world.dust.size)
        for (n in 0 until shown) {
            val d = world.dust[n]
            val twinkle = 0.5f + 0.5f * sin(world.clock * 1.6f + d[3])
            drawCircle(speck.copy(alpha = (0.12f + 0.4f * world.mood) * twinkle), (1.1f + 1.9f * d[4]).dp.toPx() / 2f, Offset(d[0] * w, d[1] * h))
        }

        // A far layer of dark pads, moving slower than the near ones, for depth.
        val farStep = 1.1f
        val farFirst = floor((world.camY * 0.5f - 2.2f) / farStep).toInt()
        for (k in farFirst..farFirst + 6) {
            val fy = k * farStep + 0.4f * sin(k * 2.3f)
            val fx = (if (k.mod(2) == 0) -1.4f else 1.5f) + 0.5f * sin(k * 1.7f)
            val c = Offset(anchorX + (fx - world.camX * 0.5f) * unit * spread * 0.55f, anchorY + (fy - world.camY * 0.5f) * unit * 0.55f)
            rotate(if (k.mod(2) == 0) -14f else 14f, c) {
                drawRoundRect(Color(0xFF10121C).copy(alpha = 0.55f), Offset(c.x - unit * 0.32f, c.y - unit * 0.12f), Size(unit * 0.64f, unit * 0.24f), CornerRadius(unit * 0.05f))
                drawRoundRect(Color.White.copy(alpha = 0.08f), Offset(c.x - unit * 0.32f, c.y - unit * 0.12f), Size(unit * 0.64f, unit * 0.24f), CornerRadius(unit * 0.05f), style = Stroke(0.5.dp.toPx()))
            }
        }

        if (calm) drawContext.canvas.restore()
        return
    }
    // The pads: those just passed, the ones the marble is on and heading for, and the ones further down.
    val first = (world.pad - 1).coerceAtLeast(0)
    for (j in first..world.pad + 6) {
        val glow = world.glow[j] ?: 0f
        val rail = course.isRest(j)
        val cx = sx(course.x(j))
        val below = course.y(j) - world.y
        // Fades into the dark far below, and as it is left behind above.
        val seen = (if (below > 0f) 1f - below / 4.6f else 1f + below / 2.6f).coerceIn(0f, 1f)
        if (seen < 0.04f) continue
        val press = 3.dp.toPx() * (glow * glow)
        val cy = sy(course.y(j)) + press
        val wpx = course.width(j) * unit
        val hpx = if (rail) unit * 0.07f else wpx * 0.42f
        val thick = if (rail) unit * 0.04f else 7.dp.toPx()
        val corner = CornerRadius(if (rail) hpx / 2 else 8.dp.toPx())
        val tint = colours.trio[course.colour(j)]
        val hit = colours.trio[world.flash[j] ?: course.colour(j)]
        val left = cx - wpx / 2
        val top = cy - hpx / 2
        rotate(Math.toDegrees(course.tilt(j).toDouble()).toFloat() * (if (rail) 0.5f else 1f), Offset(cx, cy)) {
            // The peg it stands on, and the slab's thickness.
            if (!rail) drawLine(lerp(tint, Color.Black, 0.6f).copy(alpha = 0.55f * seen), Offset(cx, cy + hpx / 2), Offset(cx, cy + hpx / 2 + unit * 0.22f), 3.dp.toPx(), StrokeCap.Round)
            drawRoundRect(lerp(tint, Color.Black, 0.75f).copy(alpha = seen), Offset(left, top + thick), Size(wpx, hpx), corner)
            if (rail) {
                drawRoundRect(Color(0xFFD5DCE6).copy(alpha = 0.85f * seen), Offset(left, top), Size(wpx, hpx), corner)
                drawRoundRect(Color.White.copy(alpha = 0.8f * seen), Offset(left, top), Size(wpx, hpx * 0.45f), corner)
            } else {
                drawRoundRect(tint.copy(alpha = (0.3f + 0.55f * glow) * seen), Offset(left, top), Size(wpx, hpx), corner)
                // A sheen across the glass, and the inset colour band at its edge that reads as refraction.
                drawRoundRect(
                    Brush.linearGradient(listOf(Color.White.copy(alpha = 0.18f * seen), Color.Transparent), Offset(left, top), Offset(left + wpx * 0.6f, top + hpx)),
                    Offset(left, top), Size(wpx, hpx), corner,
                )
                drawRoundRect(lighten(tint).copy(alpha = 0.3f * seen), Offset(left + 2.dp.toPx(), top + 2.dp.toPx()), Size(wpx - 4.dp.toPx(), hpx - 4.dp.toPx()), corner, style = Stroke(1.dp.toPx()))
                drawRoundRect(Color.White.copy(alpha = (0.55f + 0.45f * glow) * seen), Offset(left, top), Size(wpx, hpx), corner, style = Stroke(1.2.dp.toPx()))
                if (glow > 0.03f) {
                    drawRoundRect(hit.copy(alpha = 0.75f * glow * seen), Offset(left, top), Size(wpx, hpx), corner, blendMode = BlendMode.Plus)
                    drawRoundRect(hit.copy(alpha = 0.35f * glow * seen), Offset(left - 3.dp.toPx(), top - 3.dp.toPx()), Size(wpx + 6.dp.toPx(), hpx + 6.dp.toPx()), CornerRadius(11.dp.toPx()), style = Stroke(6.dp.toPx()), blendMode = BlendMode.Plus)
                }
            }
        }
    }

    // Two ripples spreading out from each landing, flat on the pad.
    for (ring in world.rings) {
        val at = Offset(sx(course.x(ring.pad)), sy(course.y(ring.pad)))
        val a = (1f - ring.age / 0.9f).coerceIn(0f, 1f)
        val r = (0.18f + ring.age * 0.85f) * unit
        scale(1f, 0.4f, at) {
            drawCircle(colours.trio[ring.colour].copy(alpha = 0.5f * a), r, at, style = Stroke(1.6.dp.toPx()), blendMode = BlendMode.Plus)
            if (ring.age > 0.07f) drawCircle(colours.trio[ring.colour].copy(alpha = 0.3f * a), r * 0.72f, at, style = Stroke(1.2.dp.toPx()), blendMode = BlendMode.Plus)
        }
    }

    // Notes let go by the landings, rising and swaying out of the pads.
    for (n in world.notes) {
        val rise = n.age * 0.55f
        val at = Offset(sx(course.x(n.pad)) + sin(n.age * 2.6f + n.phase) * unit * 0.12f, sy(course.y(n.pad)) - unit * (0.3f + rise))
        val size = 0.34f * n.size * unit
        val alpha = (n.age / 0.1f).coerceIn(0f, 1f) * (1f - n.age / 1.1f).coerceIn(0f, 1f)
        drawImage(
            noteArt[n.kind], dstOffset = IntOffset((at.x - size / 2).toInt(), (at.y - size / 2).toInt()),
            dstSize = IntSize(size.toInt().coerceAtLeast(1), size.toInt().coerceAtLeast(1)), alpha = alpha,
            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(lighten(colours.trio[n.colour]), BlendMode.Modulate),
            blendMode = BlendMode.Plus,
        )
    }

    // The marble: a silk trail, the halo, the glass, its highlights.
    val r = 0.31f * unit
    val foot = Offset(sx(world.x), sy(world.y))
    val ribbon = lighten(colours.accent)
    for (n in 0 until world.trail.size - 1) {
        val a = Offset(sx(world.trail[n][0]), sy(world.trail[n][1]) - r)
        val b = Offset(sx(world.trail[n + 1][0]), sy(world.trail[n + 1][1]) - r)
        val fade = 1f - n / 8f
        drawLine(ribbon.copy(alpha = 0.5f * fade), a, b, strokeWidth = r * 0.5f * fade, cap = StrokeCap.Round, blendMode = BlendMode.Plus)
    }
    val squash = world.squash
    scale(1f + 0.10f * squash, 1f - 0.10f * squash, foot) {
        val centre = Offset(foot.x, foot.y - r * 0.9f)
        val flare = (world.glow[world.target()] ?: 0f).coerceAtMost(1f)
        val halo = r * 1.9f
        drawCircle(
            Brush.radialGradient(listOf(lighten(colours.accent).copy(alpha = 0.36f + 0.3f * flare), Color.Transparent), centre, halo),
            halo, centre, blendMode = BlendMode.Plus,
        )
        drawImage(ball, dstOffset = IntOffset((centre.x - r).toInt(), (centre.y - r).toInt()), dstSize = IntSize((r * 2).toInt(), (r * 2).toInt()))
        // A sharp window highlight and a rim of light, so it reads as a hard, polished sphere.
        drawOval(Color.White.copy(alpha = 0.9f), Offset(centre.x - r * 0.52f, centre.y - r * 0.62f), Size(r * 0.46f, r * 0.24f))
        drawArc(
            lighten(colours.second).copy(alpha = 0.7f), 20f, 60f, false, Offset(centre.x - r * 0.94f, centre.y - r * 0.94f), Size(r * 1.88f, r * 1.88f),
            style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round),
        )
    }
    if (calm) drawContext.canvas.restore()
}

private fun lighten(c: Color) = Color(c.red + (1f - c.red) * 0.45f, c.green + (1f - c.green) * 0.45f, c.blue + (1f - c.blue) * 0.45f)
