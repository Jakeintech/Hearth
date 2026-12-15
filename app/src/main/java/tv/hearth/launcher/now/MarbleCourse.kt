package tv.hearth.launcher.now

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The marble run, without any drawing. Lengths are shares of the screen's height (so the screen is 1 high and WIDE
 * wide), y grows downward, and time is counted in beats of the song.
 */

internal const val WIDE = 16f / 9f

/** The tube as it shows: every one leans the same way, open end down and to the left. Half its width and height, and its size. */
internal const val TUBE_HALF_W = 0.1355f
internal const val TUBE_HALF_H = 0.1206f
private const val TUBE_LENGTH = 0.2426f
private const val TUBE_ACROSS = 0.0852f
private const val LEAN_X = 0.766f
private const val LEAN_Y = 0.643f

internal const val MARBLE_RADIUS = 0.0389f

/** Where the marble's centre is, from the tube's, as it lands on top of it. */
private const val TOUCH_X = 0.012f
private const val TOUCH_Y = -0.098f

/**
 * One tube of the run. The marble lands on it at [beat], [beats] after the one before, over a wire when [ride]. Its colour comes
 * from its [row] and its [place] along it, 0 to 1 (see [Shades]).
 */
internal class Stop(val x: Float, val y: Float, val beat: Double, val beats: Float, val ride: Boolean, val row: Int, val place: Float, val part: Part) {
    val touchX get() = x + TOUCH_X
    val touchY get() = y + TOUCH_Y
}

/** The line a marble's centre takes along a wire: steep at the top, then running out level, never uphill. */
internal class Ride(val ax: Float, val ay: Float, val bx: Float, val by: Float) {
    private val run = bx - ax
    private val drop = by - ay
    private val along = FloatArray(STEPS + 1)

    init {
        var length = 0f
        var px = ax
        var py = ay
        for (i in 1..STEPS) {
            val t = i.toFloat() / STEPS
            val x = x(t)
            val y = y(t)
            length += sqrt((x - px) * (x - px) + (y - py) * (y - py))
            along[i] = length
            px = x
            py = y
        }
    }

    val length: Float get() = along[STEPS]

    private fun curve(a: Float, b: Float, t: Float): Float {
        val s = 1 - t
        return 3 * s * s * t * a + 3 * s * t * t * b + t * t * t
    }

    fun x(t: Float) = ax + run * curve(0.22f, 0.62f, t)
    fun y(t: Float) = ay + drop * curve(0.42f, 0.97f, t)

    /** The curve's own parameter after [share] of its length, so that speed along the wire is even. */
    fun at(share: Float): Float {
        val want = share.coerceIn(0f, 1f) * length
        var i = 1
        while (i < STEPS && along[i] < want) i++
        val step = along[i] - along[i - 1]
        return (i - 1 + (if (step > 0f) ((want - along[i - 1]) / step).coerceIn(0f, 1f) else 0f)) / STEPS
    }

    private companion object { const val STEPS = 32 }
}

/**
 * The tubes, laid one after another as the song goes: a row of a few to the left, a wire down to its last, a shorter
 * row back to the right, and down again. It drifts left, so what has been played moves away up and to the right, clear
 * of the title.
 * The music sets the spacing and the wires. A tube never moves once it is laid.
 */
internal class Course(private val seed: Int) {
    val stops = ArrayList<Stop>()
    private val rides = HashMap<Int, Ride>()

    /** Which way the row runs (-1 is left), and how many tubes it still has to come. */
    private var way = -1
    private var left = 4
    private var row = 0

    /** Set while words stand to the left: the run then stays between 0 and this, and does not drift. */
    var room: Float? = null
    private var laid = 0
    private var wired = false
    private var lastPart = Part.Normal

    /** A chorus has begun and its wire is still to be laid. */
    private var opening = false

    init {
        stops.add(Stop(0f, 0f, 0.0, 1f, false, 0, 0f, Part.Normal))
    }

