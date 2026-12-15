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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.drawText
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
    val base = if (saturation >= 0.22) c else NowColours(Color(0xFF6C8CFF), Color(0xFFB57BFF), Color(0xFFFF7DB6), c.deep)
    return NowColours(neon(base.accent), neon(base.second), neon(base.third), base.deep)
}

/** A musical note let go by a landing: it rises from the pad, swaying, and fades. */
internal class Note(val pad: Int, val kind: Int, val colour: Int, val size: Float, val phase: Float, var age: Float = 0f)

/** A pad that has just been hit, ringing out. */
internal class Ring(val pad: Int, val colour: Int, var age: Float = 0f)

/**
 * The pads the marble falls through, in world units (one unit is a third of the screen's height), y growing
 * downward. They are laid out the same way every time from the song's seed, alternating left and right.
 *
 * A flight from one pad to the next is a real fall: the marble leaves the pad rising to an apex, then falls
 * under gravity to the next pad. The shape of a flight as a share of its time depends only on the apex and the
 * drop, so [flight] needs only that share, and the song decides how fast the share goes by.
 */
internal class Course(private val seed: Int) {
    private val ys = ArrayList<Float>().apply { add(0f) }
    private val phase = seed.mod(628) / 100f

    private fun noise(i: Int, k: Int): Float {
        val v = sin(i * 12.9898 + k * 78.233 + seed * 0.001) * 43758.5453
        return (v - floor(v)).toFloat()
    }

    /** True for a few small pads laid across the course as a metal rail, like the bars of a xylophone. */
    fun isRest(j: Int) = j > 0 && noise(j, 7) > 0.64f

    /** True for a rest pad reached by a steep wire chute (a bingo cage's swoop) rather than a solid ramp: the quick drop. */
    fun isChute(j: Int) = isRest(j) && noise(j, 9) > 0.45f

    /** How far pad [j + 1] lies below pad [j]. */
    fun drop(j: Int): Float = if (isChute(j + 1)) 0.9f else if (isRest(j + 1)) 0.5f else 0.62f + 0.22f * noise(j, 6)

    fun y(j: Int): Float {
        while (ys.size <= j) {
            val k = ys.size - 1
            ys.add(ys[k] + drop(k))
        }
        return ys[j.coerceAtLeast(0)]
    }

    fun x(j: Int): Float {
        // Off the end of a ramp the marble carries on the way it was going, so the next pad lies beyond the ramp's end.
        if (j >= 2 && isRest(j - 1)) {
            val ran = x(j - 1) - x(j - 2)
            return x(j - 1) + (if (ran >= 0f) 1f else -1f) * (0.55f + 0.5f * noise(j, 4))
        }
        val side = if (j.mod(2) == 0) -1f else 1f
        val reach = if (isRest(j)) 0.12f else 0.38f + 0.5f * noise(j, 1)
        return side * reach + 0.3f * sin(j * 0.7f + phase)
    }

    /** The slab's turn in radians: alternately one way and the other, about 18 degrees, a little different each. */
    fun tilt(j: Int): Float = (if (j.mod(2) == 0) -1f else 1f) * (0.31f + (noise(j, 2) - 0.5f) * 0.24f)

    fun width(j: Int): Float = if (isRest(j)) 0.5f else 0.95f + 0.2f * noise(j, 3)

    fun colour(j: Int): Int = j.mod(3)

    /** Share of a flight with the given [apex] spent rising before the fall begins. */
    fun riseShare(j: Int, apex: Float): Float = sqrt(apex) / (sqrt(apex) + sqrt(apex + drop(j)))

    /** Fills [out] with the marble's x and y after share [u] of the flight from pad [j] to the next. */
    fun flight(j: Int, u: Float, apex: Float, out: FloatArray) {
        val dy = drop(j)
        val ua = riseShare(j, apex)
        val y0 = y(j)
        out[1] = if (u < ua) {
            val s = u / ua
            y0 - apex * (1f - (1f - s) * (1f - s))
        } else {
            val s = ((u - ua) / (1f - ua)).coerceIn(0f, 1f)
            y0 - apex + (apex + dy) * s * s
        }
        val ease = u * u * (3f - 2f * u)
        val x0 = x(j)
        out[0] = x0 + (x(j + 1) - x0) * (0.7f * u + 0.3f * ease)
    }
}

