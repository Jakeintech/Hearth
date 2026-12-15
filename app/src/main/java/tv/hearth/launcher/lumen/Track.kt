package tv.hearth.launcher.lumen

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The track kit: the same pieces, paths and cross-section as `tools/lumen/track.py`, which checks them. Metres, +X forward,
 * +Y left, +Z up. A piece starts at the origin heading +X and begins and ends level, so any end fits any start.
 */

internal const val MARBLE = 0.06f
internal const val GROOVE = 0.085f
internal const val WALL = 0.112f
internal const val UNDERSIDE = -0.028f
internal const val RIM = 0.085f
internal const val FLOOR_BEND = 0.16f
private const val CORNER = 0.030f
private const val ZONE_LENGTH = 0.18f

internal class V(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V) = V(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V) = V(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V(x * k, y * k, z * k)
    fun dot(o: V) = x * o.x + y * o.y + z * o.z
    fun cross(o: V) = V(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length get() = sqrt(dot(this))
    fun unit(): V { val l = length; return if (l < 1e-9f) this else this * (1 / l) }
    /** Turned about the upright by the angle whose cosine and sine these are. */
    fun turned(c: Float, s: Float) = V(c * x - s * y, s * x + c * y, z)
}

internal fun mix(a: V, b: V, f: Float) = a + (b - a) * f

/** A path: at 0 to 1 along it, x, y, z and the bank. */
private typealias Way = (Float, FloatArray) -> Unit

private fun ease(t: Float) = t * t * (3 - 2 * t)

private fun straight(length: Float, drop: Float, shape: (Float) -> Float = ::ease): Way = { t, o -> o[0] = length * t; o[1] = 0f; o[2] = -drop * shape(t); o[3] = 0f }

private fun dive(t: Float) = t * t * t * (10 + t * (-15 + 6 * t))

private fun steps(t: Float): Float { val k = min(floor(t * 3), 2f); return (k + ease(t * 3 - k)) / 3 }

private fun turn(radius: Float, degrees: Float, drop: Float, bank: Float): Way = { t, o ->
    val a = Math.toRadians(degrees.toDouble()).toFloat() * t
    o[0] = radius * sin(a); o[1] = radius * (1 - cos(a)); o[2] = -drop * ease(t)
    val w = sin(PI.toFloat() * t)
    o[3] = -Math.toRadians(bank.toDouble()).toFloat() * w * w
}

private fun aside(length: Float, off: Float, drop: Float): Way = { t, o ->
    o[0] = length * t; o[1] = off * ease(t); o[2] = -drop * ease(t)
    o[3] = -Math.toRadians(12.0).toFloat() * sin(2 * PI.toFloat() * t) * sin(PI.toFloat() * t)
}

private const val GRAVITY = 9.81f

/** The far side of the jump: it starts along the marble's fall, at 1.8 m/s over a gap of 0.30 m, and levels out. */
private val receiver: Way = { t, o ->
    val air = 0.30f / 1.8f
    val length = 0.40f
    val m0 = -(GRAVITY * air / 1.8f) * length
    val z0 = -0.12f - 0.5f * GRAVITY * air * air
    o[0] = 0.80f + length * t; o[1] = 0f; o[3] = 0f
    o[2] = (2 * t * t * t - 3 * t * t + 1) * z0 + (t * t * t - 2 * t * t + t) * m0 + (-2 * t * t * t + 3 * t * t) * (z0 - 0.18f)
}

/** One solid piece of track: the middle of its groove every few centimetres, and the frame that stands on it. */
internal class Span(way: Way, mirror: Boolean, borders: List<Float>? = null) {
    val step: Float
    val length: Float
    val p: Array<V>
    val t: Array<V>
    val l: Array<V>
    val u: Array<V>
    val zones: Int

    /** Where each block of it begins and ends, for a piece that is made of one block to a note; otherwise it is all one block. */
    val borders: FloatArray?

    /** The light zone, counted in fractions from the start of the span, at [s] along it. */
    fun zone(s: Float): Float {
        val b = borders ?: return s / length * zones
        var i = 0
        while (i < zones - 1 && b[i + 1] <= s) i++
        return i + ((s - b[i]) / (b[i + 1] - b[i])).coerceIn(0f, 1f)
    }

    init {
        val o = FloatArray(4)
        val n = 600
        val arc = FloatArray(n + 1)
        val side = if (mirror) -1f else 1f
        fun at(x: Float): V { way(x, o); return V(o[0], o[1] * side, o[2]) }
        var last = at(0f)
        for (i in 1..n) { val q = at(i.toFloat() / n); arc[i] = arc[i - 1] + (q - last).length; last = q }
        length = arc[n]
        zones = borders?.let { it.size - 1 } ?: max(1, Math.round(length / ZONE_LENGTH))
        this.borders = borders?.let { b -> FloatArray(b.size) { length * b[it] / b.last() } }
        val count = max(12, (length / 0.012f).toInt())
        step = length / count
        val where = FloatArray(count + 1)
        var j = 0
        for (i in 0..count) {
            val s = i * step
            while (j < n - 1 && arc[j + 1] < s) j++
            where[i] = ((j + ((s - arc[j]) / (arc[j + 1] - arc[j])).coerceIn(0f, 1f)) / n)
        }
        p = Array(count + 1) { at(where[it]) }
        t = Array(count + 1) { (at(min(where[it] + 2e-3f, 1f)) - at(max(where[it] - 2e-3f, 0f))).unit() }
        l = Array(count + 1) { i ->
            val left = V(0f, 0f, 1f).cross(t[i]).unit()
            val up = t[i].cross(left)
            way(where[i], o)
            left * cos(o[3] * side) + up * sin(o[3] * side)
        }
        u = Array(count + 1) { t[it].cross(l[it]) }
    }
}

/**
 * A bar the marble strikes in passing, like one of a marimba: the middle of its top, and how fast it sends the marble up again. [low] is
 * how deep its note is, 0 (high) to 1: as on the instrument, the deeper the note the longer and broader the bar, and the deep ones lie to the left.
 */
internal class Tile(val at: V, val up: Float, val low: Float)

/**
 * A kind of piece. Mirrored pieces turn the other way. Between two spans there may be [tiles]; [air] is the line the marble
 * takes through a gap, for pieces made to measure, so that nothing is built across it.
 */
internal class Piece(
    val name: String, val mirrored: Boolean, ways: List<Way>, degrees: Float, val tiles: List<Tile> = emptyList(), air: List<V> = emptyList(),
    borders: List<Float>? = null, stops: List<Float> = emptyList(),
    /** The note each block was made for, where that was known. */
    val notes: List<Int?> = emptyList(),
) {
    val spans = ways.map { Span(it, mirrored, borders) }

    /** Places along it, crests and hollows, that the marble is to come to on a beat. */
    val stops = stops.map { it * spans[0].length / (borders?.last() ?: 1f) }

    /** Made to measure for one moment of one song, rather than out of the kit. */
    val custom get() = name == "leap" || name == "tiles" || name == "ride"

    /** Its triangles, worked out ahead by whoever lays the track, and let go once they are on the graphics chip. */
    @Volatile var body: Body? = null
    val turn = Math.toRadians((if (mirrored) -degrees else degrees).toDouble()).toFloat()
    val end: V = spans.last().p.last()
    val zones = spans.sumOf { it.zones } + tiles.size
    val length = spans.sumOf { it.length.toDouble() }.toFloat()

    /** Points along it about 8 cm apart, to see what it would run into. */
    val rough: List<V> = spans.flatMap { s -> val k = max(1, (0.08f / s.step).toInt()); s.p.indices.filter { it % k == 0 || it == s.p.lastIndex }.map { s.p[it] } } + air
    val bends get() = turn != 0f || name.startsWith("slalom") || name.startsWith("lane") || name.startsWith("down_slalom")
}

internal object Kit {
    private val ways: Map<String, Pair<List<Way>, Float>> = mapOf(
        "straight_short" to (listOf(straight(.36f, .035f)) to 0f),
        "straight_long" to (listOf(straight(.86f, .06f)) to 0f),
        "note_single" to (listOf(straight(.28f, .018f)) to 0f),
        "note_triplet" to (listOf(straight(.66f, .09f)) to 0f),
        "bass_resonator" to (listOf(straight(.48f, .045f)) to 0f),
        "sustain_bridge" to (listOf(straight(1.05f, .045f)) to 0f),
        "steep_descent" to (listOf(straight(.52f, .32f, ::dive)) to 0f),
        "rhythm_stair" to (listOf(straight(.92f, .27f, ::steps)) to 0f),
        "rest_coast" to (listOf(straight(.72f, .015f)) to 0f),
        "turn45" to (listOf(turn(.43f, 45f, .05f, 8f)) to 45f),
        "turn90" to (listOf(turn(.43f, 90f, .07f, 10f)) to 90f),
        "hairpin180" to (listOf(turn(.46f, 180f, .13f, 16f)) to 180f),
        "downturn90" to (listOf(turn(.46f, 90f, .25f, 17f)) to 90f),
        "downturn180" to (listOf(turn(.51f, 180f, .35f, 18f)) to 180f),
        "spiral270" to (listOf(turn(.48f, 270f, .56f, 12f)) to 270f),
        "wide_banked90" to (listOf(turn(.70f, 90f, .16f, 18f)) to 90f),
        "slalom" to (listOf(aside(.85f, .29f, .13f)) to 0f),
        "lane_change" to (listOf(aside(.70f, .19f, .07f)) to 0f),
        "down_slalom" to (listOf(aside(.80f, .31f, .29f)) to 0f),
        "jump_transfer" to (listOf(straight(.50f, .12f), receiver) to 0f),
        // Not one of the kit's: a rise the marble climbs on the speed it has, which is how a long run keeps from racing away.
        "swell" to (listOf(straight(.90f, -.15f)) to 0f),
        "swell_low" to (listOf(straight(.70f, -.07f)) to 0f),
    )
    private val made = HashMap<String, Piece>()

    fun piece(name: String, mirrored: Boolean = false): Piece = synchronized(made) {
        made.getOrPut(if (mirrored) "$name/" else name) { val (w, d) = ways.getValue(name); Piece(name, mirrored, w, d) }
    }

    val names get() = ways.keys

    /** The far side for a marble whose middle comes down at slope [m] through ([midX], [midZ]): along its fall at first, then out level. */
    private fun catch(midX: Float, midZ: Float, m: Float): Way {
        // The marble's middle comes to (midX, midZ); it touches the slope square to it, a little behind and under that.
        val c = 1 / sqrt(1 + m * m)
        val x = midX - MARBLE * m * c
        val z = midZ - MARBLE * c
        val length = max(0.42f, 0.34f * m + 0.10f)
        // The bend comes on gently at the start and goes off gently at the end.
        return { t, o ->
            o[0] = x + length * t; o[1] = 0f; o[3] = 0f
            val k = 1 - t
            o[2] = z - m * length * (0.5f - (k * k * k - 0.5f * k * k * k * k))
        }
    }

    /**
     * A leap made for a marble that leaves the ramp at [speed] and is to be in the air for [seconds]: the gap is as wide and the far
     * side as low as that takes. [ramp] is the length of the run-up.
     */
    fun leap(speed: Float, seconds: Float, ramp: Float): Piece {
        val fall = 0.5f * GRAVITY * seconds * seconds
        val gap = speed * seconds
        val m = GRAVITY * seconds / speed
        val air = (1..6).map { val t = seconds * it / 7; V(ramp + speed * t, 0f, -RAMP_DROP + MARBLE - 0.5f * GRAVITY * t * t) }
        return Piece("leap", false, listOf(straight(ramp, RAMP_DROP), catch(ramp + gap, -RAMP_DROP + MARBLE - fall - 0.002f, m)), 0f, emptyList(), air)
    }

    /**
     * A row of tiles for a marble that leaves the ramp at [speed]: it comes down on the first after hops[0] seconds, on the next after
     * hops[1], and so on, and after the last hop on the far side. Each tile lies a little lower than the one before and gives back
     * only part of the marble's fall, as a sprung bar does, so nothing but gravity is needed. Null if a hop would take more.
     */
    fun tiles(speed: Float, hops: List<Float>, ramp: Float, notes: List<Int?> = emptyList()): Piece? {
        var x = ramp
        var z = -RAMP_DROP
        var up = 0f
        val tiles = ArrayList<Tile>()
        val air = ArrayList<V>()
        for (i in hops.indices) {
            val t = hops[i]
            for (k in 1..3) { val s = t * k / 4; air.add(V(x + speed * s, 0f, z + MARBLE + up * s - 0.5f * GRAVITY * s * s)) }
            x += speed * t
            z += up * t - 0.5f * GRAVITY * t * t
            val down = GRAVITY * t - up
            if (i == hops.lastIndex) return Piece("tiles", false, listOf(straight(ramp, RAMP_DROP), catch(x, z + MARBLE - 0.002f, down / speed)), 0f, tiles, air)
            val next = hops[i + 1]
            val lower = 0.022f + 0.16f * next
            up = 0.5f * GRAVITY * next - lower / next
            if (up < 0.05f) up = 0.05f
            if (up > 0.82f * down) return null
            // Where the note is not known ahead the bars step down in size, as they lie on a marimba.
            val low = notes.getOrNull(i)?.let { ((76 - it) / 28f).coerceIn(0f, 1f) } ?: (0.75f - 0.5f * i / hops.size)
            tiles.add(Tile(V(x, 0f, z), up, low))
        }
        return null
    }

    /** Half a hill: up or down by about [size] metres in [beats]. */
    class Wave(val beats: Int, val up: Boolean, val size: Float)

    /** The speed a rolling ball has to its credit, squared, for every metre of height: two g, less the share that goes into its spin. */
    const val FALL = 2 * 9.81f * 5 / 7
    private const val DRAG = 2 * 9.81f * 5 / 7 * 0.065f

    private class Half(val x: Float, val z: Float, val dx: Float, val dz: Float)
    private class Passed(val time: Float, val speed: Float, val arc: Float, val cuts: List<Float>)

    /** How a marble at [v] gets over half a hill: a stretch of cosine [dx] long and [dz] high. [cut] is the time between two notes. */
    private fun pass(v: Float, dx: Float, dz: Float, cut: Float): Passed? {
        var time = 0f
        var arc = 0f
        var last = 0f
        val cuts = ArrayList<Float>()
        val n = 64
        for (i in 1..n) {
            val z = dz * (1 - cos(PI.toFloat() * i / n)) / 2
            val ds = sqrt(dx * dx / (n * n) + (z - last) * (z - last))
            val w = v * v - FALL * (z + last) / 2 - DRAG * (arc + ds / 2)
            if (w < 0.36f) return null
            val dt = ds / sqrt(w)
            if (cut * (cuts.size + 1) <= time + dt) cuts.add(arc + ds * (cut * (cuts.size + 1) - time) / dt)
            time += dt
            arc += ds
            last = z
        }
        return Passed(time, sqrt(max(0.3f, v * v - FALL * dz - DRAG * arc)), arc, cuts)
    }

    /** The length that gives half a hill the right time, or null if it would be too steep, or throw the marble off its crest. */
    private fun fit(v: Float, dz: Float, time: Float, cut: Float): Pair<Float, Passed>? {
        var short = 0.02f
        var long = 4f * time
        repeat(24) { val m = (short + long) / 2; val p = pass(v, m, dz, cut); if (p == null || p.time > time) long = m else short = m }
        val p = pass(v, short, dz, cut) ?: return null
        if (abs(p.time - time) > 0.03f * time) return null
        val bend = 4.93f * abs(dz) / (short * short)
        val top = if (dz > 0) p.speed else v
        if (PI.toFloat() / 2 * abs(dz) / short > STEEPEST || top * top * bend > 0.80f * GRAVITY || bend > 8f) return null
        return short to p
    }

    /**
     * Hills to ride to the song, for a marble that comes at [speed]: every crest and every hollow is reached on a beat ([beat] seconds
     * of the marble's time), as high as its note is high. It is one block to a note, [cut] beats long, and curves by [degrees] in all. The last
     * wave is as high or low as leaves the marble at [last]. Nothing but the marble's own speed takes it up. Null if it cannot be done.
     */
    fun ride(speed: Float, beat: Float, waves: List<Wave>, degrees: Float, last: Float, cut: Float, notes: List<Int?> = emptyList()): Piece? {
        var v = speed
        var x = 0f
        var z = 0f
        var arc = 0f
        val halves = ArrayList<Half>()
        val stops = ArrayList<Float>()
        val borders = arrayListOf(0f)
        for ((i, w) in waves.withIndex()) {
            val time = w.beats * beat
            var dz = if (i == waves.lastIndex) (v * v - last * last) / FALL - 0.065f * (v + last) / 2 * time
                else if (w.up) min(w.size, (v * v - 0.72f) / FALL - 0.065f * 1.5f * time) else -w.size
            if (w.up && i < waves.lastIndex && dz < 0.015f) return null
            var fits: Pair<Float, Passed>? = null
            for (k in 0..14) { fits = fit(v, dz, time, cut * beat); if (fits != null) break; dz *= 0.86f }
            val (dx, p) = fits ?: return null
            halves.add(Half(x, z, dx, dz))
            // The last cut of a wave is its end.
            for (c in p.cuts) if (c < p.arc - 0.03f) borders.add(arc + c)
            x += dx; z += dz; arc += p.arc; v = p.speed
            borders.add(arc)
            if (i < waves.lastIndex) stops.add(arc)
        }
        val n = 900
        val turn = Math.toRadians(degrees.toDouble()).toFloat()
        val px = FloatArray(n + 1)
        val py = FloatArray(n + 1)
        for (i in 1..n) { val a = turn * ease((i - 0.5f) / n); px[i] = px[i - 1] + x / n * cos(a); py[i] = py[i - 1] + x / n * sin(a) }
        val way: Way = { t, o ->
            val k = (t * n).coerceIn(0f, n - 1e-2f)
            val j = k.toInt()
            o[0] = px[j] + (px[j + 1] - px[j]) * (k - j)
            o[1] = py[j] + (py[j + 1] - py[j]) * (k - j)
            val d = t * x
            val h = halves.last { it.x <= d + 1e-6f }
            val f = ((d - h.x) / h.dx).coerceIn(0f, 1f)
            o[2] = h.z + h.dz * (1 - cos(PI.toFloat() * f)) / 2
            val fast = max(0.5f, speed * speed - FALL * o[2] - DRAG * d * 1.15f)
            o[3] = -0.8f * atan(fast * turn * 6 * t * (1 - t) / x / GRAVITY)
        }
        return Piece("ride", false, listOf(way), degrees, borders = borders, stops = stops, notes = List(borders.size - 1) { notes.getOrNull(it) })
    }

    private const val STEEPEST = 1.5f

    /** A run-up by itself. */
    fun ramp(length: Float): (Float, FloatArray) -> Unit = straight(length, RAMP_DROP)

    const val RAMP_DROP = 0.02f
}

/** Corners per ring of the drawn body. */
internal class Outline {
    val q = ArrayList<FloatArray>()

    init {
        val h = (PI / 2).toFloat()
        val e = 0.0022f
        val yc = GROOVE - CORNER
        val zc = FLOOR_BEND - sqrt((FLOOR_BEND - CORNER) * (FLOOR_BEND - CORNER) - yc * yc)
        val phi = asin(yc / (FLOOR_BEND - CORNER))
        fun arc(cy: Float, cz: Float, r: Float, from: Float, to: Float, n: Int, s: Float = 1f) {
            for (i in 0 until n) { val a = from + (to - from) * i / (n - 1); q.add(floatArrayOf(cy + r * cos(a), cz + r * sin(a), s * cos(a), s * sin(a))) }
        }
        arc(WALL - e, UNDERSIDE + e, e, -h, 0f, 3)
        arc(WALL - e, RIM - e, e, 0f, h, 3)
        arc(GROOVE + e, RIM - e, e, h, 2 * h, 3)
        arc(yc, zc, CORNER, 0f, -(h - phi), 5, -1f)
        arc(0f, FLOOR_BEND, FLOOR_BEND, -h + phi * .75f, -h - phi * .75f, 6, -1f)
        arc(-yc, zc, CORNER, -h - phi, -2 * h, 5, -1f)
        arc(-GROOVE - e, RIM - e, e, 0f, h, 3)
        arc(-WALL + e, RIM - e, e, h, 2 * h, 3)
        arc(-WALL + e, UNDERSIDE + e, e, 2 * h, 3 * h, 3)
        // The underside is wide and, in a banked turn, twisted: a few corners across keep it true.
        for (y in floatArrayOf(-0.06f, -0.02f, 0.02f, 0.06f)) q.add(floatArrayOf(y, UNDERSIDE, 0f, -1f))
    }
}

/** A piece as triangles: per corner its place (3), tangent (3), left (3), place in the section (2), facing (3) and zone (1). */
internal class Body(piece: Piece) {
    val corners: FloatArray
    val faces: ShortArray

    init {
        val ring = Outline().q
        val m = ring.size
        val v = ArrayList<Float>()
        val f = ArrayList<Short>()
        var zone = 0
        for (s in piece.spans) {
            val bevel = 0.0016f
            val blocks = s.borders?.let { b -> (0 until b.size - 1).map { (b[it] + if (it > 0) GAP else 0f) to (b[it + 1] - if (it < b.size - 2) GAP else 0f) } } ?: listOf(0f to s.length)
            for ((index, block) in blocks.withIndex()) {
            val (begin, stop) = block
            val long = stop - begin
            val k = max(4, (long / 0.022f).toInt())
            val at = (listOf(0f, bevel) + (1 until k).map { bevel + (long - 2 * bevel) * it / k } + listOf(long - bevel, long)).map { begin + it }
            val base = v.size / FLOATS
            at.forEachIndexed { i, a ->
                val x = (a / s.step).coerceIn(0f, s.p.lastIndex - 1e-3f)
                val j = x.toInt()
                val g = x - j
                val p = mix(s.p[j], s.p[j + 1], g)
                val t = mix(s.t[j], s.t[j + 1], g).unit()
                val l = mix(s.l[j], s.l[j + 1], g).let { (it - t * t.dot(it)).unit() }
                val u = t.cross(l)
                val tilt = if (i == 0) -1f else if (i == at.lastIndex) 1f else 0f
                for (c in ring) {
                    val y = c[0] - if (tilt != 0f) c[2] * bevel else 0f
                    val z = c[1] - if (tilt != 0f) c[3] * bevel else 0f
                    val w = p + l * y + u * z
                    for (n in floatArrayOf(w.x, w.y, w.z, t.x, t.y, t.z, l.x, l.y, l.z, y, z, tilt, c[2], c[3], zone + if (s.borders != null) index + 0.5f else a / s.length * s.zones)) v.add(n)
                }
            }
            for (i in 0 until at.lastIndex) for (j in 0 until m) {
                val a = base + i * m + j
                val b = base + i * m + (j + 1) % m
                for (n in intArrayOf(a, b, a + m, b, b + m, a + m)) f.add(n.toShort())
            }
            }
            zone += s.zones
            // The tiles lie between the first span and the second.
            if (s === piece.spans.first()) for (tile in piece.tiles) { bar(tile, zone + 0.5f, v, f); zone++ }
        }
        corners = v.toFloatArray()
        faces = f.toShortArray()
    }

    /** A bar across the way. Its edges are given the places in the section that the edges of a wall have, so that they shine alike. */
    private fun bar(tile: Tile, zone: Float, v: ArrayList<Float>, f: ArrayList<Short>) {
        val x = 0.034f + 0.018f * tile.low
        val y = 0.075f + 0.075f * tile.low
        val z = 0.026f
        val aside = V(0f, 0.05f * (tile.low - 0.5f), 0f)
        fun face(n: V, a: V, b: V) {
            val base = v.size / FLOATS
            for (k in 0..3) {
                val s = if (k == 0 || k == 3) -1f else 1f
                val r = if (k < 2) -1f else 1f
                val c = V(n.x + a.x * s + b.x * r, n.y + a.y * s + b.y * r, n.z + a.z * s + b.z * r)
                val w = tile.at + aside + V(c.x * x, c.y * y, (c.z - 1) * z / 2)
                for (q in floatArrayOf(w.x, w.y, w.z, 1f, 0f, 0f, 0f, 1f, 0f, c.y * WALL, RIM + (c.z - 1) * 0.015f, n.x, n.y, n.z, zone)) v.add(q)
            }
            for (k in intArrayOf(0, 1, 2, 0, 2, 3)) f.add((base + k).toShort())
        }
        face(V(0f, 0f, 1f), V(1f, 0f, 0f), V(0f, 1f, 0f))
        face(V(0f, 0f, -1f), V(0f, 1f, 0f), V(1f, 0f, 0f))
        face(V(1f, 0f, 0f), V(0f, 1f, 0f), V(0f, 0f, 1f))
        face(V(-1f, 0f, 0f), V(0f, 0f, 1f), V(0f, 1f, 0f))
        face(V(0f, 1f, 0f), V(0f, 0f, 1f), V(1f, 0f, 0f))
        face(V(0f, -1f, 0f), V(1f, 0f, 0f), V(0f, 0f, 1f))
    }

    companion object {
        const val FLOATS = 15
        /** Half the gap between two blocks. */
        private const val GAP = 0.0022f
    }
}
