package tv.hearth.launcher.lumen

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A piece in its place. [zone] is the number of its first light zone, counted from the start of the run. */
internal class Placed(val piece: Piece, val at: V, val heading: Float, val zone: Int, val phrase: Int) {
    private val c = cos(heading)
    private val s = sin(heading)
    fun place(v: V) = v.turned(c, s) + at
    fun turn(v: V) = v.turned(c, s)
    val end = place(piece.end)
    val rough = piece.rough.map(::place)
    val low = rough.minOf { it.z }

    /** The beat the marble enters it on, and when that is on the marble's own clock. */
    var beat = 0.0
    var enters = 0.0

    /** How the marble was moving as it came to this piece, to go back to should the piece be taken away. */
    internal var before: State? = null
}

/** Where the marble is at one moment of its own clock, and everything about the track under it. */
internal class Sample(
    val time: Double, val at: V, val speed: Float, val tangent: V, val left: V, val spin: V, val piece: Int, val zone: Float, val flying: Boolean,
)

/** How the marble moves at the end of what has been laid, so that the next piece can be tried from there. */
internal class State(var time: Double, var at: V, var speed: Float, var side: Float, var sideSpeed: Float, var spin: V)

/**
 * The marble's run: pieces laid one after another for the music, and the marble rolled over each from the speed it left the
 * last one with. The motion is `tools/lumen/ride.py`'s: a solid ball rolling without slipping, rolling resistance, a sideways
 * swing in the groove, and free flight over gaps and off crests. A piece the marble could not run is not laid.
 *
 * The marble's clock is not the viewer's. It is shown at about [SLOW] of its true speed, for the weight of something large, and
 * that share breathes a little so that the marble enters every piece on a beat. Its path and its speed along it are never touched.
 */
internal class Run(private val seed: Int) {
    val placed = ArrayList<Placed>()
    val samples = ArrayList<Sample>()

    /** Held while either list is changed or read: the next piece is worked out on a thread of its own. */
    val lock = Any()

    private var state = State(0.0, V(0f, 0f, 0f), 1.3f, 0f, 0f, V(0f, 0f, 0f))
    private var zones = 0
    private var phrase = 0
    private var inPhrase = 0
    private var beats = 0.0
    private var random = java.util.Random(seed.toLong())
    private val recent = ArrayDeque<String>()

    /** What the music asks for: [energy] 0 to 1, [calm] and [big] for the quiet parts and the choruses, [period] seconds to a beat. */
    class Ask(val energy: Float, val calm: Boolean, val big: Boolean, val period: Float)

    private var wasBig = false

    fun lay(ask: Ask) {
        val from = placed.lastOrNull()
        val at = from?.end ?: V(0f, 0f, 0f)
        val heading = from?.let { it.heading + it.piece.turn } ?: 0f
        val opening = ask.big && !wasBig
        wasBig = ask.big
        var best: Triple<Placed, Pair<List<Sample>, State>, Int>? = null
        var bestCost = Float.MAX_VALUE
        for ((name, fit) in wishes(ask, opening)) for (mirrored in booleanArrayOf(false, true)) {
            val piece = Kit.piece(name, mirrored)
            if (mirrored && !piece.bends) continue
            val here = Placed(piece, at, heading, zones, phrase)
            if (!clear(here)) continue
            val rolled = roll(here, placed.size, state) ?: continue
            val (_, after) = rolled
            // Into how many beats its time fits, shown near the usual pace, and how far off the pace that is.
            val time = (after.time - state.time) / SLOW / ask.period
            val fits = max(1, time.roundToInt())
            val off = abs(ln((time / fits).toFloat()))
            if (off > (if (stuck < 3) 0.42f else 0.75f)) continue
            val want = if (ask.calm) 1.2f else if (ask.big) 2.2f else 1.55f
            val pace = after.speed - want
            val cost = fit + 3.2f * off + (if (ask.big) 0.7f else 1.5f) * pace * pace + (if (after.speed > (if (ask.big) 3.2f else 2.6f)) 2.5f else 0f) + (if (after.speed < 0.95f) 2f else 0f) +
                1.3f * recent.count { it == name } + 0.6f * random.nextFloat() + wander(here)
            if (cost < bestCost) { bestCost = cost; best = Triple(here, rolled, fits) }
        }
        val (chosen, rolled, fits) = best ?: return back()
        chosen.beat = beats
        chosen.enters = state.time
        chosen.before = state
        beats += fits
        synchronized(lock) { placed.add(chosen); samples.addAll(rolled.first) }
        state = rolled.second
        zones += chosen.piece.zones
        recent.addLast(chosen.piece.name)
        if (recent.size > 5) recent.removeFirst()
        // A phrase is a few pieces in one family of colours.
        if (++inPhrase >= 4 || opening) { phrase++; inPhrase = 0 }
        stuck = 0
    }