/**
 * The marble run as a small simulation. The marble is always falling from pad to pad, and the song decides
 * when it lands. With lyrics ([words]) it lands on each sung word at the word's time; the flight to a word starts
 * once the word is under a second away. In between (an intro, a long instrumental, a held note, no lyrics at all)
 * it lands on each beat it hears, at the pace of the beats it has been hearing, so it moves with the music rather
 * than waiting for the words.
 */
internal class MarbleWorld(private val seed: Int, val words: WordTrack? = null) {
    val course = Course(seed)

    /** The pad the marble last landed on, and how far through its flight to the next it is. */
    var pad = 0
        private set
    var u = 0f
        private set

    /** How high the current flight rises. */
    private var apex = 0.2f
    private var seconds = LIVE_SECONDS
    private var rate = 1f / LIVE_SECONDS
    private var lastOnsetAt = -1f
    private var landedStrength = 0.5f
    private var landedBand = 0.5f

    /** The pulse of the song, from the hits heard; while it is locked the marble lands on its beats. */
    val beat = BeatClock()

    /** When the current flight left its pad, and how far the marble has turned (radians), for the rolling. */
    private var departAt = 0f
    var roll = 0f
        private set
    private var lastX = 0f

    /** True while the marble rides a rail down to a rest pad rather than falling. */
    val rolling: Boolean get() = course.isRest(pad + 1)

    /** The word the current flight lands on, or -1 while it follows the beat; and the next word still to come. */
    private var targetWord = -1
    private var nextWord = 0
    private var lastPosition = -1L

    val glow = HashMap<Int, Float>()

    /** The sung word each pad was landed on, shown beside the tube while it is lit. */
    val said = HashMap<Int, String>()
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

    /** True while the current flight is timed to a sung word, not to the beat. */
    val onAWord: Boolean get() = targetWord >= 0

    private fun bandColour(band: Float) = if (band < 0.33f) 0 else if (band < 0.66f) 1 else 2

    /**
     * A hit in the sound. Following the beat, the marble lands on it: early in a flight it is only an accent;
     * later the flight is hurried so that the landing falls on the hit, in about 70 ms. Timed to a word, a hit
     * only makes the pad ahead flare.
     */
    fun onset(strength: Float, band: Float) {
        if (lastOnsetAt >= 0f) {
            val gap = clock - lastOnsetAt
            if (gap in 0.2f..1.2f) seconds += (gap.coerceIn(0.28f, 0.8f) - seconds) * 0.3f
        }
        lastOnsetAt = clock
        beat.hit(clock, strength, band)
        if (targetWord >= 0) {
            light(target(), 0.2f + 0.3f * strength, bandColour(band), ring = false)
            return
        }
        landedStrength = strength
        landedBand = band
        if (beat.locked(clock)) {
            // The marble lands on the predicted beat, not on this hit: the hit only lights the pad ahead.
            light(target(), 0.15f + 0.25f * strength, bandColour(band), ring = false)
            return
        }
        if (u > 0.25f) rate = max(rate, (1f - u) / 0.07f) else light(target(), 0.2f + 0.3f * strength, bandColour(band), ring = false)
    }

    private fun landed(weight: Float, colour: Int, word: Boolean) {
        pad++
        u = 0f
        // The end of a ramp is not a landing: the marble runs off it and falls on, with nothing struck.
        if (!course.isRest(pad)) {
            squash = 1f
            light(pad, 0.5f + 0.45f * weight, colour, ring = true)
            val kind = if (weight > 0.65f) 2 else if (weight > 0.4f) 0 else 1
            notes.add(Note(pad, kind, colour, 0.6f + 0.7f * weight, hash(pad, 22) * 6.28f))
            if (notes.size > 4) notes.removeAt(0)
        }
        // The next flight: its height from the song's liveliness, or from the word it is going to.
        val pace = if (beat.locked(clock)) beat.period else seconds
        apex = if (course.isRest(pad + 1) || course.isRest(pad)) 0f
        else 0.10f + 0.24f * (if (word) weight else landedStrength) * (0.7f + 0.6f * mood) * (pace / 0.5f).let { it * it }.coerceIn(0.5f, 1.4f)
        departAt = clock
        rate = 1f / seconds
    }