    private fun noise(i: Int, k: Int): Float {
        val v = sin(i * 12.9898 + k * 78.233 + seed * 0.001) * 43758.5453
        return (v - floor(v)).toFloat()
    }

    /** The wire into stop [j], or null when the marble drops there. */
    fun ride(j: Int): Ride? {
        if (j !in 1..stops.lastIndex || !stops[j].ride) return null
        return rides.getOrPut(j) { Ride(stops[j - 1].touchX, stops[j - 1].touchY, stops[j].touchX, stops[j].touchY) }
    }

    /**
     * Lays the next tube for music that feels like [feel] with [period] seconds to the beat. [sung] says whether a word
     * starts about that beat: where words come quickly the marble lands on the half beat too.
     */
    fun lay(feel: Feel, period: Float, sung: (Double) -> Boolean = { false }) {
        val n = stops.size
        val last = stops.last()
        if (feel.part == Part.Chorus && lastPart != Part.Chorus) opening = true
        lastPart = feel.part
        val between = last.beat % 1.0 != 0.0
        val walls = room
        val stride = step(period).first
        // A chorus opens with a big wire, so a row to the right is cut short for it (but not to a single tube).
        val turn = if (walls == null) left <= 0 || opening && way > 0 && laid >= 2
        else if (way > 0) last.x + 0.95f * min(stride, WIDE * 0.120f) > walls || opening && last.x > 0.6f * walls
        else last.x < 0.6f * stride
        if (turn) {
            way = -way
            row++
            // A row and its wire fit the screen with room to spare: slow music takes longer steps, so it gets fewer.
            left = if (way < 0) (1 + (ROW - wire(feel, period).first) / step(period).first).toInt().coerceIn(3, 6)
            else if (feel.part == Part.Normal) 2 + (noise(n, 1) * 2).toInt() else 2
            laid = 0
            wired = false
        }
        val lift = opening && way < 0
        // Wires run down and to the left, where nothing stands in front of them: one to a row, at its end, or at the
        // start of a chorus. Between walls it takes the marble the rest of the way to the left one.
        val reach = wire(feel, period).first
        val due = if (walls == null) left == 1 && !wired else last.x in 0.65f * reach..1.3f * reach
        // After a landing between beats the next is on the beat again, whatever else is wanted there.
        val ride = !between && way < 0 && (lift && (walls == null || last.x > 0.65f * reach) || due)
        if (ride) wired = true
        if (ride) opening = false
        val half = between || period >= 0.42f && !ride && !turn && sung(last.beat + 0.5)
        val beats = when {
            ride && (feel.part != Part.Normal || period < 0.45f) -> 2f
            half -> 0.5f
            else -> 1f
        }
        var dx: Float
        var dy: Float
        if (ride) {
            val (run, drop) = wire(feel, period)
            dx = if (walls == null) run else if (last.x < 1.3f * run) last.x else min(run, last.x)
            dy = drop
        } else {
            val (run, drop) = step(beats * period)
            // Rows to the right stay short: the last tube on the left must be clear of the title before the camera can follow.
            dx = if (way > 0) min(run, WIDE * 0.120f) else run
            dy = drop
            // Turning without a wire: straight down on to the start of the next row.
            if (turn && way < 0) { dx = 0f; dy = 0.15f }
        }
        fun at(dx: Float) = if (walls == null) last.x + way * dx else (last.x + way * dx).coerceAtLeast(0f)
        // Keep clear of the tubes already there: a little further along, and if that does not do it, further down.
        var tries = 0
        while (tries < 24 && !clear(at(dx), last.y + dy)) {
            if (turn && way < 0 && !ride || tries % 2 == 1) dy += 0.012f else dx += 0.01f
            tries++
        }
        laid++
        stops.add(Stop(at(dx), last.y + dy, last.beat + beats, beats, ride, row, ((laid - 1) / 4f).coerceAtMost(1f), feel.part))
        left--
    }

