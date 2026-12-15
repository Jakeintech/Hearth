package tv.hearth.launcher.now

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import tv.hearth.launcher.R

/** One glass pad on the path: where it sits across it, its size, its turn, which cover colour it carries. */
internal class Pad(val x: Float, val width: Float, val depth: Float, val yaw: Float, val colour: Int)

/** A musical note let go by a hit: it rises from the pad, swaying, and fades. */
internal class Note(val pad: Int, val kind: Int, val colour: Int, val size: Float, val phase: Float, var age: Float = 0f)

/** A pad that has just been hit, ringing out. */
internal class Ring(val pad: Int, val colour: Int, var age: Float = 0f)

/**
 * The marble run, as a small simulation in path units (one pad is one unit along): pads in a winding line
 * made the same way every time from the song's seed, and a marble that leaves the pad it stands on at every
 * hit in the sound and lands on the next. The sound decides when; this decides the rest.
 */
internal class MarbleWorld(private val seed: Int) {
    private val phase = (seed.mod(628)) / 100f
    var from = 0
        private set
    var to = 0
        private set
    var hop = 1f
        private set
    private var hopHeight = 0.8f
    private var hopSeconds = 0.4f
    val glow = HashMap<Int, Float>()
    val flash = HashMap<Int, Int>()
    val rings = ArrayList<Ring>()
    val notes = ArrayList<Note>()
    /** Specks of light drifting up through the room: x, y (0 to 1 of the screen), rise speed, twinkle phase, size. */
    val dust = Array(44) { i -> floatArrayOf(noise(i, 11), noise(i, 12), 0.4f + noise(i, 13), noise(i, 14) * 6.28f, 0.6f + noise(i, 15)) }
    var cameraAt = 0f
        private set
    var cameraX = 0f
        private set
    var clock = 0f
        private set

    /** How lively the song feels, 0 (hushed) to 1 (driving): speeds the camera and the dust, and swells the glow. */
    var mood = 0.5f
    val trail = ArrayDeque<FloatArray>()
    private var trailTimer = 0f

    private fun noise(i: Int, k: Int): Float {
        val v = sin(i * 12.9898 + k * 78.233 + seed * 0.001) * 43758.5453
        return (v - floor(v)).toFloat()
    }

    fun pad(i: Int): Pad = Pad(
        x = 1.5f * sin(i * 0.55f + phase) + 0.6f * sin(i * 1.37f + 1.3f) + (noise(i, 1) - 0.5f) * 0.4f,
        width = 1.15f + 0.5f * noise(i, 2),
        depth = 0.78f + 0.3f * noise(i, 3),
        yaw = (noise(i, 4) - 0.5f) * 0.5f,
        colour = (i + (noise(i, 5) * 3f).toInt()).mod(3),
    )

    /** Set when the lyrics decide where the marble is (see [WordTrack]); otherwise the hits in the sound do. */
    /** Which pads are a rail laid across a rest (only when the words steer). */
    var rest: (Int) -> Boolean = { false }

    var driven: Pose? = null
        private set
    private var lastLanded = -1

    /** Where the marble is along the path, across it, and how high above the pads. */
    fun along(): Float = driven?.along ?: (from + (to - from) * smooth(hop))

    fun across(): Float {
        if (driven == null) return pad(from).x + (pad(to).x - pad(from).x) * smooth(hop)
        val a = along()
        val i = floor(a).toInt()
        val f = a - i
        return pad(i).x + (pad(i + 1).x - pad(i).x) * smooth(f)
    }

    fun height(): Float = driven?.height ?: if (to == from) 0.02f * (1f + sin(clock * 3f)) else hopHeight * 4f * hop * (1f - hop)

    /** The pad the marble is heading for. */
    fun target(): Int = if (driven != null) floor(along()).toInt() + 1 else to

    /** Follow the words: the marble is where [pose] says, and a landing lights its pad and lets a note go. */
    fun drive(pose: Pose) {
        driven = pose
        if (pose.landed != lastLanded) {
            val first = lastLanded < 0
            lastLanded = pose.landed
            if (!first) {
                light(pose.landed, if (pose.gliding) 0.25f else 0.5f + 0.45f * pose.weight, pose.landed.mod(3))
                if (!pose.gliding) {
                    val kind = if (pose.weight > 0.65f) 2 else if (pose.weight > 0.4f) 0 else 1
                    notes.add(Note(pose.landed, kind, pose.landed.mod(3), 0.6f + 0.7f * pose.weight, noise(pose.landed, 22) * 6.28f))
                    if (notes.size > 7) notes.removeAt(0)
                }
            }
        }
    }

