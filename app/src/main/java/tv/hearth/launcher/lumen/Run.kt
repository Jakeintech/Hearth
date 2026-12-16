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

    /** How far along the whole run it begins, in metres, and each of its blocks. */
    var from = 0f
    private val blocks: FloatArray = FloatArray(piece.zones + 1).also { o ->
        var i = piece.funnel?.let { Funnel.RINGS } ?: 0
        var x = 0f
        for ((n, s) in piece.spans.withIndex()) {
            for (z in 0 until s.zones) o[i++] = x + s.borders[z]
            x += s.length
            if (n == 0) for (t in piece.tiles) { o[i++] = x }
        }
        o[piece.zones] = x
    }
    fun along(block: Int) = from + blocks[block.coerceIn(0, piece.zones)]
    val length get() = blocks.last()

    /** The beat the marble enters it on, and when that is on the marble's own clock. */
    var beat = 0.0
    var enters = 0.0

    /** The strikes in it: leaving a ramp, each tile, and coming down again; on the marble's clock and by the beat. */
    var strikes: List<Mark> = emptyList()

    /** The beat each of its blocks is struck on. */
    var on = FloatArray(0)

    /** How the marble was moving as it came to this piece, to go back to should the piece be taken away. */
    internal var before: State? = null
}

/** A moment that falls on a beat: [time] on the marble's clock is [beat] in the music. */
internal class Mark(val beat: Double, val time: Double)

/**
 * Something the song is about to do that the run should do with it, at [beat]. For tiles, [hits] are the beats each is struck on, counted from the first,
 * and [words] what is sung on them, if anything is.
 */