    /** Whether a tube at [x], [y] stays off the tubes laid lately. Side by side they may nearly touch, as in a rack. */
    private fun clear(x: Float, y: Float): Boolean {
        for (j in max(0, stops.size - 9)..stops.lastIndex) {
            val dx = x - stops[j].x
            val dy = y - stops[j].y
            val across = abs(dx * LEAN_Y + dy * LEAN_X)
            val along = abs(dx * LEAN_X - dy * LEAN_Y)
            val next = j == stops.lastIndex
            if (across < TUBE_ACROSS * (if (next) 0.92f else 1.12f) && along < TUBE_LENGTH + TUBE_ACROSS * (if (next) 0.2f else 0.9f)) return false
        }
        return true
    }

    companion object {
        /** The widest a row to the left may be. */
        private const val ROW = WIDE * 0.88f

        /** How far it is to the next tube, across and down, when the marble takes [seconds] to get there. */
        private fun step(seconds: Float): Pair<Float, Float> {
            val q = (seconds / 0.5f).coerceIn(0.4f, 2f).pow(0.65f)
            return (WIDE * 0.118f * q).coerceIn(WIDE * 0.092f, WIDE * 0.145f) to (0.056f * q).coerceIn(0.036f, 0.095f)
        }

        /**
         * How far a wire runs and drops. A quick song makes it short and steep, a slow one long and gentle; a quiet
         * passage draws it out, a chorus makes it big; energy steepens it.
         */
        fun wire(feel: Feel, period: Float): Pair<Float, Float> {
            val p = (period / 0.5f).coerceIn(0.55f, 2f)
            val (run, drop) = when (feel.part) {
                Part.Quiet -> 0.230f to 0.080f
                Part.Normal -> 0.185f to 0.130f
                Part.Chorus -> 0.260f to 0.200f
            }
            return (WIDE * run * p.pow(0.65f) * (1.15f - 0.30f * feel.energy)).coerceIn(WIDE * 0.075f, WIDE * 0.32f) to
                (drop * p.pow(-0.25f) * (0.75f + 0.50f * feel.energy)).coerceIn(0.045f, 0.25f)
        }
    }
}

/** A value that moves to its target without overshooting; [half] is the seconds it takes to close half the way. */
private class Glide(private val half: Float) {
    var at = 0f
    private var speed = 0f

    fun to(target: Float, dt: Float) {
        val w = 1.678f / half
        val e = exp(-w * dt)
        val off = at - target
        val k = (speed + w * off) * dt
        at = target + (off + k) * e
        speed = (speed - w * k) * e
    }

    fun set(v: Float) { at = v; speed = 0f }
    fun stop(v: Float) { at = v; speed = 0f }
}

/**
 * The run in motion: the marble on its course, the lit tubes and the camera. The marble leaves each tube and reaches
 * the next exactly on the beats they were laid for, so being on time is only a matter of [BeatHand] being right.
 */
internal class MarbleWorld(seed: Int, var words: WordTrack? = null, beside: Boolean = false) {
    val course = Course(seed)

    /** Whether the left of the screen, from top to bottom, is kept for words. It can be given back at any time. */
    var beside = beside
        set(value) { field = value; course.room = if (value) ROOM else null }

    init { this.beside = beside }

    val hand = BeatHand()

    /** The tube the marble last landed on, and how far it is to the next, 0 to 1. */
    var pad = 0
        private set
    var u = 0f
        private set

    var x = course.stops[0].touchX
        private set
    var y = course.stops[0].touchY
        private set

    /** How far the marble has turned, in whole turns. */
    var roll = 0f
        private set

    /** The middle of the screen in the world, and how close it is (1 is normal). */
    var camX = 0f
        private set
    var camY = 0f
        private set
    var zoom = 1f
        private set

    private val glideX = Glide(0.40f)
    private val glideY = Glide(0.45f)
    private val glideZoom = Glide(0.9f)
    private var started = false

    val rolling: Boolean get() = course.stops[pad + 1].ride

