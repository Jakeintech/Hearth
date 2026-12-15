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
    var cameraAt = 0f
        private set
    var cameraX = 0f
        private set
    var clock = 0f
        private set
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

    /** Where the marble is along the path, across it, and how high above the pads. */
    fun along(): Float = from + (to - from) * smooth(hop)

    fun across(): Float = pad(from).x + (pad(to).x - pad(from).x) * smooth(hop)

    fun height(): Float = if (to == from) 0.02f * (1f + sin(clock * 3f)) else hopHeight * 4f * hop * (1f - hop)

    private fun smooth(u: Float) = u * u * (3f - 2f * u)

    /** A hit in the sound: the marble leaves its pad now, which rings out, and heads for the next. */
    fun onset(strength: Float, band: Float) {
        if (hop < 1f) from = to
        to = from + 1
        hop = 0f
        hopHeight = 0.5f + 0.9f * strength
        hopSeconds = 0.46f - 0.16f * strength
        light(from, 0.55f + 0.45f * strength, if (band < 0.33f) 0 else if (band < 0.66f) 1 else 2)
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
        val follow = 1f - exp(-dt * 4.5f)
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
        trailTimer += dt
        if (trailTimer > 0.03f) {
            trailTimer = 0f
            trail.addFirst(floatArrayOf(along(), across(), height()))
            if (trail.size > 7) trail.removeLast()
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
internal fun Marble(colours: NowColours, seed: Int, animated: Boolean, pulse: Pulse, calm: Boolean, modifier: Modifier = Modifier) {
    val ball = ImageBitmap.imageResource(R.drawable.fx_marble)
    val time = rememberTicker(animated, 33)
    val world = remember(seed, animated) { if (animated) MarbleWorld(seed) else MarbleWorld.preview(seed) }
    val last = remember { longArrayOf(0L, 0L) }
    Canvas(modifier.fillMaxSize()) {
        val now = time.value
        if (animated && now != last[0]) {
            val dt = ((now - last[0]).coerceIn(0L, 100L)) / 1000f
            last[0] = now
            val heard = pulse.takeOnset()
            if (heard != null) {
                world.onset(heard.strength, heard.band)
            } else if (!pulse.live && now - last[1] > (60_000f / (82f + 40f * pulse.energy())).toLong()) {
                // Nothing to hear: keep a gentle drawn pulse going.
                last[1] = now
                world.onset(0.55f, ((now / 700) % 3) / 2f)
            }
            world.step(dt)
        }
        scene(world, colours, ball, pulse.beat(), calm)
    }
}

private fun DrawScope.scene(world: MarbleWorld, colours: NowColours, ball: ImageBitmap, beat: Float, calm: Boolean) {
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

    val first = floor(world.cameraAt - 1.5f).toInt()
    val last = first + 22
    for (i in last downTo first) {
        val pad = world.pad(i)
        val z = depth(i.toFloat())
        if (z < 0.5f) continue
        val far = (1f - ((z - ahead) / 17f).coerceIn(0f, 1f)).let { it * it }
        val nearUp = ((z - 1.9f) / 1.4f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
        val fog = far * nearUp
        if (fog < 0.02f) continue
        val glow = world.glow[i] ?: 0f
        val edge = lighten(colours.trio[pad.colour])
        val base = lerp(colours.trio[pad.colour], Color.Black, 0.74f)
        val hit = colours.trio[world.flash[i] ?: pad.colour]
        val c = cos(pad.yaw)
        val s = sin(pad.yaw)
        fun corner(dx: Float, dz: Float, up: Float): Offset {
            val ox = dx * c - dz * s
            val oz = dx * s + dz * c
            return px(i + oz, pad.x + ox, up)
        }
        val hw = pad.width / 2
        val hd = pad.depth / 2
        val thick = 0.2f
        // Ground shadow and the floor's glow under a lit pad.
        val centre = px(i.toFloat(), pad.x, 0f)
        val unit = lens / z
        scale(1f, 0.38f, Offset(centre.x, centre.y)) {
            drawCircle(
                Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.55f * fog), Color.Transparent), centre, pad.width * unit * 0.95f),
                pad.width * unit * 0.95f, centre,
            )
        }
        // Front face (the slab's thickness), then the top.
        val front = Path().apply {
            val a = corner(-hw, hd, thick); val b = corner(hw, hd, thick); val d = corner(hw, hd, 0f); val e = corner(-hw, hd, 0f)
            moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(d.x, d.y); lineTo(e.x, e.y); close()
        }
        drawPath(front, lerp(base, Color.Black, 0.35f).copy(alpha = fog))
        drawPath(front, edge.copy(alpha = (0.28f + 0.4f * glow) * fog), style = Stroke(1.dp.toPx(), join = StrokeJoin.Round))
        val top = Path().apply {
            val a = corner(-hw, -hd, thick); val b = corner(hw, -hd, thick); val d = corner(hw, hd, thick); val e = corner(-hw, hd, thick)
            moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(d.x, d.y); lineTo(e.x, e.y); close()
        }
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
        if (glow > 0.03f) {
            drawCircle(
                Brush.radialGradient(listOf(hit.copy(alpha = 0.75f * glow * fog), Color.Transparent), Offset(centre.x, (farEdge.y + nearEdge.y) / 2), pad.width * unit * 1.5f),
                pad.width * unit * 1.5f, Offset(centre.x, (farEdge.y + nearEdge.y) / 2), blendMode = BlendMode.Plus,
            )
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
    // The marble: trail, shadow, halo, the glass, its highlights.
    val p = world.along()
    val x = world.across()
    val up = world.height()
    val radius = 0.34f
    val ground = px(p, x, 0f)
    val unit = lens / depth(p)
    val r = radius * unit
    world.trail.forEachIndexed { n, t ->
        val g = px(t[0], t[1], t[2] + radius)
        val tr = r * (0.75f - n * 0.07f)
        drawCircle(
            Brush.radialGradient(listOf(lighten(colours.accent).copy(alpha = 0.45f * (1f - n / 7f)), Color.Transparent), g, tr),
            tr, g, blendMode = BlendMode.Plus,
        )
    }
    scale(1f, 0.38f, ground) {
        drawCircle(Color.Black.copy(alpha = (0.5f - up * 0.25f).coerceAtLeast(0.15f)), r * (1.1f + up * 0.35f), ground)
    }
    val centre = px(p, x, up + radius)
    val flare = (world.glow[world.to] ?: 0f).coerceAtMost(1f)
    drawCircle(
        Brush.radialGradient(listOf(lighten(colours.accent).copy(alpha = 0.40f + 0.3f * flare), Color.Transparent), centre, r * 3.2f),
        r * 3.2f, centre, blendMode = BlendMode.Plus,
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
    // Vignette and a lift at the horizon, for the lens.
    drawRect(Brush.radialGradient(0.55f to Color.Transparent, 1f to dim.copy(alpha = 0.7f), center = Offset(centreX, h * 0.55f), radius = w * 0.75f))
    if (calm) drawContext.canvas.restore()
}

private fun lighten(c: Color) = Color(c.red + (1f - c.red) * 0.45f, c.green + (1f - c.green) * 0.45f, c.blue + (1f - c.blue) * 0.45f)