    private var stuck = 0

    /** Nothing fits here: take the last pieces away again and go another way. Never one that can already be seen. */
    private fun back() = synchronized(lock) {
        stuck++
        val take = min(stuck, max(0, placed.size - keep))
        repeat(take) {
            val gone = placed.removeAt(placed.lastIndex)
            while (samples.isNotEmpty() && samples.last().time > gone.enters + 1e-9) samples.removeAt(samples.lastIndex)
            zones = gone.zone
            beats = gone.beat
            state = gone.before!!
        }
        random = java.util.Random(random.nextLong())
    }

    /** Pieces before this one may already be in view, and stay. */
    @Volatile var keep = 0

    private fun wishes(ask: Ask, opening: Boolean): List<Pair<String, Float>> {
        val v = state.speed
        val list = ArrayList<Pair<String, Float>>()
        fun add(fit: Float, vararg names: String) { for (n in names) list.add(n to fit) }
        when {
            ask.calm -> { add(0f, "sustain_bridge", "lane_change"); add(0.2f, "rest_coast", "straight_long"); add(0.6f, "turn45", "turn90"); add(1.2f, "slalom", "wide_banked90", "hairpin180") }
            ask.big -> {
                add(0f, "downturn180", "spiral270", "down_slalom", "hairpin180"); add(0.3f, "downturn90", "wide_banked90", "rhythm_stair", "slalom")
                add(0.6f, "note_triplet", "turn90", "turn45")
                if (v < 1.6f) add(if (opening) -0.6f else 0.1f, "steep_descent")
            }
            else -> { add(0f, "note_triplet", "turn90", "slalom", "wide_banked90"); add(0.35f, "turn45", "lane_change", "straight_short"); add(0.7f, "bass_resonator", "note_single", "straight_long", "hairpin180", "downturn90") }
        }
        // The jump works from one speed only, so it is taken whenever the marble happens to have it.
        if (!ask.calm && v in 1.45f..1.95f) add(if (ask.big || ask.energy > 0.6f) -2.5f else -1.2f, "jump_transfer")
        if (v > 2.2f) add(if (ask.big) 1.2f else 0.5f, "swell") else if (v > 1.9f) add(1.0f, "swell_low")
        add(1.6f, "rest_coast", "turn45", "turn90", "hairpin180", "downturn180", "straight_short")
        // Painted into a corner, going down is the way out.
        if (stuck > 1) add(1f, "downturn90", "steep_descent", "spiral270", "down_slalom", "note_triplet", "rhythm_stair", "wide_banked90")
        return list
    }

    /** A leaning towards open space: the run turns back rather than wander off. */
    private fun wander(p: Placed): Float {
        val k = max(0, placed.size - 24)
        if (placed.isEmpty()) return 0f
        var x = 0f; var y = 0f
        for (i in k..placed.lastIndex) { x += placed[i].at.x; y += placed[i].at.y }
        val n = placed.size - k
        return 0.10f * max(0f, hypot(p.end.x - x / n, p.end.y - y / n) - 1.6f)
    }