    fun screenX(wx: Float) = WIDE / 2 + (wx - camX) * zoom
    fun screenY(wy: Float) = 0.5f + (wy - camY) * zoom

    /** How brightly tube [j] is lit, 0 to 1: full as it is struck, sinking over a few beats, then dying away. */
    fun light(j: Int): Float {
        if (j > pad) return 0f
        val age = (hand.beat - course.stops[j].beat).toFloat()
        return when {
            age < HOLD -> 1f - (1f - HELD) * sqrt(age / HOLD)
            age < GONE -> HELD * (1f - (age - HOLD) / (GONE - HOLD))
            else -> 0f
        }
    }

    /** 1 as tube [j] is struck, gone a moment later. */
    fun flash(j: Int): Float = if (j > pad) 0f else exp(-((hand.beat - course.stops[j].beat) * hand.period / 0.07).toFloat())

    /**
     * Moves everything on to the moment [now] (seconds, any steady clock). [grid] is where the beats fall on that
     * clock, or null; [position] is where the song is, for the words, or negative.
     */
    fun step(now: Double, dt: Float, grid: BeatGrid? = null, feel: Feel = Feel(), position: Long = -1L, playing: Boolean = true, idle: Double = 0.5): Int {
        if (dt <= 0f && started) return 0
        var landed = 0
        if (playing) hand.step(now, dt.toDouble(), grid, idle)
        while (course.stops.last().beat < hand.beat + AHEAD) {
            course.lay(feel, hand.period.toFloat()) { beat -> sung(beat, position) }
        }
        while (hand.beat >= course.stops[pad + 1].beat) { pad++; landed++ }
        val from = course.stops[pad]
        val to = course.stops[pad + 1]
        u = ((hand.beat - from.beat) / (to.beat - from.beat)).toFloat().coerceIn(0f, 1f)
        val px = x
        val py = y
        val ride = course.ride(pad + 1)
        if (ride != null) {
            // Already moving as it meets the wire, and gathering speed down it.
            val t = ride.at(0.65f * u + 0.35f * u * u)
            x = ride.x(t)
            y = ride.y(t)
        } else {
            fall(from, to, u)
        }
        val gone = sqrt((x - px) * (x - px) + (y - py) * (y - py))
        roll += gone / (2 * Math.PI.toFloat() * MARBLE_RADIUS) * (if (to.x >= from.x) 1f else -1f)
        look(dt, feel)
        started = true
        return landed
    }

    /** Whether a sung word starts about [beat]. */
    private fun sung(beat: Double, position: Long): Boolean {
        val words = words ?: return false
        if (position < 0) return false
        val at = position + ((beat - hand.beat) * hand.period * 1000).toLong()
        val near = (hand.period * 250).toLong()
        val next = words.firstAfter(at - near)
        return next < words.words && words.landAt[next] < at + near
    }

    /** A bounce off one tube and a fall on to the next, under one pull of gravity. */
    private fun fall(from: Stop, to: Stop, u: Float) {
        val seconds = ((to.beat - from.beat) * hand.period).toFloat()
        val up = (0.055f * (seconds / 0.5f).pow(0.9f)).coerceIn(0.02f, 0.12f)
        val down = up + max(0f, to.touchY - from.touchY)
        val top = sqrt(up) / (sqrt(up) + sqrt(down))
        y = if (u < top) {
            val s = 1 - u / top
            from.touchY - up * (1 - s * s)
        } else {
            val s = (u - top) / (1 - top)
            from.touchY - up + down * s * s
        }
        x = from.touchX + (to.touchX - from.touchX) * u
    }

    /** The course's own place at [beat], without the bounces. */
    private fun along(beat: Double, of: (Stop) -> Float): Float {
        var j = pad
        while (j > 0 && course.stops[j].beat > beat) j--
        while (j < course.stops.lastIndex - 1 && course.stops[j + 1].beat <= beat) j++
        val a = course.stops[j]
        val b = course.stops[j + 1]
        return of(a) + (of(b) - of(a)) * ((beat - a.beat) / (b.beat - a.beat)).toFloat().coerceIn(0f, 1f)
    }