internal class Cue(
    val beat: Double, val kind: Kind, val hits: List<Double> = emptyList(), val words: List<String> = emptyList(),
    /** The note sounding on a beat, where that is known ahead. */
    val note: (Double) -> Int? = { null },
) {
    /**
     * A leap that comes down on the beat; a great fall that begins on it; that fall with a loop after it; or with its end turned up and off into the air, as
     * the letter J; a spiral down; a bowl to circle and drop out of; a weave from side to side; or a row of tiles, the first struck on it, or a long steep stair of
     * them, or of angled blocks that throw it from one side to the other. Pads are plain blocks to land on, one after another; a drop is a long fall on to the
     * first of a few great ones, met on the beat; a valley is as deep as it goes and up again; a sweep one long bend; a glide all but level; a rest nothing but hills.
     */
    enum class Kind { Leap, Dip, Loop, Hook, Spiral, Bowl, Weave, Tiles, Cascade, Zigzag, Pads, Drop, Valley, Sweep, Glide, Rest }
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
 * The marble's clock is not the viewer's. It is shown at [SLOW] of its true speed, for the weight of something large. Its track
 * is cut to that: every crest, landing and strike lies where the marble comes to it on a beat, so that the share hardly has to breathe. Its path and its speed along it are never touched.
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
    class Ask(val energy: Float, val calm: Boolean, val big: Boolean, val period: Float, val cues: List<Cue> = emptyList(), /** The note expected on a beat, if there is a fair guess. */ val note: (Double) -> Int? = { null }, /** How much the song begs to be danced to, 0 to 1. */ val groove: Float = 0.45f, /** 0 or 1: which of every two beats is the strong one. */ val strong: Int = 0,
        /** What its style has the track made of on a beat, how high its hills are against the usual, how many beats go to a block and how thick a block to land on is. */
        val look: (Double) -> Look = { Look.Block }, val hills: Float = 1f, val long: Int = 1, val pads: Float = 0.08f, /** Whether a loop follows the funnel at the start. */ val loops: Boolean = false)

    /** Every moment that has to fall on a beat, in order. */
    private val marks = ArrayList<Mark>()

    private var wasBig = false

    fun lay(ask: Ask) {
        if (placed.isEmpty()) { open(ask); return }
        val from = placed.lastOrNull()
        val at = from?.end ?: V(0f, 0f, 0f)
        val heading = from?.let { it.heading + it.piece.turn } ?: 0f
        val opening = ask.big && !wasBig
        wasBig = ask.big
        // The next thing the song wants, and how many beats there are until its piece has to begin.
        val cue = ask.cues.firstOrNull { begins(it, ask) >= beats }
        val until = cue?.let { (begins(it, ask) - beats).roundToInt() }
        if (cue != null && until == 0 && stage(cue, ask, at, heading)) { opened(opening); return }
        // A loop follows a great fall, while the marble has the speed for it.
        if (looping) { looping = false; if (loop(ask, at, heading)) { opened(opening); return } }
        if (hooking) {
            hooking = false
            val b = beat(ask)
            val piece = Kit.leap(state.speed, runUp(ask) * b, airBeats(ask) * b, b, look(ask))
            if (piece != null && set(piece, listOf(runUp(ask).toDouble(), (runUp(ask) + airBeats(ask)).toDouble()), at, heading, ask)) { opened(opening); return }
        }
        // Hills to the tune, one row after another. The last of them leaves the marble as fast as what comes next wants it.
        val last = if (until == null || until > MOST) 1.75f else when (cue.kind) { Cue.Kind.Dip, Cue.Kind.Loop, Cue.Kind.Hook, Cue.Kind.Bowl, Cue.Kind.Valley -> 1.1f; Cue.Kind.Drop, Cue.Kind.Glide -> 1.35f; Cue.Kind.Leap -> 2.2f; else -> 1.7f }
        if (stuck % 4 != 3 && (until == null || until > 0) && rides(min(MOST, until ?: MOST)).any { ride(ask, at, heading, it, last) }) { opened(opening); return }
        var best: Triple<Placed, Rolled, Int>? = null
        var bestCost = Float.MAX_VALUE
        for ((name, fit) in wishes(ask, opening)) for (mirrored in booleanArrayOf(false, true)) {
            val piece = Kit.piece(name, mirrored, look(ask))
            if (mirrored && !piece.bends) continue
            val here = Placed(piece, at, heading, zones, phrase)
            if (!clear(here)) continue
            val rolled = roll(here, placed.size, state) ?: continue
            val after = rolled.end
            // Into how many beats its time fits, shown near the usual pace, and how far off the pace that is.
            val time = (after.time - state.time) / SLOW / ask.period
            val fits = max(1, time.roundToInt())
            val off = abs(ln((time / fits).toFloat()))
            if (off > (if (stuck < 3) 0.22f else 0.75f)) continue
            // Not past the start of what is coming, and at a speed it can be done from.
            if (until != null && until > 0 && fits > until) continue
            val ready = if (until != null && until in 1..6 && until - fits <= 2) 5f * max(0f, abs(after.speed - 1.65f) - 0.30f) else 0f
            val want = if (ask.calm) 1.2f else if (ask.big) 2.2f else 1.55f
            val pace = after.speed - want
            val cost = fit + ready + 3.2f * off + (if (ask.big) 0.7f else 1.5f) * pace * pace + (if (after.speed > (if (ask.big) 3.2f else 2.6f)) 2.5f else 0f) + (if (after.speed < 0.95f) 2f else 0f) +
                1.3f * recent.count { it == name } + 0.6f * random.nextFloat() + wander(here)
            if (cost < bestCost) { bestCost = cost; best = Triple(here, rolled, fits) }
        }
        if (best == null) {
            // Nothing suits. Where there is track that nobody has seen yet, take some up and go another way; where there is not, a way out has to be found from here.
            if (stuck >= 3 || placed.size <= max(1, keep)) { if (escape(ask, at, heading)) { opened(opening); return } }
            return back()
        }
        val (chosen, rolled, fits) = best
        commit(chosen, rolled, fits, emptyList())
        opened(opening)
    }

    private fun commit(chosen: Placed, rolled: Rolled, fits: Int, strikes: List<Mark>) {
        chosen.beat = beats
        chosen.enters = state.time
        chosen.before = state
        chosen.strikes = strikes
        val known = listOf(Mark(beats, state.time)) + strikes + Mark(beats + fits, rolled.end.time)
        var at = 0
        var i = 0
        chosen.on = FloatArray(chosen.piece.zones) { z ->
            while (i < rolled.samples.lastIndex && rolled.samples[i].zone < chosen.zone + z) i++
            val t = rolled.samples[i].time
            while (at < known.size - 2 && known[at + 1].time <= t + 1e-6) at++
            val (a, b) = known[at] to known[at + 1]
            (a.beat + (b.beat - a.beat) * ((t - a.time) / max(1e-6, b.time - a.time)).coerceIn(0.0, 1.0)).toFloat()
        }
        synchronized(lock) {
            marks.add(Mark(beats, state.time))
            marks.addAll(strikes)
            chosen.from = placed.lastOrNull()?.let { it.from + it.length } ?: 0f
            placed.add(chosen)
            samples.addAll(rolled.samples)
        }
        beats += fits
        state = rolled.end
        zones += chosen.piece.zones
        recent.addLast(chosen.piece.name)
        if (recent.size > 5) recent.removeFirst()
        // Out of a corner only when past the place it got stuck at.
        if (placed.size > furthest) { furthest = placed.size; stuck = 0 }
        if (chosen.piece.custom) chosen.piece.body = Body(chosen.piece)
    }

    private fun opened(opening: Boolean) {
        // A phrase is a few pieces in one family of colours.
        if (++inPhrase >= 4 || opening) { phrase++; inPhrase = 0 }
    }

    private fun look(ask: Ask) = ask.look(beats + 0.5)

    private fun beat(ask: Ask) = (ask.period * SLOW).toFloat()

    /** The beat the piece for [cue] has to begin on: leaps and tiles want a run-up of a beat or so. */
    private fun begins(cue: Cue, ask: Ask) = when (cue.kind) {
        Cue.Kind.Dip, Cue.Kind.Hook, Cue.Kind.Spiral, Cue.Kind.Weave, Cue.Kind.Bowl, Cue.Kind.Valley, Cue.Kind.Sweep, Cue.Kind.Glide, Cue.Kind.Rest -> cue.beat
        // The marble is to be at the top on the beat: the fall comes before, and the way up.
        Cue.Kind.Loop -> cue.beat - max(1, kotlin.math.ceil(0.30f / beat(ask)).toInt()) - max(1, kotlin.math.ceil(0.22f / beat(ask)).toInt())
        Cue.Kind.Leap -> cue.beat - airBeats(ask) - runUp(ask)
        Cue.Kind.Tiles, Cue.Kind.Cascade, Cue.Kind.Zigzag, Cue.Kind.Pads, Cue.Kind.Drop -> Math.floor(cue.beat - first(ask, cue.kind) - 0.75 * runUp(ask))
    }

    /** How long a leap hangs, in whole beats: about a third of a second of the marble's time, which is more than half a second to the eye. */
    private fun airBeats(ask: Ask) = max(1, (0.27f / beat(ask)).roundToInt())

    /** A ramp is at least a sixth of a second long. */
    private fun runUp(ask: Ask) = max(1, kotlin.math.ceil(0.17f / beat(ask)).toInt())

    /** The drop from the ramp to the first tile, in beats. */
    private fun first(ask: Ask, kind: Cue.Kind) =
        if (kind == Cue.Kind.Drop) (Math.rint(0.40 / beat(ask) * 2) / 2).coerceIn(0.5, 3.0) else (0.20f / beat(ask)).toDouble().coerceIn(0.4, 1.5)

    /** How long a row of hills to try for: [most] beats, or where there is no room for that, fewer. */
    private fun rides(most: Int) = if (most > 4) listOf(most, most / 2, 2) else if (most > 2) listOf(most, 2) else listOf(most)

    private var looping = false
    private var hooking = false

    private fun open(ask: Ask) { bowl(ask, V(0f, 0f, 0f), 0f, max(4, (2.3f / beat(ask)).roundToInt()), false); looping = ask.loops }

    /** A funnel to circle for [turns] beats, and the chute under it. */
    private fun bowl(ask: Ask, at: V, heading: Float, turns: Int, entered: Boolean): Boolean {
        // It takes a marble that comes at about the speed that keeps it on the rim.
        if (entered && state.speed !in 0.85f..1.35f) return false
        val b = beat(ask)
        val piece = Kit.opening(b, turns, entered)
        val f = piece.funnel!!
        val here = Placed(piece, at, heading, zones, phrase)
        if (entered && !clear(here)) return false
        val out = ArrayList<Sample>()
        val all = f.time + f.fall
        val n = (all / DT).toInt()
        val turn = V(0f, 0f, 1f)
        for (i in 0 until n) {
            val t = all * i / n
            val p = f.at(t)
            val d = f.at(min(all, t + all / n)) - p
            val fast = d.length * n / all
            val flat = V(d.x, d.y, 0f).unit()
            out.add(Sample(state.time + t + if (entered) DT.toDouble() else 0.0, here.place(p), fast, here.turn(d.unit()), here.turn(turn.cross(flat).unit()), here.turn(turn.cross(flat)) * (fast / MARBLE), placed.size, here.zone + f.ring(t), true))
        }
        // Into the chute, and on from there as on any other track.
        val rolled = roll(here, placed.size, State(state.time + all + DT, V(0f, 0f, 0f), f.drop, 0f, 0f, V(0f, 0f, 0f)), Funnel.RINGS) ?: return false
        if (!entered) state = State(0.0, V(0f, 0f, 0f), 0f, 0f, 0f, V(0f, 0f, 0f))
        val fits = turns + max(1, ((rolled.end.time - state.time - f.time) / b).roundToInt())
        commit(here, Rolled(out + rolled.samples, rolled.end, emptyList()), fits, listOf(Mark(beats + turns, state.time + f.time)))
        return true
    }

    private fun loop(ask: Ask, at: V, heading: Float): Boolean {
        for (v in floatArrayOf(1f, 0.97f)) {
            val piece = Kit.loop(state.speed * v, beat(ask), 1f, if (look(ask) == Look.Rails) Look.Rails else Look.Ribbon) ?: return false
            for (turned in booleanArrayOf(false)) {
                val here = Placed(piece, at, heading, zones, phrase)
                if (turned || !clear(here)) continue
                val rolled = roll(here, placed.size, state) ?: continue
                if (rolled.strikes.size != 1) continue
                val fits = max(2, ((rolled.end.time - state.time) / beat(ask)).roundToInt())
                commit(here, rolled, fits, listOf(Mark(beats + ((rolled.strikes[0] - state.time) / beat(ask)).roundToInt().coerceIn(1, fits - 1), rolled.strikes[0])))
                return true
            }
        }
        return false
    }

    /** Round and down, a turn and more, with nothing but the way down under it. */
    private fun spiral(ask: Ask, at: V, heading: Float): Boolean {
        val b = beat(ask)
        val each = max(1, (0.45f / b).roundToInt())
        for (n in intArrayOf(4, 3)) for (turn in if (random.nextBoolean()) floatArrayOf(400f, -400f, 330f, -330f, 270f, -270f) else floatArrayOf(-400f, 400f, -330f, 330f, -270f, 270f)) {
            val piece = Kit.ride(state.speed, b, List(n) { Kit.Wave(each, false, 0.20f) }, turn, 2.4f, cut(b, ask), look = look(ask)) ?: continue
            if (!clearOfItself(piece)) continue
            if (put(piece, each * n, at, heading, List(n - 1) { (it + 1.0) * each })) return true
        }
        return false
    }

    /** From side to side, a swing to a beat or two, up the walls of the bends. */
    private fun weave(ask: Ask, at: V, heading: Float): Boolean {
        val b = beat(ask)
        val each = max(1, (0.30f / b).roundToInt())
        for (swings in intArrayOf(6, 4)) for (swing in floatArrayOf(0.62f, -0.62f, 0.45f, -0.45f)) {
            val long = each * swings
            val piece = Kit.ride(state.speed, b, listOf(Kit.Wave(long / 2, false, 0.16f), Kit.Wave(long - long / 2, false, 0f)), 0f, 1.9f, cut(b), swing = swing, swings = swings, look = look(ask)) ?: continue
            if (put(piece, long, at, heading, listOf((long / 2).toDouble()))) return true
        }
        return false
    }

    private fun clearOfItself(p: Piece): Boolean {
        val q = p.spans[0].p
        val near = (0.9f / p.spans[0].step).toInt()
        for (i in q.indices step 6) for (j in i + near until q.size step 6) if (abs(q[i].z - q[j].z) < 0.30f && hypot(q[i].x - q[j].x, q[i].y - q[j].y) < 0.34f) return false
        return true
    }

    private fun put(piece: Piece, long: Int, at: V, heading: Float, stops: List<Double>, near: Int = NEAR): Boolean {
        val here = Placed(piece, at, heading, zones, phrase)
        if (!clear(here, near)) return false
        val rolled = roll(here, placed.size, state) ?: return false
        if (rolled.strikes.size != stops.size) return false
        commit(here, rolled, long, rolled.strikes.mapIndexed { i, t -> Mark(beats + stops[i], t) })
        return true
    }

    /** How long a block is, in beats: one, or two where beats come quickly. */
    private fun cut(beat: Float, ask: Ask? = null) = (if (beat >= 0.19f) 1f else 2f) * (ask?.long ?: 1)

    /** Down as deep as it goes and up the other side, for the bass; twice if there is room. */
    private fun valley(ask: Ask, at: V, heading: Float): Boolean {
        val b = beat(ask)
        val half = max(1, (0.56f / b).roundToInt())
        for (times in intArrayOf(2, 1)) for (deep in floatArrayOf(0.62f, 0.48f, 0.34f)) for (degrees in if (random.nextBoolean()) floatArrayOf(0f, 50f, -50f) else floatArrayOf(0f, -50f, 50f)) {
            val waves = List(times * 2) { Kit.Wave(half, it % 2 == 1, if (it % 2 == 0) deep else deep * 0.72f) }
            val piece = Kit.ride(state.speed, b, waves, degrees, 1.5f, cut(b, ask), look = look(ask)) ?: continue
            if (put(piece, half * 2 * times, at, heading, List(times * 2 - 1) { (it + 1.0) * half })) return true
        }
        return false
    }

    /** One long bend, a little down all the way, leaning into it. */
    private fun sweep(ask: Ask, at: V, heading: Float, glide: Boolean): Boolean {
        val b = beat(ask)
        val bend = if (glide) floatArrayOf(55f, 30f, 80f, 0f) else floatArrayOf(170f, 130f, 95f)
        val first = if (random.nextBoolean()) 1 else -1
        for (n in intArrayOf(8, 6, 4)) for (d in bend) for (side in intArrayOf(first, -first)) {
            if (d > 110f * n * b / 0.5f) continue
            val piece = Kit.ride(state.speed, b, listOf(Kit.Wave(n / 2, false, if (glide) 0.07f else 0.16f), Kit.Wave(n - n / 2, false, 0f)), d * side, if (glide) 1.45f else 1.9f, cut(b) * 2, look = look(ask)) ?: continue
            if (put(piece, n, at, heading, listOf((n / 2).toDouble()))) return true
        }
        return false
    }

    /** A great fall, as deep as it goes in a beat or two, that leaves the marble fast enough for a loop. */
    private fun plunge(ask: Ask, at: V, heading: Float): Boolean {
        val b = beat(ask)
        val least = max(1, kotlin.math.ceil(0.30f / b).toInt())
        for (fast in floatArrayOf(3.3f, 3.0f, 2.7f, 2.4f)) for (n in least..least + 2) for (degrees in floatArrayOf(0f, 40f, -40f)) {
            val piece = Kit.ride(state.speed, b, listOf(Kit.Wave(n, false, 0f)), degrees, fast, cut(b), look = look(ask)) ?: continue
            if (-piece.end.z < 0.22f) continue
            val here = Placed(piece, at, heading, zones, phrase)
            if (!clear(here)) continue
            val rolled = roll(here, placed.size, state) ?: continue
            commit(here, rolled, n, emptyList())
            looping = fast > 2.5f
            return true
        }
        return false
    }

    /**
     * Lays hills for the next [room] beats: crests as high as the notes on them, hollows as deep, and leaves the marble at [last]. False if none would go here.
     */
    private fun ride(ask: Ask, at: V, heading: Float, room: Int, last: Float): Boolean {
        val beat = beat(ask)
        // Half a hill takes two beats, so that hollows and crests fall on the strong ones; one or four where the beat is very slow or quick. Where the music
        // is big some are twice as long.
        val unit = if (beat >= 0.36f) 1 else if (beat >= 0.13f) 2 else 4
        val cut = cut(beat, ask)
        val longs = ArrayList<Int>()
        var rest = room
        if (unit > 1 && (beats.toLong() + ask.strong).mod(2L) == 1L && rest > unit) { longs.add(1); rest-- }
        while (rest >= unit) { longs.add(unit); rest -= unit }
        if (longs.isEmpty()) return false
        // An odd beat left over goes to the last, and one at the start is joined to the wave after it.
        longs[longs.lastIndex] += rest
        if (longs.size > 1 && longs[0] == 1 && unit > 1) { longs.removeAt(0); longs[0]++ }
        val n = longs.size
        val expect = (0..(room / cut).toInt()).map { ask.note(beats + it * cut) }
        val heard = expect.filterNotNull()
        val low = (heard.minOrNull() ?: 0)
        val span = max(6, (heard.maxOrNull() ?: 0) - low)
        fun pitch(b: Int) = expect.getOrNull((b / cut).toInt())?.let { (it - low).toFloat() / span } ?: (0.35f + 0.65f * random.nextFloat())
        val least = if (ask.calm) 0.04f else if (ask.big) 0.20f else 0.12f
        val most = if (ask.calm) 0.13f else (if (ask.big) 0.75f else 0.38f + 0.26f * ask.energy) * (0.75f + 0.6f * ask.groove) * ask.hills
        val waves = ArrayList<Kit.Wave>()
        var up = state.speed > 1.7f
        var b = 0
        for (i in 0 until n) {
            val long = longs[i]
            b += long
            val k = if (up) pitch(b) else 1 - pitch(b)
            waves.add(Kit.Wave(long, up, if (up) least + (most - least) * k else max(least + (most - least) * k, if (ask.calm) 0.05f else 0.20f)))
            up = !up
        }
        val tunnel = random.nextFloat() < 0.02f
        var best: Pair<Placed, Rolled>? = null
        var bestCost = Float.MAX_VALUE
        val turns = listOf(0f, 60f, -60f, 100f, -100f, 150f, -150f).shuffled(random)
        for (degrees in turns) {
            if (abs(degrees) > 80f * room * beat) continue
            val piece = Kit.ride(state.speed, beat, waves, degrees, last, cut, expect, tunnel, look = look(ask)) ?: continue
            val here = Placed(piece, at, heading, zones, phrase)
            if (!clear(here)) continue
            val rolled = roll(here, placed.size, state) ?: continue
            val off = abs(ln(((rolled.end.time - state.time) / (room * beat)).toFloat()))
            if (rolled.strikes.size != waves.size - 1 || off > 0.16f) continue
            val cost = 2f * wander(here) + 2f * off + 0.15f * random.nextFloat() + if (degrees == 0f) 0.12f else 0f
            if (cost < bestCost) { bestCost = cost; best = here to rolled }
            if (best != null && bestCost < 0.2f) break
        }
        val (here, rolled) = best ?: return false
        var on = beats
        commit(here, rolled, room, rolled.strikes.mapIndexed { i, t -> on += waves[i].beats; Mark(on, t) })
        return true
    }

    /** Builds the piece for a cue from the speed the marble has. False if there is no room for it, or it would not work. */
    private fun stage(cue: Cue, ask: Ask, at: V, heading: Float): Boolean {
        val b = beat(ask)
        when (cue.kind) {
            Cue.Kind.Dip, Cue.Kind.Loop, Cue.Kind.Hook -> {
                if (!plunge(ask, at, heading)) return false
                looping = looping && cue.kind == Cue.Kind.Loop
                hooking = cue.kind == Cue.Kind.Hook
                return true
            }
            Cue.Kind.Spiral -> return spiral(ask, at, heading)
            Cue.Kind.Weave -> return weave(ask, at, heading)
            Cue.Kind.Valley -> return valley(ask, at, heading)
            Cue.Kind.Sweep, Cue.Kind.Glide -> return sweep(ask, at, heading, cue.kind == Cue.Kind.Glide)
            Cue.Kind.Rest -> return false
            Cue.Kind.Bowl -> return bowl(ask, at, heading, max(2, (1.25f / b).roundToInt()), true)
            else -> {}
        }
        if (cue.kind == Cue.Kind.Leap) {
            val up = runUp(ask)
            val air = airBeats(ask)
            // And often straight off into another.
            hooking = random.nextFloat() < 0.35f + 0.5f * ask.groove
            return set(Kit.leap(state.speed, up * b, air * b, b, look(ask)) ?: return false, listOf(up.toDouble(), (up + air).toDouble()), at, heading, ask)
        }
        // The tiles that can be struck one after another: none sooner than the marble can come down again, none so late that it falls too far.
        val drop = first(ask, cue.kind)
        val off = cue.beat - drop - beats
        val hits = arrayListOf(0.0)
        val words = ArrayList<String?>().apply { add(cue.words.getOrNull(0)) }
        for (i in 1 until cue.hits.size) {
            while ((cue.hits[i] - hits.last()) * b > 0.50f && hits.size < MANY) { hits.add(hits.last() + if (cue.hits[i] - hits.last() > 1.5) 1.0 else (cue.hits[i] - hits.last()) / 2); words.add(null) }
            if ((cue.hits[i] - hits.last()) * b < 0.115f || hits.size >= MANY) continue
            hits.add(cue.hits[i]); words.add(cue.words.getOrNull(i))
        }
        while (hits.size >= 2) {
            val over = max(1.0, Math.rint(0.24 / b))
            val hops = ArrayList<Float>().apply { add((drop * b).toFloat()); hits.zipWithNext { p, q -> add(((q - p) * b).toFloat()) }; add((over * b).toFloat()) }
            val down = cue.beat + hits.last() + over
            val left = (kotlin.math.ceil(down - 1e-6) - down).let { if (it < 1e-6) 1.0 else it }
            val piece = Kit.tiles(state.speed, (off * b).toFloat(), hops, (left * b).toFloat(), b, hits.map { cue.note(cue.beat + it) }, words, if (cue.kind == Cue.Kind.Zigzag) 0.80f else 0f, cue.kind == Cue.Kind.Cascade, if (cue.kind == Cue.Kind.Pads || cue.kind == Cue.Kind.Drop) ask.pads else if (cue.words.isNotEmpty()) 0.05f else 0f, look(ask))
            val marks = listOf(off) + hits.map { cue.beat + it - beats } + (down - beats)
            if (piece != null && set(piece, marks, at, heading, ask)) return true
            // No room for so long a row: a shorter one.
            repeat(2) { hits.removeAt(hits.lastIndex); words.removeAt(words.lastIndex); if (hits.size < 2) return false }
        }
        return false
    }

    /** Puts down a piece whose strikes are to fall on the beats [marks], counted from now. */
    private fun set(piece: Piece, marks: List<Double>, at: V, heading: Float, ask: Ask): Boolean {
        val here = Placed(piece, at, heading, zones, phrase)
        if (!clear(here)) return false
        val rolled = roll(here, placed.size, state) ?: return false
        if (rolled.strikes.size != marks.size) return false
        val rest = (rolled.end.time - rolled.strikes.last()) / beat(ask)
        commit(here, rolled, kotlin.math.ceil(marks.last() + max(0.25, rest - 0.30)).toInt(), rolled.strikes.mapIndexed { i, t -> Mark(beats + marks[i], t) })
        return true
    }

    /** How often the run has had to pass close by, or through, track of its own to get out of a corner. */
    internal var squeezed = 0
        private set

    /**
     * A way on from where nothing else goes: down and under, or round, whatever is in the way. If even that is closed it goes on as if the older track were not there,
     * which is out of sight by the time the marble comes to it more often than not. The marble must never be left without track.
     */
    private fun escape(ask: Ask, at: V, heading: Float): Boolean {
        val b = beat(ask)
        val v = state.speed
        for (near in intArrayOf(NEAR, 5, 0)) {
            for (n in intArrayOf(max(1, (0.40f / b).roundToInt()), max(2, (0.75f / b).roundToInt()))) for (fast in floatArrayOf(2.6f, 2.1f, 3.1f)) for (degrees in floatArrayOf(0f, 70f, -70f, 130f, -130f, 35f, -35f)) {
                if (abs(degrees) > 110f * n * b / 0.5f) continue
                if (put(Kit.ride(v, b, listOf(Kit.Wave(n, false, 0f)), degrees, fast, cut(b), look = look(ask)) ?: continue, n, at, heading, emptyList(), near)) { if (near < NEAR) squeezed++; return true }
            }
            // Level, or as good as: the marble can always roll on.
            for (n in intArrayOf(2, 3, 1, 4)) for (degrees in floatArrayOf(0f, 45f, -45f)) {
                val time = n * b
                val same = sqrt(max(0.8f, v * v + Kit.FALL * (0.012f - 0.065f * v * time)))
                if (put(Kit.ride(v, b, listOf(Kit.Wave(n, false, 0f)), degrees, same, cut(b), look = look(ask)) ?: continue, n, at, heading, emptyList(), near)) { if (near < NEAR) squeezed++; return true }
            }
        }
        return false
    }

    private var stuck = 0
    private var furthest = 0

    /** Nothing fits here: take the last pieces away again and go another way. Never one that can already be seen. */
    private fun back() = synchronized(lock) {
        stuck++
        val take = min(min(stuck, 6), max(0, placed.size - max(1, keep)))
        repeat(take) {
            val gone = placed.removeAt(placed.lastIndex)
            while (samples.isNotEmpty() && samples.last().time > gone.enters + 1e-9) samples.removeAt(samples.lastIndex)
            while (marks.isNotEmpty() && marks.last().beat >= gone.beat - 1e-9) marks.removeAt(marks.lastIndex)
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
    private fun clear(p: Placed, near: Int = NEAR): Boolean {
        // Only what can be in view together with it.
        for (i in max(0, placed.size - near) until placed.size - 1) {
            val o = placed[i]
            if (hypot(o.at.x - p.at.x, o.at.y - p.at.y) > 9f) continue
            for (a in p.rough) for (b in o.rough) {
                if (abs(a.z - b.z) > (if (p.piece.tall || o.piece.tall) 0.42f else 0.30f)) continue
                val x = a.x - b.x
                val y = a.y - b.y
                if (x * x + y * y < 0.34f * 0.34f) return false
            }
        }
        // Nor may it start back over the piece before the last.
        return true
    }

    private class Rolled(val samples: List<Sample>, val end: State, val strikes: List<Double>)

    /** Rolls the marble over [p] from [from]. Null if it cannot: it stops, falls short, or comes down too hard. */
    private fun roll(p: Placed, index: Int, from: State, zones: Int = 0): Rolled? {
        val out = ArrayList<Sample>()
        val strikes = ArrayList<Double>()
        var time = from.time
        var v = from.speed
        var y = from.side
        var vy = from.sideSpeed
        var spin = from.spin
        var zone0 = p.zone + zones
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
                strikes.add(time)
                var tile = 0
                while ((pos - span.p[0]).dot(span.t[0]) < 0) {
                    val to = p.piece.tiles.getOrNull(tile)
                    val fall = vel + V(0f, 0f, -GRAVITY * DT)
                    val next = pos + (vel + fall) * (DT / 2)
                    if (to != null && fall.z < 0 && next.z - MARBLE <= to.at.z && hypot(next.x - to.at.x, next.y - to.at.y) < 0.05f) {
                        // Struck: the bar gives back part of the fall, and the marble goes on along its way.
                        val flat = hypot(fall.x, fall.y)
                        vel = if (to.face == null) V(fall.x, fall.y, to.up) else V(to.on.x * flat, to.on.y * flat, to.up)
                        pos = V(next.x, next.y, to.at.z + MARBLE)
                        tile++
                        zone0++
                        time += DT
                        strikes.add(time)
                        out.add(Sample(time, p.place(pos), vel.length, p.turn(a.t.last()), p.turn(a.l.last()), spin, index, zone0 - 0.5f, true))
                        continue
                    }
                    vel = fall
                    pos = next
                    time += DT
                    if (pos.z < span.p[0].z - 0.5f * MARBLE || time - strikes.last() > 1.5) return null
                    out.add(Sample(time, p.place(pos), vel.length, p.turn(a.t.last()), p.turn(a.l.last()), spin, index, if (tile == 0) zone0.toFloat() - 0.01f else zone0 - 0.5f, true))
                }
                if (tile < p.piece.tiles.size) return null
                if ((pos - span.p[0]).dot(span.u[0]) < MARBLE - 0.012f) return null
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
                val zone = zone0 + span.zone(s)
                if (n == 0 && strikes.size < p.piece.stops.size && s >= p.piece.stops[strikes.size]) strikes.add(time)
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
                        if (n > 0 && strikes.size == p.piece.tiles.size + 1) strikes.add(time)
                        val hard = -vel.dot(u)
                        if (hard > 0.9f) return null
                        // Glass on acrylic: what is left of a hard landing sends it up again a little.
                        if (hard > 0.22f) { fly = vel + u * (1.25f * hard); out.add(Sample(time, p.place(pos), vel.length, p.turn(t), p.turn(l), spin, index, zone, true)); continue }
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
                if (press <= 0f && p.piece.name == "loop") return null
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
        return Rolled(out, State(time, V(0f, 0f, 0f), v, y, vy, spin), strikes)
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

    /** The marble's clock when the music is at [beat]: every mark falls on its beat, and it runs smoothly between. */
    fun clock(beat: Double): Double = synchronized(lock) {
        var low = 0
        var high = marks.size - 1
        while (low < high) { val m = (low + high + 1) / 2; if (marks[m].beat <= beat) low = m else high = m - 1 }
        val i = low
        if (i >= marks.size - 1) return marks.last().time
        fun rate(k: Int): Double {            // marble time to a beat, at mark k
            val a = marks[max(0, k - 1)]
            val b = marks[min(marks.lastIndex, k + 1)]
            return (b.time - a.time) / (b.beat - a.beat)
        }
        val a = marks[i]
        val b = marks[i + 1]
        val w = b.beat - a.beat
        val t = ((beat - a.beat) / w).coerceIn(0.0, 1.0)
        val rise = (b.time - a.time)
        val most = 2.6 * rise / w
        val m0 = min(rate(i), most) * w
        val m1 = min(rate(i + 1), most) * w
        val t2 = t * t
        val t3 = t2 * t
        (2 * t3 - 3 * t2 + 1) * a.time + (t3 - 2 * t2 + t) * m0 + (-2 * t3 + 3 * t2) * b.time + (t3 - t2) * m1
    }

    /** How far along the run the marble is on [beat], in metres, with the number of the piece it is on. Null if no track is laid that far. */
    fun along(beat: Double): Pair<Float, Int>? = synchronized(lock) {
        if (marks.isEmpty() || beat >= marks.last().beat || samples.isEmpty()) return null
        val s = at(clock(beat))
        val p = placed.getOrNull(s.piece) ?: return null
        val z = s.zone.toInt() - p.zone
        val a = p.along(z)
        a + (p.along(z + 1) - a) * (s.zone - s.zone.toInt()) to s.piece
    }

    /** Forgets the samples before [time]; nothing looks back that far. */
    fun forget(time: Double) = synchronized(lock) {
        var k = 0
        while (k < samples.size - 1 && samples[k].time < time) k++
        if (k > 2000) samples.subList(0, k).clear()
    }

    companion object {
        /** How many of the last pieces a new one has to keep clear of: those that can be in view with it. */
        private const val NEAR = 16

        /** The most that is struck in one row. */
        private const val MANY = 18

        /** The most beats a row of hills goes on for. */
        private const val MOST = 8

        const val SLOW = 0.52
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