    /** Whether a piece keeps clear of the ones laid lately, with room for the marble on the lower of two. */
    private fun clear(p: Placed): Boolean {
        for (i in max(0, placed.size - 40) until placed.size - 1) {
            val o = placed[i]
            if (hypot(o.at.x - p.at.x, o.at.y - p.at.y) > 3.2f) continue
            for (a in p.rough) for (b in o.rough) {
                if (abs(a.z - b.z) > 0.25f) continue
                val x = a.x - b.x
                val y = a.y - b.y
                if (x * x + y * y < 0.27f * 0.27f) return false
            }
        }
        // Nor may it start back over the piece before the last.
        return true
    }

    /** Rolls the marble over [p] from [from]. Null if it cannot: it stops, falls short, or comes down too hard. */
    private fun roll(p: Placed, index: Int, from: State): Pair<List<Sample>, State>? {
        val out = ArrayList<Sample>()
        var time = from.time
        var v = from.speed
        var y = from.side
        var vy = from.sideSpeed
        var spin = from.spin
        var zone0 = p.zone
        val bowl = FLOOR_BEND - MARBLE
        val edge = GROOVE - MARBLE
        var s = 0f
        for ((n, span) in p.piece.spans.withIndex()) {
            val top = span.p.lastIndex - 1e-3f
            var fly: V? = null          // the marble's velocity while it is in the air
            var pos = V(0f, 0f, 0f)
            if (n > 0) {
                // Across the gap, from the end of the span before.
                val a = p.piece.spans[n - 1]
                pos = a.p.last() + a.u.last() * MARBLE + a.l.last() * y
                var vel = a.t.last() * v
                while ((pos - span.p[0]).dot(span.t[0]) < 0) {
                    vel += V(0f, 0f, -GRAVITY * DT); pos += vel * DT; time += DT
                    if (pos.z < span.p[0].z) return null
                    out.add(Sample(time, p.place(pos), vel.length, p.turn(vel.unit()), p.turn(a.l.last()), spin, index, zone0.toFloat(), true))
                }
                if ((pos - span.p[0]).dot(span.u[0]) < MARBLE - 0.004f) return null
                s = (pos - span.p[0]).dot(span.t[0])
                fly = vel
            }
            while (s < span.length) {
                val x = (s / span.step).coerceIn(0f, top)
                val j = x.toInt()
                val g = x - j
                val t = mix(span.t[j], span.t[j + 1], g)
                val l = mix(span.l[j], span.l[j + 1], g)
                val u = mix(span.u[j], span.u[j + 1], g)
                val ground = mix(span.p[j], span.p[j + 1], g)
                val zone = zone0 + s / span.length * span.zones
                val air = fly
                if (air != null) {
                    var vel = air + V(0f, 0f, -GRAVITY * DT)
                    pos += vel * DT
                    time += DT
                    s += vel.dot(t) * DT
                    // A hop stays between the walls: it knocks against them as a rolling marble does.
                    val across = (pos - ground).dot(l)
                    y = across.coerceIn(-edge, edge)
                    if (across != y) {
                        pos += l * (y - across)
                        val into = vel.dot(l)
                        if (into * across > 0) vel -= l * (1.2f * into)
                    }
                    if ((pos - ground).dot(u) <= MARBLE && vel.dot(u) < 0) {
                        if (-vel.dot(u) > 0.9f) return null
                        v = vel.dot(t)
                        vy = vel.dot(l) * 0.3f
                        fly = null
                    } else {
                        fly = vel
                    }
                    out.add(Sample(time, p.place(pos), vel.length, p.turn(t), p.turn(l), spin, index, zone, true))
                    continue
                }
                val bend = (span.t[j + 1] - span.t[j]) * (1 / span.step)
                val press = GRAVITY * u.z + v * v * bend.dot(u)
                if (press <= 0f) { pos = ground + u * MARBLE + l * y; fly = t * v + l * vy; continue }
                v += DT * 5 / 7 * (-GRAVITY * t.z - ROLL * press)
                if (v < 0.35f) return null
                vy += DT * (5f / 7 * (-GRAVITY * l.z - v * v * bend.dot(l)) - 5f / 7 * press * y / bowl - SWAY * vy)
                y += DT * vy
                if (abs(y) > edge) { y = if (y > 0) edge else -edge; vy *= -0.2f }
                val lift = bowl - sqrt(bowl * bowl - y * y)
                spin = p.turn(u.cross(t)) * (v / MARBLE)
                s += v * DT
                time += DT
                out.add(Sample(time, p.place(ground + u * (MARBLE + lift) + l * y), v, p.turn(t), p.turn(l), spin, index, zone, false))
            }
            if (fly != null) {
                // Off a crest so near the end that it would come down on the next piece: only if it is all but down.
                if (n == p.piece.spans.lastIndex && (pos - span.p.last()).dot(span.u.last()) > MARBLE + 0.003f) return null
                v = fly.dot(span.t.last())
            }
            s -= span.length
            zone0 += span.zones
        }
        return out to State(time, V(0f, 0f, 0f), v, y, vy, spin)
    }