    /** A hit in the sound while the words steer: the pad ahead flares, a little, without moving the marble. */
    fun accent(strength: Float, band: Float) {
        light(target(), 0.2f + 0.3f * strength, if (band < 0.33f) 0 else if (band < 0.66f) 1 else 2)
    }

    private fun smooth(u: Float) = u * u * (3f - 2f * u)

    /** A hit in the sound: the marble leaves its pad now, which rings out, and heads for the next. */
    fun onset(strength: Float, band: Float) {
        if (hop < 1f) from = to
        to = from + 1
        hop = 0f
        hopHeight = 0.4f + 0.6f * strength
        hopSeconds = 0.46f - 0.16f * strength
        val colour = if (band < 0.33f) 0 else if (band < 0.66f) 1 else 2
        light(from, 0.55f + 0.45f * strength, colour)
        // Each hit lets a note go: a low one is a quarter note, a middling one an eighth, a bright one a beamed pair,
        // and a very hard hit now and then a clef.
        val kind = if (strength > 0.92f && noise(from, 21) > 0.55f) 3 else if (band < 0.33f) 2 else if (band < 0.66f) 0 else 1
        notes.add(Note(from, kind, colour, 0.6f + 0.7f * strength, noise(from, 22) * 6.28f))
        if (notes.size > 7) notes.removeAt(0)
    }

    private fun light(pad: Int, amount: Float, colour: Int) {
        glow[pad] = maxOf(glow[pad] ?: 0f, amount)
        flash[pad] = colour
        rings.add(Ring(pad, colour))
        if (rings.size > 4) rings.removeAt(0)
    }

    fun step(dt: Float) {
        clock += dt
        if (hop < 1f) {
            hop += dt / hopSeconds
            if (hop >= 1f) {
                hop = 1f
                from = to
                light(to, 0.35f, (to + 1).mod(3))
            }
        }
        val follow = 1f - exp(-dt * (3.4f + 2.2f * mood))
        cameraAt += (along() - cameraAt) * follow
        cameraX += (across() - cameraX) * (1f - exp(-dt * 2.2f))
        val fade = exp(-dt * 3.2f)
        val it = glow.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            e.setValue(e.value * fade)
            if (e.value < 0.01f) it.remove()
        }
        rings.removeAll { (it.age + dt) > 1.2f }
        rings.forEach { it.age += dt }
        notes.removeAll { it.age + dt > 2.0f }
        notes.forEach { it.age += dt }
        for (d in dust) {
            d[1] -= d[2] * dt * (0.03f + 0.07f * mood)
            if (d[1] < -0.05f) d[1] = 1.05f
        }
        trailTimer += dt
        if (trailTimer > 0.03f) {
            trailTimer = 0f
            trail.addFirst(floatArrayOf(along(), across(), height()))
            if (trail.size > 14) trail.removeLast()
        }
    }

    companion object {
        /** A world a moment into a tune, for a still picture. */
        fun preview(seed: Int): MarbleWorld = MarbleWorld(seed).also { w ->
            repeat(40) { n ->
                if (n % 14 == 6) w.onset(0.7f, (n % 3) / 2f)
                w.step(0.05f)
            }
        }
    }
}