    private fun light(at: Int, amount: Float, colour: Int, ring: Boolean) {
        glow[at] = maxOf(glow[at] ?: 0f, amount)
        flash[at] = colour
        if (ring) {
            rings.add(Ring(at, colour))
            if (rings.size > 4) rings.removeAt(0)
        }
    }

    /**
     * Moves the world on by [dt] seconds. [positionMillis] is where the song is (for the words) and [playing] says
     * whether it is moving: paused, the marble waits on its pad.
     */
    fun step(dt: Float, positionMillis: Long = -1L, playing: Boolean = true) {
        clock += dt
        val track = words
        var remaining = Float.MAX_VALUE
        if (track != null && positionMillis >= 0) {
            // A jump in the song (a seek): forget the flight that was timed to a word and find the next word again.
            if (lastPosition >= 0 && (positionMillis < lastPosition - 300 || positionMillis > lastPosition + 2500)) {
                targetWord = -1
                u = 0f
                nextWord = track.firstAfter(positionMillis)
            }
            lastPosition = positionMillis
            while (nextWord < track.words && track.landAt[nextWord] < positionMillis - 60) nextWord++
            if (nextWord < track.words) remaining = (track.landAt[nextWord] - positionMillis) / 1000f
            if (targetWord < 0 && remaining < RETARGET_SECONDS && playing) {
                targetWord = nextWord
                apex = 0.10f + 0.24f * track.weight(nextWord) * (0.7f + 0.6f * mood)
            }
        }
        if (playing) {
            if (targetWord >= 0 && track != null) {
                val left = (track.landAt[targetWord] - positionMillis) / 1000f
                if (left <= 0.02f || u >= 1f) {
                    landed(track.weight(targetWord), pad.mod(3), true)
                    said[pad] = track.texts[targetWord]
                    if (said.size > 12) said.remove(said.keys.minOrNull())
                    nextWord = targetWord + 1
                    targetWord = -1
                } else {
                    // Arrive exactly when the word is sung: the share left shrinks in step with the time left.
                    u += (1f - u) * (dt / left).coerceAtMost(1f)
                }
            } else if (beat.locked(clock)) {
                // Land on the beat: the first predicted beat at least half a period after leaving the pad.
                val due = beat.next(departAt + 0.55f * beat.period)
                val span = (due - departAt).coerceAtLeast(0.15f)
                u = max(u, ((clock - departAt) / span).coerceIn(0f, 1f))
                if (clock >= due) landed(landedStrength, bandColour(landedBand), false)
            } else {
                u += rate * dt
                if (u >= 1f) landed(landedStrength, bandColour(landedBand), false)
            }
        }
        val uu = u.coerceIn(0f, 1f)
        if (rolling) {
            // Down a rail: it starts slowly and gathers speed, as a marble on a slope does.
            val s = uu * uu.let { Math.pow(it.toDouble(), if (course.isChute(pad + 1)) 1.0 else 0.6).toFloat() }
            x = course.x(pad) + (course.x(pad + 1) - course.x(pad)) * s
            y = course.y(pad) + (course.y(pad + 1) - course.y(pad)) * s
            roll += (x - lastX) / 0.24f
        } else {
            course.flight(pad, uu, apex, at)
            x = at[0]
            y = at[1]
            roll += dt * 2.5f * (if (pad.mod(2) == 0) 1f else -1f)
        }
        lastX = x
        // The camera follows the smooth descent of the course, not each bounce, so the marble is seen to bounce
        // and the world does not shake.
        val base = course.y(pad) + (course.y(pad + 1) - course.y(pad)) * u.coerceIn(0f, 1f)
        val first = clock <= dt * 1.5f
        val follow = if (first) 1f else 1f - exp(-dt / 0.16f)
        camY += (base + 0.25f - camY) * follow
        camX += (x * 0.5f - camX) * (if (first) 1f else 1f - exp(-dt / 0.45f))
        squash *= exp(-dt * 16f)
        val fade = exp(-dt * 2.2f)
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

        /** A flight starts to follow a word once the word is this close, in seconds. */
        const val RETARGET_SECONDS = 0.6f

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
    val tube = ImageBitmap.imageResource(R.drawable.fx_tube)
    val tubeGlow = ImageBitmap.imageResource(R.drawable.fx_tubeglow)
    val ramps = listOf(R.drawable.fx_ramp24, R.drawable.fx_ramp46, R.drawable.fx_ramp68).map { ImageBitmap.imageResource(it) }
    val rampGlow = listOf(R.drawable.fx_rampglow24, R.drawable.fx_rampglow46, R.drawable.fx_rampglow68).map { ImageBitmap.imageResource(it) }
    val chutes = listOf(R.drawable.fx_chute24, R.drawable.fx_chute46, R.drawable.fx_chute68).map { ImageBitmap.imageResource(it) }
    val chuteGlow = listOf(R.drawable.fx_chuteglow24, R.drawable.fx_chuteglow46, R.drawable.fx_chuteglow68).map { ImageBitmap.imageResource(it) }
    val notes = listOf(R.drawable.fx_note1, R.drawable.fx_note2, R.drawable.fx_note3, R.drawable.fx_note4).map { ImageBitmap.imageResource(it) }
    val time = rememberTicker(animated, 16)
    val world = remember(seed, animated, track) { if (animated) MarbleWorld(seed, track) else MarbleWorld.preview(seed) }
    val last = remember { longArrayOf(0L, 0L) }
    val palette = remember(colours) { marblePalette(colours) }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 24)
    androidx.compose.foundation.layout.Box(modifier.fillMaxSize()) {
        // The soft things (blooms, specks, the far pads) at half resolution: the TV is short of fill rate and
        // they do not need the pixels. The sharp things (pads, notes, marble) are drawn after, at full size.
        HalfRes {
            Canvas(Modifier.fillMaxSize()) {
                time.value
                scene(world, palette, ball, tube, tubeGlow, ramps, rampGlow, chutes, chuteGlow, notes, pulse.beat(), pulse.brightness(), calm, back = true)
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val now = time.value
            if (animated && now != last[0]) {
                val dt = ((now - last[0]).coerceIn(0L, 100L)) / 1000f
                last[0] = now
                val heard = pulse.takeOnset()
                if (heard != null) world.onset(heard.strength, heard.band)
                else if (!pulse.live && now - last[1] > (60_000f / (82f + 40f * pulse.energy())).toLong()) {
                    // Nothing to hear: keep a gentle drawn pulse going.
                    last[1] = now
                    world.onset(0.55f, ((now / 700) % 3) / 2f)
                }
                world.mood += (pulse.energy().coerceIn(0f, 1f) - world.mood) * (1f - exp(-dt * 1.2f))
                world.step(dt, if (track != null) where.value() else -1L, playing)
            }
            scene(world, palette, ball, tube, tubeGlow, ramps, rampGlow, chutes, chuteGlow, notes, pulse.beat(), pulse.brightness(), calm, back = false, words = measurer)
        }
    }
}

private fun DrawScope.scene(world: MarbleWorld, colours: NowColours, ball: ImageBitmap, tube: ImageBitmap, tubeGlow: ImageBitmap, ramps: List<ImageBitmap>, rampGlow: List<ImageBitmap>, chutes: List<ImageBitmap>, chuteGlow: List<ImageBitmap>, noteArt: List<ImageBitmap>, beat: Float, brightness: Float, calm: Boolean, back: Boolean, words: androidx.compose.ui.text.TextMeasurer? = null) {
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
            val tw = unit * 0.95f
            val th = tw * tube.height / tube.width
            scale(if (k.mod(2) == 0) 1f else -1f, 1f, c) {
                drawImage(tube, dstOffset = IntOffset((c.x - tw / 2).toInt(), (c.y - th / 2).toInt()), dstSize = IntSize(tw.toInt(), th.toInt()), alpha = 0.3f)
            }
        }