    /** A slow pan down the wall: it follows the course, not the bounces, and keeps every tube off the title. */
    private fun look(dt: Float, feel: Feel) {
        val wantZoom = when (feel.part) { Part.Quiet -> 0.94f; Part.Normal -> 1f; Part.Chorus -> 0.88f }
        if (started) glideZoom.to(wantZoom, dt) else glideZoom.set(wantZoom)
        zoom = glideZoom.at

        // The run so far at just above the middle, with most of the screen for what is to come.
        var mean = 0f
        for (k in 0..4) mean += along(hand.beat + 0.5 * k) { it.touchY } / 5
        val wantY = mean + (0.5f - MARBLE_Y) / zoom - 0.02f
        if (started) glideY.to(wantY, dt) else glideY.set(wantY)
        camY = glideY.at

        if (beside) {
            // The run stays between its walls, so the camera only goes down; the left wall keeps its place at any zoom.
            val still = -TUBE_HALF_W + (WIDE / 2 - TITLE_RIGHT) / zoom
            glideX.set(still)
            camX = still
            return
        }

        var sum = 0f
        for (k in 0..5) sum += along(hand.beat + k) { it.x } / 6
        // The middle of what is coming a little left of centre; the marble itself never near an edge.
        var want = sum + 0.10f * WIDE / zoom
        want = want.coerceIn(x - (0.80f - 0.5f) * WIDE / zoom, x - (0.36f - 0.5f) * WIDE / zoom)
        var hard = Float.MAX_VALUE
        val ease = (TITLE_RIGHT - TITLE_EDGE) / zoom
        for (j in max(0, pad - 12)..min(course.stops.lastIndex, pad + 8)) {
            val s = course.stops[j]
            val top = screenY(s.y - TUBE_HALF_H)
            val bottom = screenY(s.y + TUBE_HALF_H)
            if (bottom < TITLE_TOP) continue
            // The furthest right the camera may look with this tube still right of the title.
            val limit = s.x - TUBE_HALF_W + (WIDE / 2 - TITLE_RIGHT) / zoom
            val below = top - TITLE_BOTTOM
            if (below <= 0f) hard = min(hard, limit + ease)
            // Further down there is still time to pan: the lower a tube is, the further left it may stand.
            val room = max(0f, below - HEAD_START)
            want = min(want, limit + PAN * room * room / (room + 0.06f))
        }
        if (started) glideX.to(want, dt) else glideX.set(min(want, hard))
        if (glideX.at > hard) glideX.stop(hard)
        camX = glideX.at
    }

    companion object {
        /** How many beats ahead the course is laid. */
        const val AHEAD = 12.0

        /** The part of the screen that belongs to the title card, with a margin round it. */
        const val TITLE_EDGE = 0.36f * WIDE
        const val TITLE_TOP = 0.105f
        const val TITLE_BOTTOM = 0.345f

        /** Where the camera aims to keep them, so that it has room to slow down. */
        private const val TITLE_RIGHT = 0.385f * WIDE

        /** How far apart the first and last tubes of a row may be beside the words: all of each on the screen. */
        const val ROOM = WIDE - TITLE_RIGHT - 2 * TUBE_HALF_W - 0.01f

        /** How far below the title a tube has to be in place already, and how far left it may stand for each step lower. */
        private const val HEAD_START = 0.08f
        private const val PAN = 2.4f

        private const val MARBLE_Y = 0.42f
        private const val HOLD = 5f

        /** What is left of a tube's light when it starts to die: well under the one just struck, so the eye goes there. */
        private const val HELD = 0.5f
        private const val GONE = 9f

        /** A world some way into a tune, for a still picture. */
        fun preview(seed: Int): MarbleWorld = MarbleWorld(seed).also { w ->
            repeat(260) { w.step(it * 0.02, 0.02f) }
        }
    }
}