/**
 * The marble run as the picture behind the player: a glass marble hopping along glowing glass pads toward the
 * camera's far end, one hop per hit in the song, in perspective, with the pads fading into the dark and the
 * camera riding along and kicking on the beat. Drawn at full resolution: it is sharp, small things.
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
    val time = rememberTicker(animated, 40)
    val world = remember(seed, animated) { if (animated) MarbleWorld(seed) else MarbleWorld.preview(seed) }
    world.rest = track?.let { t -> { pad: Int -> t.isRest(pad) } } ?: { false }
    val last = remember { longArrayOf(0L, 0L) }
    Canvas(modifier.fillMaxSize()) {
        val now = time.value
        if (animated && now != last[0]) {
            val dt = ((now - last[0]).coerceIn(0L, 100L)) / 1000f
            last[0] = now
            val heard = pulse.takeOnset()
            if (track != null) {
                // The words steer; the sound adds accents.
                world.drive(track.pose(where.value(), playing, pulse.energy().coerceIn(0f, 1f)))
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
        scene(world, colours, ball, notes, pulse.beat(), pulse.brightness(), calm)
    }
}

private fun DrawScope.scene(world: MarbleWorld, colours: NowColours, ball: ImageBitmap, noteArt: List<ImageBitmap>, beat: Float, brightness: Float, calm: Boolean) {
    val w = size.width
    val h = size.height
    if (calm) drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), androidx.compose.ui.graphics.Paint().apply { alpha = 0.45f })
    val lens = w * 0.46f * (1f + 0.025f * beat)
    val centreX = w * 0.64f
    val horizon = h * 0.10f
    val cameraHeight = 2.2f
    val ahead = 3.0f
    val sway = sin(world.clock * 0.35f) * 0.25f
    val dim = Color(0xFF05060C)

    fun px(along: Float, across: Float, up: Float): Offset {
        val z = (along - world.cameraAt + ahead).coerceAtLeast(0.2f)
        return Offset(centreX + (across - world.cameraX - sway) * lens / z, horizon + (cameraHeight - up) * lens / z)
    }
    fun depth(along: Float) = (along - world.cameraAt + ahead).coerceAtLeast(0.2f)

    // Specks of light rising through the room: livelier songs fill it, brighter ones make more of them.
    val speck = lighten(colours.third)
    val shown = (18 + 26 * brightness).toInt().coerceAtMost(world.dust.size)
    for (n in 0 until shown) {
        val d = world.dust[n]
        val twinkle = 0.5f + 0.5f * sin(world.clock * 1.6f + d[3])
        drawCircle(speck.copy(alpha = (0.12f + 0.4f * world.mood) * twinkle), (1.1f + 1.9f * d[4]).dp.toPx(), Offset(d[0] * w, d[1] * h))
    }

    val first = floor(world.cameraAt - 1.5f).toInt()
    val last = first + 14
    for (i in last downTo first) {
        val pad = world.pad(i)
        val z = depth(i.toFloat())
        if (z < 0.5f) continue
        val far = (1f - ((z - ahead) / 17f).coerceIn(0f, 1f)).let { it * it }
        val nearUp = ((z - 1.9f) / 1.4f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
        val fog = far * nearUp
        if (fog < 0.02f) continue
        val glow = world.glow[i] ?: 0f
        val edge = if (world.rest(i)) Color(0xFFE6ECF4) else lighten(colours.trio[pad.colour])
        val base = lerp(colours.trio[pad.colour], Color.Black, 0.74f)
        val hit = colours.trio[world.flash[i] ?: pad.colour]
        val c = cos(pad.yaw)
        val s = sin(pad.yaw)
        fun corner(dx: Float, dz: Float, up: Float): Offset {
            val ox = dx * c - dz * s
            val oz = dx * s + dz * c
            return px(i + oz, pad.x + ox, up)
        }
        val rail = world.rest(i)
        val hw = if (rail) pad.width * 0.09f else pad.width / 2
        val hd = pad.depth / 2
        val thick = 0.2f - 0.09f * glow
        // Ground shadow and the floor's glow under a lit pad.
        val centre = px(i.toFloat(), pad.x, 0f)
        val unit = lens / z
        drawOval(
            Color.Black.copy(alpha = 0.45f * fog), Offset(centre.x - pad.width * unit * 0.62f, centre.y - pad.depth * unit * 0.2f),
            Size(pad.width * unit * 1.24f, pad.depth * unit * 0.4f),
        )
        val top = Path().apply {
            val a = corner(-hw, -hd, thick); val b = corner(hw, -hd, thick); val d = corner(hw, hd, thick); val e = corner(-hw, hd, thick)
            moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(d.x, d.y); lineTo(e.x, e.y); close()
        }
        if (z > 9f) {
            // Far away: a flat top and a hairline are all the eye can use, and the TV has little to spare.
            drawPath(top, lerp(base, hit, glow * 0.8f).copy(alpha = fog))
            drawPath(top, edge.copy(alpha = 0.55f * fog), style = Stroke(1.dp.toPx()))
            continue
        }
        // Front face (the slab's thickness), then the top.
        val front = Path().apply {
            val a = corner(-hw, hd, thick); val b = corner(hw, hd, thick); val d = corner(hw, hd, 0f); val e = corner(-hw, hd, 0f)
            moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(d.x, d.y); lineTo(e.x, e.y); close()
        }
        drawPath(front, lerp(base, Color.Black, 0.35f).copy(alpha = fog))
        val farEdge = corner(0f, -hd, thick)
        val nearEdge = corner(0f, hd, thick)
        drawPath(
            top,
            Brush.verticalGradient(
                listOf(lerp(base, Color.White, 0.12f + 0.2f * glow).copy(alpha = fog), base.copy(alpha = fog)),
                startY = farEdge.y, endY = nearEdge.y,
            ),
        )
        if (glow > 0.02f) drawPath(top, hit.copy(alpha = 0.6f * glow * fog))
        // The neon edge: the pad's colour, brighter where it was hit.
        drawPath(top, edge.copy(alpha = (0.6f + 0.4f * glow) * fog), style = Stroke(1.7.dp.toPx(), join = StrokeJoin.Round))
        if (glow > 0.25f) {
            // The light thrown off the edge: the outline again, wide and faint, added to what is behind it.
            drawPath(top, hit.copy(alpha = 0.3f * glow * fog), style = Stroke(7.dp.toPx(), join = StrokeJoin.Round), blendMode = BlendMode.Plus)
        }
    }
    // Rings from the pads that were hit.
    for (ring in world.rings) {
        val at = px(ring.pad.toFloat(), world.pad(ring.pad).x, 0f)
        val z = depth(ring.pad.toFloat())
        val r = (0.35f + ring.age * 1.1f) * lens / z
        val a = (1f - ring.age / 1.2f).coerceIn(0f, 1f)
        scale(1f, 0.38f, at) {
            drawCircle(colours.trio[ring.colour].copy(alpha = 0.55f * a), r, at, style = Stroke(2.dp.toPx()), blendMode = BlendMode.Plus)
        }
    }
    // Notes let go by the hits, rising and swaying out of the pads.
    for (n in world.notes) {
        val pad = world.pad(n.pad)
        val z = depth(n.pad.toFloat())
        val at = px(n.pad.toFloat(), pad.x + sin(n.age * 2.4f + n.phase) * 0.4f, 0.45f + n.age * 0.95f)
        val size = 0.62f * n.size * lens / z
        val life = (n.age / 2.0f).coerceIn(0f, 1f)
        val alpha = (n.age / 0.12f).coerceIn(0f, 1f) * (1f - life) * (1f - life)
        drawImage(
            noteArt[n.kind], dstOffset = androidx.compose.ui.unit.IntOffset((at.x - size / 2).toInt(), (at.y - size / 2).toInt()),
            dstSize = IntSize(size.toInt(), size.toInt()), alpha = alpha,
            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(lighten(colours.trio[n.colour]), BlendMode.Modulate),
            blendMode = BlendMode.Plus,
        )
    }
    // The marble: trail, shadow, halo, the glass, its highlights.
    val p = world.along()
    val x = world.across()
    val up = world.height()
    val radius = 0.34f
    val ground = px(p, x, 0f)
    val unit = lens / depth(p)
    val r = radius * unit
    // A ribbon of light behind it.
    val ribbon = lighten(colours.accent)
    for (n in 0 until world.trail.size - 1) {
        val a = px(world.trail[n][0], world.trail[n][1], world.trail[n][2] + radius)
        val b = px(world.trail[n + 1][0], world.trail[n + 1][1], world.trail[n + 1][2] + radius)
        val fade = 1f - n / 14f
        drawLine(ribbon.copy(alpha = 0.55f * fade), a, b, strokeWidth = r * 0.32f * fade, cap = StrokeCap.Round, blendMode = BlendMode.Plus)
    }
    world.trail.forEachIndexed { n, t ->
        val g = px(t[0], t[1], t[2] + radius)
        val tr = r * (0.75f - n * 0.07f)
        drawCircle(
            Brush.radialGradient(listOf(lighten(colours.accent).copy(alpha = 0.45f * (1f - n / 7f)), Color.Transparent), g, tr),
            tr, g, blendMode = BlendMode.Plus,
        )
    }
    val shadowR = r * (1.1f + up * 0.35f)
    drawOval(Color.Black.copy(alpha = (0.5f - up * 0.25f).coerceAtLeast(0.15f)), Offset(ground.x - shadowR, ground.y - shadowR * 0.38f), Size(shadowR * 2, shadowR * 0.76f))
    val centre = px(p, x, up + radius)
    val flare = (world.glow[world.target()] ?: 0f).coerceAtMost(1f)
    drawCircle(
        Brush.radialGradient(listOf(lighten(colours.accent).copy(alpha = 0.40f + 0.3f * flare), Color.Transparent), centre, r * 2.4f),
        r * 2.4f, centre, blendMode = BlendMode.Plus,
    )
    drawImage(ball, dstOffset = androidx.compose.ui.unit.IntOffset((centre.x - r).toInt(), (centre.y - r).toInt()), dstSize = IntSize((r * 2).toInt(), (r * 2).toInt()))
    // A sharp window highlight and a rim of light, so it reads as a hard, polished sphere.
    drawOval(
        Color.White.copy(alpha = 0.9f), Offset(centre.x - r * 0.52f, centre.y - r * 0.62f), Size(r * 0.46f, r * 0.24f),
    )
    drawArc(
        lighten(colours.second).copy(alpha = 0.7f), 20f, 60f, false, Offset(centre.x - r * 0.94f, centre.y - r * 0.94f), Size(r * 1.88f, r * 1.88f),
        style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round),
    )
    if (calm) drawContext.canvas.restore()
}

private fun lighten(c: Color) = Color(c.red + (1f - c.red) * 0.45f, c.green + (1f - c.green) * 0.45f, c.blue + (1f - c.blue) * 0.45f)