        if (calm) drawContext.canvas.restore()
        return
    }
    // The pads: those just passed, the ones the marble is on and heading for, and the ones further down.
    val first = (world.pad - 1).coerceAtLeast(0)
    // Solid ramps (Kenney's CC0 Marble Kit, rendered in Blender): one down to every rest pad. The marble rides the run
    // from the high end to the low end, and the run lights up in the cover's colour while it is on it.
    for (j in first..world.pad + 6) {
        if (!course.isRest(j + 1)) continue
        val below = course.y(j) - world.y
        val seen = (if (below > 0f) 1f - below / 4.6f else 1f + below / 2.6f).coerceIn(0f, 1f)
        if (seen < 0.04f) continue
        val a = Offset(sx(course.x(j)), sy(course.y(j)))
        val b = Offset(sx(course.x(j + 1)), sy(course.y(j + 1)))
        val dx = b.x - a.x
        val dy = b.y - a.y
        val length = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (length < 4f) continue
        val mirror = dx < 0f
        val want = Math.atan2(dy.toDouble(), Math.abs(dx).toDouble())
        // The picture whose run is closest to this slope, turned and stretched the rest of the way.
        // A steep, quick drop is a wire chute like a bingo cage's; a gentler run is a solid ramp.
        val chute = course.isChute(j + 1)
        val specs = if (chute) CHUTES else RAMPS
        val art = if (chute) chutes else ramps
        val artGlow = if (chute) chuteGlow else rampGlow
        var pick = 0
        for (k in specs.indices) {
            if (Math.abs(specs[k].angle - want) < Math.abs(specs[pick].angle - want)) pick = k
        }
        val spec = specs[pick]
        val scaleBy = length / spec.length
        val turn = Math.toDegrees(want - spec.angle).toFloat()
        val lit = maxOf(world.glow[j + 1] ?: 0f, if (world.pad == j && world.rolling) 0.85f else 0f)
        withTransform({
            translate(a.x, a.y)
            scale(if (mirror) -1f else 1f, 1f, Offset.Zero)
            rotate(turn, Offset.Zero)
            scale(scaleBy, scaleBy, Offset.Zero)
            translate(-spec.sx, -spec.sy)
        }) {
            drawImage(art[pick], alpha = seen)
            if (lit > 0.03f) {
                val filter = androidx.compose.ui.graphics.ColorFilter.tint(neon(colours.trio[course.colour(j)]), BlendMode.Modulate)
                drawImage(artGlow[pick], alpha = (lit * 1.3f).coerceAtMost(1f) * seen, colorFilter = filter, blendMode = BlendMode.Plus)
            }
        }
    }
    for (j in first..world.pad + 6) {
        if (course.isRest(j)) continue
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
        rotate(Math.toDegrees(course.tilt(j).toDouble()).toFloat() * (if (rail) 0.5f else 2.2f), Offset(cx, cy)) {
            if (rail) {
                drawRoundRect(lerp(tint, Color.Black, 0.75f).copy(alpha = seen), Offset(left, top + thick), Size(wpx, hpx), corner)
                drawRoundRect(Color(0xFFD5DCE6).copy(alpha = 0.85f * seen), Offset(left, top), Size(wpx, hpx), corner)
                drawRoundRect(Color.White.copy(alpha = 0.8f * seen), Offset(left, top), Size(wpx, hpx * 0.45f), corner)
            } else {
                // A dark glass tube, rendered in Blender, that lights up in the cover's colour when the marble lands.
                // Every other one is turned the other way, as in the reference videos.
                val tubeW = wpx * 1.2f
                val tubeH = tubeW * tube.height / tube.width
                val flip = if (j.mod(2) == 0) 1f else -1f
                scale(flip, 1f, Offset(cx, cy)) {
                    val at = IntOffset((cx - tubeW / 2).toInt(), (cy - tubeH / 2).toInt())
                    val size = IntSize(tubeW.toInt().coerceAtLeast(1), tubeH.toInt().coerceAtLeast(1))
                    drawImage(tube, dstOffset = at, dstSize = size, alpha = seen)
                    if (glow > 0.02f) {
                        val vivid = neon(tint)
                        val filter = androidx.compose.ui.graphics.ColorFilter.tint(vivid, BlendMode.Modulate)
                        drawImage(tubeGlow, dstOffset = at, dstSize = size, alpha = (glow * 1.5f).coerceAtMost(1f) * seen, colorFilter = filter, blendMode = BlendMode.Plus)
                        // Over-bright while it is fresh: the second pass is what makes the tube look lit from inside.
                        if (glow > 0.45f) drawImage(tubeGlow, dstOffset = at, dstSize = size, alpha = (glow - 0.45f) * 1.6f * seen, colorFilter = filter, blendMode = BlendMode.Plus)
                    }
                }
            }
        }
        // The sung word, lit beside its tube for as long as the tube glows: the marble "plays" the lyric.
        val said = world.said[j]
        if (said != null && words != null && glow > 0.08f) {
            val style = androidx.compose.ui.text.TextStyle(
                color = Color.White, fontSize = 22.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                shadow = androidx.compose.ui.graphics.Shadow(neon(colours.trio[course.colour(j)]).copy(alpha = 0.9f), Offset.Zero, 14f),
            )
            val laid = words.measure(said, style)
            val side = if (j.mod(2) == 0) -1f else 1f
            var at = Offset(cx + side * (course.width(j) * unit * 0.62f) - laid.size.width / 2f, sy(course.y(j)) - laid.size.height / 2f - unit * 0.28f)
            // Never over the cover and the title, which sit at the top left.
            if (at.y < size.height * 0.3f && at.x < size.width * 0.4f) at = Offset(size.width * 0.4f, at.y)
            drawText(laid, topLeft = at, alpha = (glow * 1.6f).coerceAtMost(1f) * seen)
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
    val r = 0.24f * unit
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
        rotate(Math.toDegrees(world.roll.toDouble()).toFloat(), centre) {
            drawImage(ball, dstOffset = IntOffset((centre.x - r).toInt(), (centre.y - r).toInt()), dstSize = IntSize((r * 2).toInt(), (r * 2).toInt()))
        }
    }
    if (calm) drawContext.canvas.restore()
}