    /** Where the marble is at [time] on its own clock. */
    fun at(time: Double): Sample = synchronized(lock) {
        val n = samples.size
        val start = samples[0].time
        // Samples are DT apart, but for a flight's end or two: step from the guess to the right one.
        var i = ((time - start) / DT).toInt().coerceIn(0, n - 1)
        while (i > 0 && samples[i].time > time) i--
        while (i < n - 1 && samples[i + 1].time <= time) i++
        samples[i]
    }

    /** The marble's clock when the music is at [beat]: it enters each piece on its beat, and runs smoothly between. */
    fun clock(beat: Double): Double {
        var i = placed.size - 1
        while (i > 0 && placed[i].beat > beat) i--
        if (i >= placed.size - 1) return placed.last().enters
        fun rate(k: Int): Double {            // marble time to a beat, at the moment piece k is entered
            val a = placed[max(0, k - 1)]
            val b = placed[min(placed.lastIndex, k + 1)]
            return (b.enters - a.enters) / (b.beat - a.beat)
        }
        val a = placed[i]
        val b = placed[i + 1]
        val w = b.beat - a.beat
        val t = ((beat - a.beat) / w).coerceIn(0.0, 1.0)
        val rise = (b.enters - a.enters)
        val most = 2.6 * rise / w
        val m0 = min(rate(i), most) * w
        val m1 = min(rate(i + 1), most) * w
        val t2 = t * t
        val t3 = t2 * t
        return (2 * t3 - 3 * t2 + 1) * a.enters + (t3 - 2 * t2 + t) * m0 + (-2 * t3 + 3 * t2) * b.enters + (t3 - t2) * m1
    }

    /** Forgets the samples before [time]; nothing looks back that far. */
    fun forget(time: Double) = synchronized(lock) {
        var k = 0
        while (k < samples.size - 1 && samples[k].time < time) k++
        if (k > 2000) samples.subList(0, k).clear()
    }

    companion object {
        const val SLOW = 0.40
        const val DT = 1f / 480
        private const val GRAVITY = 9.81f
        private const val ROLL = 0.065f
        private const val SWAY = 5f
    }
}

/** Something that follows a target without overshooting; [half] is the seconds it takes to close half the way. */
internal class Follow(private val half: Float) {
    var at = 0f
    private var speed = 0f
    private var begun = false

    fun to(target: Float, dt: Float): Float {
        if (!begun) { at = target; begun = true; return at }
        val w = 1.678f / half
        val e = exp(-w * dt)
        val off = at - target
        val k = (speed + w * off) * dt
        at = target + (off + k) * e
        speed = (speed - w * k) * e
        return at
    }
}