/** Where the run starts and ends in each ramp picture (pixels), and the length and angle between them. */
private class RampSpec(val sx: Float, val sy: Float, ex: Float, ey: Float) {
    val length = Math.hypot((ex - sx).toDouble(), (ey - sy).toDouble()).toFloat()
    val angle = Math.atan2((ey - sy).toDouble(), (ex - sx).toDouble())
}

private val RAMPS = listOf(
    RampSpec(49.6f, 103.5f, 462.4f, 268.5f),
    RampSpec(83.6f, 86.3f, 397.4f, 345.7f),
    RampSpec(105.9f, 60.9f, 275.1f, 383.1f),
)

private val CHUTES = listOf(
    RampSpec(23.6f, 58.2f, 413.4f, 332.8f),
    RampSpec(47.8f, 44.5f, 344.2f, 408.4f),
    RampSpec(66.1f, 27.4f, 225.9f, 450.6f),
)

/** A colour pushed to full glow, as the lit tubes of the reference videos are: the cover's hue, at least 70% saturated, at full brightness. */
private fun neon(c: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    hsv[1] = maxOf(hsv[1], 0.7f)
    hsv[2] = 1f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

private fun lighten(c: Color) = Color(c.red + (1f - c.red) * 0.45f, c.green + (1f - c.green) * 0.45f, c.blue + (1f - c.blue) * 0.45f)
