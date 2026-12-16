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
internal const val WALL = 0.150f
internal const val UNDERSIDE = -0.12f
internal const val RIM = 0.050f
internal const val FLOOR_BEND = 0.16f
private const val CORNER = 0.030f
private const val ZONE_LENGTH = 0.36f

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

/** What the track is made of for a while. The marble runs on all of them alike; they are what a song is told by from across the room. */
internal enum class Look {
    /** A block with a groove, as thick as it is wide. */
    Block,
    /** A thin band with low edges. */
    Ribbon,
    /** Broad and heavy. */
    Slab,
    /** Two rods, and nothing between them. */
    Rails;

    /** Where a corner of the block's section, at [y] across and [z] up, is in this one. */
    fun y(y: Float) = if (this == Slab && abs(y) > GROOVE + 0.01f) y * 1.22f else y
    fun z(y: Float, z: Float) = when {
        (this == Ribbon || this == Slab) && abs(y) >= GROOVE - 0.001f && z > 0.01f -> z * 0.56f
        z < -0.02f && this == Ribbon -> z * 0.28f
        z < -0.02f && this == Slab -> z * 1.9f
        else -> z
    }
}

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
internal class Span(way: Way, mirror: Boolean, borders: List<Float>? = null, loop: Boolean = false) {
    val step: Float
    val length: Float
    val p: Array<V>
    val t: Array<V>
    val l: Array<V>
    val u: Array<V>
    val zones: Int

    /** Where each of its blocks begins and ends. A block is one light. */
    val borders: FloatArray

    /** The light zone, counted in fractions from the start of the span, at [s] along it. */
    fun zone(s: Float): Float {
        val b = borders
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
        this.borders = borders?.let { b -> FloatArray(b.size) { length * b[it] / b.last() } } ?: FloatArray(zones + 1) { length * it / zones }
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
            // In a loop up turns over; what stays put there is the side.
            val left = if (loop) (V(0f, 1f, 0f) - t[i] * t[i].y).unit() else V(0f, 0f, 1f).cross(t[i]).unit()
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
internal class Tile(
    val at: V, val up: Float, val low: Float, /** What is sung on it: the tile is then the word itself, in letters that stand. */ val word: String? = null, /** How wide that may be. */ val wide: Float = 0.3f, /** For an angled block: which way its face looks, and the way it sends the marble on. */ val face: V? = null, val on: V = V(1f, 0f, 0f),
    /** For a plain block to land on: how far it goes before and after the strike, how broad it is to each side and how thick. */ val pad: FloatArray? = null,
) {
    /** The other parts of the same word, this one among them: they are set as one word, each part as near as it can be to where it is struck. */
    var mates: List<Tile> = emptyList()

    /** All the words of the line: they are set at about one size. */
    var line: List<Tile> = emptyList()
}

/**
 * A kind of piece. Mirrored pieces turn the other way. Between two spans there may be [tiles]; [air] is the line the marble
 * takes through a gap, for pieces made to measure, so that nothing is built across it.
 */
internal class Piece(
    val name: String, val mirrored: Boolean, ways: List<Way>, degrees: Float, val tiles: List<Tile> = emptyList(), air: List<V> = emptyList(),
    borders: List<Float>? = null, stops: List<Float> = emptyList(),
    /** The note each block was made for, where that was known. */
    val notes: List<Int?> = emptyList(),
    /** The blocks that have a gate over them. */
    val roofed: Set<Int> = emptySet(),
    /** For the opening: the funnel over it. */
    val funnel: Funnel? = null,
    val look: Look = Look.Block,
) {
    val spans = ways.mapIndexed { i, w -> Span(w, mirrored, borders.takeIf { i == 0 }, name == "loop" || name == "funnel") }

    /** Places along it, crests and hollows, that the marble is to come to on a beat. */
    val stops = stops.map { it * spans[0].length / (borders?.last() ?: 1f) }

    /** Made to measure for one moment of one song, rather than out of the kit. */
    val custom get() = name == "leap" || name == "tiles" || name == "ride" || name == "loop" || name == "funnel"

    /** Needs more room under it than most. */
    val tall get() = roofed.isNotEmpty() || look == Look.Slab || tiles.any { it.pad != null }

    /** Its triangles, worked out ahead by whoever lays the track, and let go once they are on the graphics chip. */
    @Volatile var body: Body? = null
    val turn = Math.toRadians((if (mirrored) -degrees else degrees).toDouble()).toFloat()
    val end: V = spans.last().p.last()
    val zones = spans.sumOf { it.zones } + tiles.size + (funnel?.let { Funnel.RINGS } ?: 0)
    val length = spans.sumOf { it.length.toDouble() }.toFloat()

    /** The middle of each of its light zones. */
    val centres: List<V> = (funnel?.let { f -> (0 until Funnel.RINGS).map { f.middle(it) } } ?: emptyList()) + spans.flatMapIndexed { i, s ->
        val own = (0 until s.zones).map { z -> val a = (s.borders[z] + s.borders[z + 1]) / 2; val j = (a / s.step).toInt().coerceIn(0, s.p.lastIndex); s.p[j] + s.u[j] * 0.03f }
        if (i == 0) own + tiles.map { it.at } else own
    }

    /** Points along it about 8 cm apart, to see what it would run into. */
    val rough: List<V> = spans.flatMap { s -> val k = max(1, (0.08f / s.step).toInt()); s.p.indices.filter { it % k == 0 || it == s.p.lastIndex }.map { s.p[it] } } + air + (funnel?.rough ?: emptyList())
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

    fun piece(name: String, mirrored: Boolean = false, look: Look = Look.Block): Piece = synchronized(made) {
        made.getOrPut("$name$mirrored$look") { val (w, d) = ways.getValue(name); Piece(name, mirrored, w, d, look = look) }
    }

    val names get() = ways.keys

    /** The far side for a marble whose middle comes down at slope [m] through ([midX], [midZ]): along its fall at first, then out level for [more] metres. */
    private fun catch(midX: Float, midZ: Float, m: Float, more: Float): Way {
        // The marble's middle comes to (midX, midZ); it touches the slope square to it, a little behind and under that.
        val c = 1 / sqrt(1 + m * m)
        val x = midX - MARBLE * m * c
        val z = midZ - MARBLE * c
        val length = catchLength(m)
        // The bend comes on gently at the start and goes off gently at the end.
        return { t, o ->
            val d = (length + more) * t
            val k = max(0f, 1 - d / length)
            o[0] = x + d; o[1] = 0f; o[3] = 0f
            o[2] = z - m * length * (0.5f - (k * k * k - 0.5f * k * k * k * k))
        }
    }

    private fun aside(way: Way, y: Float): Way = { t, o -> way(t, o); o[1] += y }

    private fun catchLength(m: Float) = max(0.42f, 0.34f * m + 0.10f)

    /** How much longer the far side has to be for the marble, which lands at [v], to come off it on a beat; [left] is the time to the next one. */
    private fun rest(v: Float, m: Float, left: Float, beat: Float): Float {
        val length = catchLength(m)
        var time = 0f
        var w = v * v
        var last = 0f
        for (i in 1..40) {
            val k = 1 - i / 40f
            val z = -m * length * (0.5f - (k * k * k - 0.5f * k * k * k * k))
            val ds = sqrt(length * length / 1600 + (z - last) * (z - last))
            w += FALL * (last - z) - DRAG * ds
            time += ds / sqrt(max(0.2f, w))
            last = z
        }
        var want = left
        while (want < time) want += beat
        return (want - time) * sqrt(max(0.2f, w))
    }

    /** A ramp with its end turned up, of the length that takes a marble at [v] just [time], and the speed it leaves with. [kick] is the slope of the end. */
    private fun ramp(v: Float, time: Float, kick: Float): Pair<Float, Float>? {
        var short = 0.05f
        var long = 4 * time
        var off = 0f
        repeat(22) {
            val length = (short + long) / 2
            var t = 0f
            var w = v * v
            for (i in 1..40) {
                val rise = kick * length / 2 * ((i / 40f) * (i / 40f) - ((i - 1) / 40f) * ((i - 1) / 40f))
                val ds = sqrt(length * length / 1600 + rise * rise)
                // Going into the bend it weighs more, and drags more.
                w -= FALL * rise + DRAG * ds * (1 + w * kick / length / GRAVITY)
                if (w < 0.5f) { t = 9f; break }
                t += ds / sqrt(w)
            }
            off = sqrt(max(0.5f, w))
            if (t > time) long = length else short = length
        }
        return if (short < 0.1f || off < 0.9f) null else short to off
    }

    private fun kicker(length: Float, kick: Float): Way = { t, o -> o[0] = length * t; o[1] = 0f; o[2] = kick * length / 2 * t * t; o[3] = 0f }

    /**
     * A leap for a marble that comes at [speed]: up a ramp in [up] seconds, through the air for [air] seconds, and down on a far side that is just
     * where it falls, which brings it out level on a beat.
     */
    fun leap(speed: Float, up: Float, air: Float, beat: Float, look: Look = Look.Block): Piece? {
        for (kick in floatArrayOf(0.75f, 0.62f, 0.45f, 0.28f, 0.1f)) {
            val (length, off) = ramp(speed, up, kick) ?: continue
            val c = 1 / sqrt(1 + kick * kick)
            val vx = off * c
            val vz = off * c * kick
            // The middle of the marble, square to the end of the ramp.
            val x = length - MARBLE * kick * c
            val z = kick * length / 2 + MARBLE * c
            val down = GRAVITY * air - vz
            if (down < 0.1f) continue
            val line = (1..6).map { val t = air * it / 7; V(x + vx * t, 0f, z + vz * t - 0.5f * GRAVITY * t * t) }
            val m = down / vx
            if (m > 1.75f) continue
            val more = rest(sqrt(vx * vx + down * down), m, beat, beat)
            return Piece("leap", false, listOf(kicker(length, kick), catch(x + vx * air, z + vz * air - 0.5f * GRAVITY * air * air - 0.006f, m, more)), 0f, emptyList(), line, look = look)
        }
        return null
    }

    /**
     * A row of tiles for a marble that comes at [speed] and has [up] seconds to the end of the ramp: it comes down on the first after hops[0]
     * seconds, on the next after hops[1], and so on, and after the last hop on the far side. Each tile lies a little lower than the one before and
     * gives back only part of the marble's fall, as a sprung bar does, so nothing but gravity is needed. [left] is the time from there to a beat.
     */
    fun tiles(speed: Float, up: Float, hops: List<Float>, left: Float, beat: Float, notes: List<Int?> = emptyList(), words: List<String?> = emptyList(), /** By how much it is sent off to one side and the other, in radians, for angled blocks. */ zig: Float = 0f, /** Down a steep stair rather than a shallow one. */ steep: Boolean = false, /** Plain blocks this thick to land on, rather than keys. */ pads: Float = 0f, look: Look = Look.Block): Piece? {
        val (length, v) = ramp(speed, up, 0f) ?: return null
        var x = length
        var y = 0f
        var dir = V(1f, 0f, 0f)
        var z = 0f
        var rise = 0f
        val tiles = ArrayList<Tile>()
        val air = ArrayList<V>()
        for (i in hops.indices) {
            val t = hops[i]
            for (k in 1..3) { val s = t * k / 4; air.add(V(x + dir.x * v * s, y + dir.y * v * s, z + MARBLE + rise * s - 0.5f * GRAVITY * s * s)) }
            x += dir.x * v * t
            y += dir.y * v * t
            z += rise * t - 0.5f * GRAVITY * t * t
            val down = GRAVITY * t - rise
            if (i == hops.lastIndex) {
                // Letters that go on from the ones before, marked so, make one word with them.
                var word = ArrayList<Tile>()
                for ((k, t) in tiles.withIndex()) { if (words.getOrNull(k)?.startsWith("+") != true) word = ArrayList(); word.add(t); t.mates = word; t.line = tiles }
                val more = rest(sqrt(v * v + down * down), down / v, left, beat)
                return Piece("tiles", false, listOf(straight(length, 0f), aside(catch(x, z + MARBLE - 0.006f, down / v, more), y)), 0f, tiles, air, look = look)
            }
            val next = hops[i + 1]
            rise = min(0.5f * GRAVITY * next - (if (steep) 0.055f + 0.36f * next else 0.012f + 0.10f * next) / next, 0.84f * down).coerceAtLeast(0.05f)
            // Where the note is not known ahead the bars step down in size, as they lie on a marimba.
            val low = notes.getOrNull(i)?.let { ((76 - it) / 28f).coerceIn(0f, 1f) } ?: (0.75f - 0.5f * i / hops.size)
            var face: V? = null
            if (zig > 0f) {
                // The last one sends it straight on again.
                val turn = if (i == hops.lastIndex - 1) 0f else if (i % 2 == 0) zig else -zig
                val on = V(cos(turn), sin(turn), 0f)
                face = (on * v + V(0f, 0f, rise) - dir * v + V(0f, 0f, down)).unit()
                dir = on
            }
            tiles.add(Tile(V(x, y, z), rise, low, words.getOrNull(i)?.removePrefix("+"), 0.92f * v * min(2 * t, next), face, dir, if (pads <= 0f) null else {
                // As long as leaves a finger's breadth to the ones on either side. One that is fallen on from high up is broader and thicker.
                val heavy = ((t - 0.28f) / 0.12f).coerceIn(0f, 1f)
                floatArrayOf(min(0.5f * v * t - 0.012f, 0.16f + 0.08f * heavy), min(0.5f * v * next - 0.012f, 0.20f + 0.06f * heavy), WALL + 0.07f * heavy, pads + 0.10f * heavy)
            }))
        }
        return null
    }

    /**
     * A loop as high as a marble at [speed] can ride with weight to spare at the top, which it passes on a beat. It is tighter at the top than at the foot, as
     * a roller coaster's is, and comes out beside where it went in. Null if the marble is too slow for one worth seeing.
     */
    fun loop(speed: Float, beat: Float, cut: Float, look: Look = Look.Ribbon): Piece? {
        // The shape at unit size: it turns by less at the foot and by more at the top.
        val n = 360
        val ux = FloatArray(n + 1); val uz = FloatArray(n + 1); val us = FloatArray(n + 1)
        for (i in 1..n) {
            val a = 2 * PI.toFloat() * (i - 0.5f) / n
            val ds = 2 * PI.toFloat() / n / (1 + 1.2f * (1 - cos(a)) / 2)
            ux[i] = ux[i - 1] + cos(a) * ds; uz[i] = uz[i - 1] + sin(a) * ds; us[i] = us[i - 1] + ds
        }
        // Rides it: pressed into the bend it weighs several times what it does, and drags as much more. Gives the time to the top, the time down from
        // there and the speed at the end, or null if it would not stay on.
        fun rides(size: Float): Triple<Float, Float, Float>? {
            var w = speed * speed - DRAG * beat * speed
            var up = 0f
            var down = 0f
            for (i in 1..n) {
                val a = 2 * PI.toFloat() * (i - 0.5f) / n
                val press = GRAVITY * cos(a) + w * (1 + 1.2f * (1 - cos(a)) / 2) / size
                if (press < 0.40f * GRAVITY) return null
                val ds = (us[i] - us[i - 1]) * size
                w -= FALL * size * (uz[i] - uz[i - 1]) + DRAG * ds * press / GRAVITY
                if (w < 0.7f) return null
                if (i <= n / 2) up += ds / sqrt(w) else down += ds / sqrt(w)
            }
            return Triple(up, down, sqrt(w))
        }
        var size = 0.48f
        while (size > 0.15f && rides(size) == null) size -= 0.005f
        val (up, down, off) = rides(size) ?: return null
        val lead = (kotlin.math.ceil((up + 0.04f) / beat) * beat - up) * speed
        val out = (kotlin.math.ceil((down + 0.04f) / beat) * beat - down) * off
        val beats = kotlin.math.ceil((up + 0.04f) / beat) + kotlin.math.ceil((down + 0.04f) / beat)
        val round = us[n] * size
        val whole = lead + round + out
        val side = 2 * WALL + 0.035f
        val way: Way = { t, o ->
            val s = t * whole
            o[3] = 0f
            if (s <= lead) { o[0] = s; o[1] = 0f; o[2] = 0f }
            else if (s >= lead + round) { o[0] = lead + ux[n] * size + s - lead - round; o[1] = side; o[2] = 0f }
            else {
                val q = (s - lead) / size
                var lo = 0; var hi = n - 1
                while (lo < hi) { val m = (lo + hi + 1) / 2; if (us[m] <= q) lo = m else hi = m - 1 }
                val f = (q - us[lo]) / (us[lo + 1] - us[lo])
                o[0] = lead + (ux[lo] + (ux[lo + 1] - ux[lo]) * f) * size
                o[2] = (uz[lo] + (uz[lo + 1] - uz[lo]) * f) * size
                o[1] = side * ease((s - lead) / round)
            }
        }
        val blocks = max(4, Math.round(beats / cut))
        return Piece("loop", false, listOf(way), 0f, borders = List(blocks + 1) { whole * it / blocks }, stops = listOf(lead + round / 2), look = look)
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
        var long = max(4f, 1.6f * v) * time
        repeat(24) { val m = (short + long) / 2; val p = pass(v, m, dz, cut); if (p == null || p.time > time) long = m else short = m }
        val p = pass(v, short, dz, cut) ?: return null
        if (abs(p.time - time) > 0.03f * time) return null
        val bend = 4.93f * abs(dz) / (short * short)
        val top = if (dz > 0) p.speed else v
        if (PI.toFloat() / 2 * abs(dz) / short > STEEPEST || top * top * bend > 0.80f * GRAVITY || bend > 6.5f) return null
        return short to p
    }

    /**
     * Hills to ride to the song, for a marble that comes at [speed]: every crest and every hollow is reached on a beat ([beat] seconds
     * of the marble's time), as high as its note is high. It is one block to a note, [cut] beats long, and curves by [degrees] in all. The last
     * wave is as high or low as leaves the marble at [last]. Nothing but the marble's own speed takes it up. Null if it cannot be done.
     */
    fun ride(speed: Float, beat: Float, waves: List<Wave>, degrees: Float, last: Float, cut: Float, notes: List<Int?> = emptyList(), tunnel: Boolean = false, /** How far it swings from side to side, in radians, and how often in all. */ swing: Float = 0f, swings: Int = 0, look: Look = Look.Block): Piece? {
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
                else if (w.up) min(w.size, (v * v - 0.60f) / FALL - 0.065f * 1.5f * time) else -w.size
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
        for (i in 1..n) { val u = (i - 0.5f) / n; val a = turn * ease(u) + swing * sin(PI.toFloat() * swings * u) * min(1f, min(u, 1 - u) * swings * 2); px[i] = px[i - 1] + x / n * cos(a); py[i] = py[i - 1] + x / n * sin(a) }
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
            val sway = swing * PI.toFloat() * swings * cos(PI.toFloat() * swings * t) * min(1f, min(t, 1 - t) * swings * 2)
            o[3] = -0.9f * atan(fast * (turn * 6 * t * (1 - t) + sway) / x / GRAVITY)
        }
        return Piece(
            "ride", false, listOf(way), degrees, borders = borders, stops = stops, notes = List(borders.size - 1) { notes.getOrNull(it) },
            roofed = if (tunnel && look == Look.Block) roofs(way, borders) else emptySet(), look = look,
        )
    }

    /** The blocks that can have a roof: not in a hollow, where it would fold up, and every other one at most. */
    private fun roofs(way: Way, borders: List<Float>): Set<Int> {
        val s = Span(way, false, borders)
        val b = s.borders
        val can = (0 until s.zones).map { z -> s.p.indices.none { i -> i > 0 && i * s.step in b[z] - 0.01f..b[z + 1] + 0.01f && (s.t[i] - s.t[i - 1]).dot(s.u[i]) / s.step > 1.6f } }
        return can.indices.filter { can[it] && it % 2 == 1 }.toSet()
    }

    private const val STEEPEST = 1.5f

    /**
     * How the run opens: the marble circles down a funnel, faster and faster, as a coin does, and drops through the hole on a beat into a chute that
     * sends it on its way. [turns] is how many beats it circles for.
     */
    fun opening(beat: Float, turns: Int, entered: Boolean = false): Piece {
        val f = Funnel(turns * beat, entered)
        // Down the chute: a quarter of a circle, and then straight for as long as brings it out on a beat.
        val bend = 0.30f
        var time = f.fall
        var w = f.drop * f.drop
        for (i in 1..40) { val a = PI.toFloat() / 2 * i / 40; val b = PI.toFloat() / 2 * (i - 1) / 40; val ds = bend * PI.toFloat() / 80; w += FALL * bend * (sin(a) - sin(b)) - DRAG * ds * 1.4f; time += ds / sqrt(w) }
        var want = beat
        while (want < time + 0.04f) want += beat
        val more = (want - time) * sqrt(w)
        val curve = bend * PI.toFloat() / 2
        val way: Way = { t, o ->
            val s = t * (curve + more)
            val a = min(s / bend, PI.toFloat() / 2)
            o[0] = f.foot.x + bend * (1 - cos(a)) + max(0f, s - curve); o[1] = f.foot.y; o[2] = f.foot.z - bend * sin(a); o[3] = 0f
        }
        return Piece("funnel", false, listOf(way), 0f, funnel = f)
    }

}

/**
 * A funnel such as coins are rolled down for charity: its side falls away as one over the distance to the middle. A marble that loses a little speed all
 * the time circles lower and faster; [time] is how long this one takes from the rim to the hole. The middle of the hole stands over the start of the chute.
 */
internal class Funnel(val time: Float, /** Come to from a track that runs along x, rather than out of nowhere. */ private val entered: Boolean = false) {
    private val a = 1 / sqrt(RIM_AT)
    private val b = 1 / sqrt(HOLE)

    /** How fast it is falling at the hole, and then at the foot of the fall, and how long the fall takes. */
    private val sinks = STEEP / (HOLE * HOLE) * 2 * (b - a) / time * HOLE * sqrt(HOLE)
    val drop = sqrt(sinks * sinks + 2 * GRAVITY * FALLS)
    val fall = (drop - sinks) / GRAVITY
    private val first = if (entered) -PI.toFloat() / 2 else PI.toFloat()

    /** Where the start of the chute is. */
    val foot: V by lazy { if (!entered) V(0f, 0f, 0f) else { val q = out(RIM_AT); val lean = STEEP / (RIM_AT * RIM_AT); V(-MARBLE, q, MARBLE - side(RIM_AT) - MARBLE / sqrt(1 + lean * lean)) } }
    val axis: V by lazy { foot + V(MARBLE, 0f, 0f) }

    /** The side's height at [r] from the middle. */
    fun side(r: Float) = FALLS - MARBLE + STEEP / HOLE - STEEP / r

    private fun radius(t: Float): Float { val k = a + (b - a) * (t / time).coerceIn(0f, 1f); return 1 / (k * k) }

    /** How far the middle of the marble is from the axis when it touches the side at [r]. */
    private fun out(r: Float): Float { val lean = STEEP / (r * r); return r - MARBLE * lean / sqrt(1 + lean * lean) }

    /** How far round it has gone, in 400 steps: at each distance it has the speed that keeps it circling there. */
    private val turns = FloatArray(401).also { for (i in 1..400) { val r = radius(time * (i - 0.5f) / 400); it[i] = it[i - 1] + sqrt(GRAVITY * STEEP / out(r)) / r * time / 400 } }

    private fun angle(t: Float): Float { val x = (t / time * 400).coerceIn(0f, 399.99f); val i = x.toInt(); return turns[i] + (turns[i + 1] - turns[i]) * (x - i) }

    private fun circling(t: Float): V {
        val r = radius(t)
        val lean = STEEP / (r * r)
        val c = 1 / sqrt(1 + lean * lean)
        val q = out(r)
        val w = angle(t) + first
        return V(q * cos(w), q * sin(w), side(r) + MARBLE * c) + axis
    }

    /** Where the middle of the marble is [t] seconds after it set off, until it reaches the chute. */
    fun at(t: Float): V {
        if (t <= time) return circling(t)
        val s = t - time
        val from = circling(time)
        // In the neck of the hole it loses its way round and only falls.
        val k = max(0f, 1 - s / (0.7f * fall)).let { it * it }
        val w = s * 18f
        val x = from.x - axis.x
        val y = from.y - axis.y
        return V(axis.x + (x * cos(w) - y * sin(w)) * k, axis.y + (x * sin(w) + y * cos(w)) * k, (from.z - sinks * s - GRAVITY * s * s / 2).let { z -> z + (foot.z - (from.z - sinks * fall - GRAVITY * fall * fall / 2)) * (s / fall) })
    }

    /** Which ring of light it is in, in fractions from the rim. */
    fun ring(t: Float): Float = if (t >= time) RINGS - 0.02f else { val r = radius(t); (0 until RINGS).firstOrNull { r > edge(it + 1) }?.let { it + ((edge(it) - r) / (edge(it) - edge(it + 1))).coerceIn(0f, 0.98f) } ?: (RINGS - 0.02f) }

    /** The outer edge of ring [i]: the rings narrow towards the hole. */
    fun edge(i: Int): Float { val k = a * 0.93f + (b - a * 0.93f) * i / RINGS; return 1 / (k * k) }

    fun middle(i: Int): V { val r = (edge(i) + edge(i + 1)) / 2; return axis + V(0f, 0f, side(r) + 0.06f) }

    val rough: List<V> get() = floatArrayOf(0.15f, 0.35f, 0.55f).flatMap { r -> (0 until 12).map { i -> val w = 2 * PI.toFloat() * i / 12; axis + V(r * cos(w), r * sin(w), side(r)) } }

    companion object {
        const val RINGS = 12
        const val RIM_AT = 0.50f
        const val HOLE = 0.11f
        const val STEEP = 0.055f
        const val FALLS = 0.20f
    }
}

/** Corners per ring of the drawn body. */
internal class Outline(under: Float = UNDERSIDE) {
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
        arc(WALL - e, under + e, e, -h, 0f, 2)
        arc(WALL - e, RIM - e, e, 0f, h, 2)
        arc(GROOVE + e, RIM - e, e, h, 2 * h, 2)
        arc(yc, zc, CORNER, 0f, -(h - phi), 4, -1f)
        arc(0f, FLOOR_BEND, FLOOR_BEND, -h + phi * .75f, -h - phi * .75f, 3, -1f)
        arc(-yc, zc, CORNER, -h - phi, -2 * h, 4, -1f)
        arc(-GROOVE - e, RIM - e, e, 0f, h, 2)
        arc(-WALL + e, RIM - e, e, h, 2 * h, 2)
        arc(-WALL + e, under + e, e, 2 * h, 3 * h, 2)
        // The underside is wide and, in a banked turn, twisted: a few corners across keep it true.
        for (y in floatArrayOf(0f)) q.add(floatArrayOf(y, under, 0f, -1f))
    }
}

/** A piece as triangles: per corner its place (3), tangent (3), left (3), place in the section (2), facing (3) and zone (1). */
internal class Body(piece: Piece) {
    val corners: FloatArray
    val faces: ShortArray

    init {
        // A loop is a ribbon, so that it is seen to be a ring.
        val look = piece.look
        val under = UNDERSIDE
        val ring = Outline(under).q
        val m = ring.size
        val v = ArrayList<Float>()
        val f = ArrayList<Short>()
        var zone = 0
        piece.funnel?.let { funnel(it, v, f); zone = Funnel.RINGS }
        for (s in piece.spans) {
            val blocks = s.borders.let { b -> (0 until b.size - 1).map { b[it] to b[it + 1] } }
            for ((index, block) in blocks.withIndex()) {
            val (begin, stop) = block
            val long = stop - begin
            val k = max(3, (long / (if (piece.name == "loop") 0.024f else 0.031f)).toInt())
            val at = (0..k).map { begin + long * it / k }
            fun frame(a: Float): Array<V> {
                val x = (a / s.step).coerceIn(0f, s.p.lastIndex - 1e-3f)
                val j = x.toInt()
                val g = x - j
                val t = mix(s.t[j], s.t[j + 1], g).unit()
                val l = mix(s.l[j], s.l[j + 1], g).let { (it - t * t.dot(it)).unit() }
                return arrayOf(mix(s.p[j], s.p[j + 1], g), t, l, t.cross(l))
            }
            fun corner(w: Array<V>, y: Float, z: Float, qy: Float, qz: Float, along: Float, ny: Float, nz: Float, light: Float, from: Float = 7f, to: Float = 7f) {
                val (p, t, l, u) = w
                val c = p + l * look.y(y) + u * look.z(y, z)
                for (n in floatArrayOf(c.x, c.y, c.z, t.x, t.y, t.z, l.x, l.y, l.z, qy, qz, along, ny, nz, light, from, to)) v.add(n)
            }
            fun quad(flip: Boolean) {
                val b = v.size / FLOATS - 4
                for (n in if (flip) intArrayOf(0, 2, 1, 0, 3, 2) else intArrayOf(0, 1, 2, 0, 2, 3)) f.add((b + n).toShort())
            }
            if (look == Look.Rails) { rails(at.map(::frame), begin, stop, at, zone + index + 0.5f, v, f); continue }
            val base = v.size / FLOATS
            at.forEachIndexed { i, a ->
                val w = frame(a)
                for (c in ring) corner(w, c[0], c[1], c[0], c[1], 0f, c[2], c[3], zone + index + 0.5f, a - begin, stop - a)
            }
            for (i in 0 until at.lastIndex) for (j in 0 until m) {
                val a = base + i * m + j
                val b = base + i * m + (j + 1) % m
                for (n in intArrayOf(a, b, a + m, b, b + m, a + m)) f.add(n.toShort())
            }
            // Where the track begins or ends in the air: its walls, and its bed up to the groove. Between blocks there is nothing to close.
            for (last in booleanArrayOf(false, true)) {
                if (if (last) index < blocks.lastIndex else index > 0) continue
                val w = frame(if (last) stop else begin)
                val light = zone + index + 0.5f
                val e = if (last) 1f else -1f
                fun end(y0: Float, y1: Float, low: Float, h0: Float, h1: Float, q: Float) {
                    corner(w, y0, low, y0, low, e, 0f, 0f, light); corner(w, y1, low, y1, low, e, 0f, 0f, light)
                    corner(w, y1, h1, y1, min(h1, q), e, 0f, 0f, light); corner(w, y0, h0, y0, min(h0, q), e, 0f, 0f, light)
                    quad(!last)
                }
                end(GROOVE, WALL, under, RIM, RIM, RIM)
                end(-WALL, -GROOVE, under, RIM, RIM, RIM)
                for (k in 0 until 6) { val y0 = -GROOVE + 2 * GROOVE * k / 6; val y1 = -GROOVE + 2 * GROOVE * (k + 1) / 6; end(y0, y1, under, bed(y0), bed(y1), RIM) }
            }
            if (index in piece.roofed) {
                // A gate over the start of the block, where the beat falls: outside up and over, inside back.
                val round = listOf(-WALL to RIM, WALL to RIM, WALL to ROOF, -WALL to ROOF)
                val hole = listOf(-GROOVE to RIM, GROOVE to RIM, GROOVE to ROOF - 0.045f, -GROOVE to ROOF - 0.045f)
                fun edge(y: Float, z: Float) = min(RIM, z - (ROOF - RIM))
                val deep = min(0.10f, long * 0.45f)
                val steps = 2
                for (i in 0 until steps) {
                    val w0 = frame(begin + deep * i / steps)
                    val w1 = frame(begin + deep * (i + 1) / steps)
                    for (inner in booleanArrayOf(false, true)) for (k in 1..3) {
                        val (y0, z0) = (if (inner) hole else round)[k]
                        val (y1, z1) = (if (inner) hole else round)[(k + 1) % 4]
                        var ny = (z1 - z0); var nz = -(y1 - y0)
                        val d = sqrt(ny * ny + nz * nz); ny /= d; nz /= d
                        if (inner) { ny = -ny; nz = -nz }
                        val lit = zone + index + 0.5f
                        corner(w0, y0, z0, y0, edge(y0, z0), 0f, ny, nz, lit); corner(w0, y1, z1, y1, edge(y1, z1), 0f, ny, nz, lit)
                        corner(w1, y1, z1, y1, edge(y1, z1), 0f, ny, nz, lit); corner(w1, y0, z0, y0, edge(y0, z0), 0f, ny, nz, lit)
                        quad(inner)
                    }
                }
                for (last in booleanArrayOf(false, true)) {
                    val w = frame(if (last) begin + deep else begin)
                    val e = if (last) 1f else -1f
                    fun end(y0: Float, y1: Float, z0: Float, z1: Float) {
                        val lit = zone + index + 0.5f
                        corner(w, y0, z0, y0, edge(y0, z0), e, 0f, 0f, lit); corner(w, y1, z0, y1, edge(y1, z0), e, 0f, 0f, lit)
                        corner(w, y1, z1, y1, edge(y1, z1), e, 0f, 0f, lit); corner(w, y0, z1, y0, edge(y0, z1), e, 0f, 0f, lit)
                        quad(!last)
                    }
                    end(GROOVE, WALL, RIM, ROOF); end(-WALL, -GROOVE, RIM, ROOF); end(-GROOVE, GROOVE, ROOF - 0.045f, ROOF)
                }
            }
            }
            zone += s.zones
            // The tiles lie between the first span and the second.
            if (s === piece.spans.first()) for ((i, tile) in piece.tiles.withIndex()) { bar(tile, piece.tiles.getOrNull(i - 1), i, zone + 0.5f, v, f); zone++ }
        }
        corners = v.toFloatArray()
        faces = f.toShortArray()
    }

    /** Two rods the marble lies between, and a tie under them here and there. */
    private fun rails(frames: List<Array<V>>, begin: Float, stop: Float, at: List<Float>, zone: Float, v: ArrayList<Float>, f: ArrayList<Short>) {
        val round = 8
        fun corner(w: Array<V>, y: Float, z: Float, ny: Float, nz: Float, a: Float, along: Float = 0f) {
            val (p, t, l, u) = w
            val c = p + l * y + u * z
            // To the shader it is the side of a block, about half way up, where the lamps are.
            for (n in floatArrayOf(c.x, c.y, c.z, t.x, t.y, t.z, l.x, l.y, l.z, 0.12f, -0.02f + 0.02f * nz, along, ny, nz, zone, a - begin, stop - a)) v.add(n)
        }
        for (side in floatArrayOf(-1f, 1f)) {
            val base = v.size / FLOATS
            for ((i, w) in frames.withIndex()) for (j in 0..round) {
                val q = 2 * PI.toFloat() * j / round
                corner(w, side * ROD_AT + ROD * cos(q), ROD_LOW + ROD * sin(q), cos(q), sin(q), at[i])
            }
            for (i in 0 until frames.lastIndex) for (j in 0 until round) {
                val a = base + i * (round + 1) + j
                val b = a + round + 1
                for (n in intArrayOf(a, a + 1, b, a + 1, b + 1, b)) f.add(n.toShort())
            }
        }
        // The ties: a flat bar a little below, from rod to rod.
        val many = max(1, Math.round((stop - begin) / 0.17f))
        for (k in 0 until many) {
            val i = ((k + 0.5f) / many * frames.lastIndex).toInt().coerceIn(0, frames.lastIndex - 1)
            val w = frames[i]
            val e = 0.009f
            val (p, t, l, u) = w
            for ((ny, nz) in listOf(0f to 1f, 0f to -1f)) {
                val b = v.size / FLOATS
                for ((x, y) in listOf(-e to -ROD_AT, e to -ROD_AT, e to ROD_AT, -e to ROD_AT)) corner(arrayOf(p + t * x, t, l, u), y, ROD_LOW - 0.006f + 0.005f * nz, ny, nz, at[i])
                for (n in if (nz > 0) intArrayOf(0, 1, 2, 0, 2, 3) else intArrayOf(0, 2, 1, 0, 3, 2)) f.add((b + n).toShort())
            }
            for (x in floatArrayOf(-e, e)) {
                val b = v.size / FLOATS
                for ((y, z) in listOf(-ROD_AT to -0.011f, ROD_AT to -0.011f, ROD_AT to -0.001f, -ROD_AT to -0.001f)) corner(arrayOf(p + t * x, t, l, u), y, ROD_LOW + z, 0f, 0.2f, at[i], if (x > 0) 1f else -1f)
                for (n in if (x > 0) intArrayOf(0, 1, 2, 0, 2, 3) else intArrayOf(0, 2, 1, 0, 3, 2)) f.add((b + n).toShort())
            }
        }
    }

    /** The height of the bed of the groove at [y] across it. */
    private fun bed(y: Float): Float {
        val yc = GROOVE - CORNER
        val zc = FLOOR_BEND - sqrt((FLOOR_BEND - CORNER) * (FLOOR_BEND - CORNER) - yc * yc)
        val a = abs(y)
        val turn = yc * FLOOR_BEND / (FLOOR_BEND - CORNER)
        return if (a <= turn) FLOOR_BEND - sqrt(FLOOR_BEND * FLOOR_BEND - a * a) else zc - sqrt(max(0f, CORNER * CORNER - (a - yc) * (a - yc)))
    }

    /** The funnel, ring by ring, as thick as glassware, with a lip round the rim. */
    private fun funnel(g: Funnel, v: ArrayList<Float>, f: ArrayList<Short>) {
        val round = 72
        for (i in 0 until Funnel.RINGS) for (under in booleanArrayOf(false, true)) {
            val base = v.size / FLOATS
            val steps = 3
            for (k in 0..steps) {
                val r = g.edge(i) + (g.edge(i + 1) - g.edge(i)) * (0.02f + 0.96f * k / steps)
                val lean = Funnel.STEEP / (r * r)
                val c = 1 / sqrt(1 + lean * lean)
                for (j in 0..round) {
                    val w = 2 * PI.toFloat() * j / round
                    val out = V(cos(w), sin(w), 0f)
                    val t = V(-sin(w), cos(w), 0f)
                    val n = (V(0f, 0f, 1f) - out * lean) * c
                    val l = n.cross(t)
                    val p = g.axis + out * r + V(0f, 0f, g.side(r)) - n * (if (under) 0.030f else 0f)
                    // Bright along the edges of each ring and full between.
                    val q = if (k == 0 || k == steps) RIM - 0.004f else 0.035f
                    for (a in floatArrayOf(p.x, p.y, p.z, t.x, t.y, t.z, l.x, l.y, l.z, WALL - 0.004f, q, 0f, 0f, if (under) -1f else 1f, i + 0.5f, 9f, 9f)) v.add(a)
                }
            }
            val m = round + 1
            for (k in 0 until steps) for (j in 0 until round) {
                val a = base + k * m + j
                for (n in if (under) intArrayOf(a, a + m, a + 1, a + 1, a + m, a + m + 1) else intArrayOf(a, a + 1, a + m, a + 1, a + m + 1, a + m)) f.add(n.toShort())
            }
        }
    }

    /** The word a tile is for, in letters that stand along the way, the marble coming down on their heads. False if it has no letters to show. */
    private fun word(tile: Tile, text: String, zone: Float, v: ArrayList<Float>, f: ArrayList<Short>): Boolean {
        val type = Letters.of(text) ?: return false
        // The whole word at one size, as large as brings each part of it under its own strike.
        val parts = tile.mates.ifEmpty { listOf(tile) }
        val sizes = parts.map { Letters.of(it.word ?: "")?.width ?: 0.5f }
        var from = 0f
        val middles = sizes.map { w -> (from + w / 2).also { from += w + SPACE } }
        var tall = tile.wide / type.width
        if (parts.size > 1) {
            val mx = parts.map { it.at.x }.average().toFloat()
            val mc = middles.average().toFloat()
            tall = parts.indices.sumOf { ((parts[it].at.x - mx) * (middles[it] - mc)).toDouble() }.toFloat() / middles.sumOf { ((it - mc) * (it - mc)).toDouble() }.toFloat()
        }
        // No word much larger than the smaller ones of its line, or it would not read as one.
        val sizes2 = tile.line.mapNotNull { t -> t.word?.let { w -> Letters.of(w)?.let { t.wide / it.width } } }.sorted()
        if (sizes2.size > 2) tall = min(tall, 1.7f * sizes2[sizes2.size / 4])
        tall = min(0.30f, tall)
        val middle = parts.map { it.at.x }.average().toFloat() + (middles[parts.indexOf(tile).coerceAtLeast(0)] - middles.average().toFloat()) * tall
        val half = 0.15f * tall + 0.014f
        val left = middle - type.width * tall / 2
        fun corner(x: Float, up: Float, y: Float, n: V, a: Float, b: Float) {
            for (q in floatArrayOf(left + x * tall, y, tile.at.z - (1 - up) * tall, 1f, 0f, 0f, 0f, 1f, 0f, a, b, n.x, n.y, n.z, zone, 9f, 9f)) v.add(q)
        }
        fun quad(both: Boolean) {
            val base = v.size / FLOATS - 4
            for (k in intArrayOf(0, 1, 2, 0, 2, 3)) f.add((base + k).toShort())
            if (both) for (k in intArrayOf(0, 2, 1, 0, 3, 2)) f.add((base + k).toShort())
        }
        for (face in type.faces) {
            // Low edge from x0 to x1, high edge from x2 to x3.
            val (x0, x1, y0, x2, x3, y1) = face
            corner(x0, y0, -half, V(0f, -1f, 0f), 0.118f, 0.0f); corner(x1, y0, -half, V(0f, -1f, 0f), 0.118f, 0.0f)
            corner(x3, y1, -half, V(0f, -1f, 0f), 0.118f, 0.0f); corner(x2, y1, -half, V(0f, -1f, 0f), 0.118f, 0.0f)
            quad(false)
            corner(x1, y0, half, V(0f, 1f, 0f), 0.118f, 0.0f); corner(x0, y0, half, V(0f, 1f, 0f), 0.118f, 0.0f)
            corner(x2, y1, half, V(0f, 1f, 0f), 0.118f, 0.0f); corner(x3, y1, half, V(0f, 1f, 0f), 0.118f, 0.0f)
            quad(false)
        }
        for ((i, e) in type.edges.withIndex()) {
            val m = type.ends[i]
            // Round a curve the sides are shaded as one surface; at a corner each is flat.
            fun side(x: Float, y: Float): V { val d = sqrt(x * x + y * y); return if (d < 1.06f) V(x / d, 0f, y / d) else V(e[4], 0f, e[5]) }
            val a = side(m[0], m[1])
            val b = side(m[2], m[3])
            corner(e[0], e[1], -half, a, 0.24f, 0f); corner(e[2], e[3], -half, b, 0.24f, 0f)
            corner(e[2], e[3], half, b, 0.24f, 0f); corner(e[0], e[1], half, a, 0.24f, 0f)
            quad(true)
            // The frame: an even black line round each face, as on the blocks.
            val w = 0.040f
            for (front in floatArrayOf(-1f, 1f)) {
                val y = front * (half + 0.0015f)
                val n = V(0f, front, 0f)
                corner(e[0], e[1], y, n, WALL, RIM); corner(e[2], e[3], y, n, WALL, RIM)
                corner(e[2] - m[2] * w, e[3] - m[3] * w, y, n, WALL, RIM); corner(e[0] - m[0] * w, e[1] - m[1] * w, y, n, WALL, RIM)
                quad(true)
            }
        }
        return true
    }

    private operator fun FloatArray.component6() = this[5]

    /** A drum, its skin turned so that the marble goes off it the way it does. */
    private fun block(tile: Tile, up: V, zone: Float, v: ArrayList<Float>, f: ArrayList<Short>) {
        val a = (tile.on - up * tile.on.dot(up)).unit()
        val l = up.cross(a)
        val round = 32
        // Out from the middle of the skin to its hoop, down the shell, and in again underneath: distance, height, and whether it is an edge.
        val line = listOf(Triple(0.001f, 0f, false), Triple(0.115f, 0f, false), Triple(0.130f, 0f, true), Triple(0.130f, -0.012f, true), Triple(0.130f, -0.125f, false), Triple(0.130f, -0.140f, true), Triple(0.001f, -0.140f, false))
        for (i in 0 until line.size - 1) {
            val (r0, z0, e0) = line[i]
            val (r1, z1, e1) = line[i + 1]
            val d = sqrt((r1 - r0) * (r1 - r0) + (z1 - z0) * (z1 - z0))
            val base = v.size / FLOATS
            for (j in 0..round) {
                val w = 2 * PI.toFloat() * j / round
                val n = V(cos(w) * (z0 - z1) / d, sin(w) * (z0 - z1) / d, (r1 - r0) / d)
                for ((r, z, e) in listOf(Triple(r0, z0, e0), Triple(r1, z1, e1))) {
                    val p = tile.at + a * (r * cos(w)) + l * (r * sin(w)) + up * z
                    for (q in floatArrayOf(p.x, p.y, p.z, a.x, a.y, a.z, l.x, l.y, l.z, if (e) WALL else 0.118f, if (e) RIM else 0f, n.x * 0.02f, n.y, n.z, zone, 9f, 9f)) v.add(q)
                }
            }
            for (j in 0 until round) { val b = base + j * 2; for (n in intArrayOf(b, b + 1, b + 2, b + 2, b + 1, b + 3)) f.add(n.toShort()) }
        }
    }

    /**
     * What the marble comes down on: the word there, a drum, or else a key of a piano. The keys lie side by side all the way from the one [before], down the stair the
     * marble makes; only those it strikes light up and go down.
     */
    private fun bar(tile: Tile, before: Tile?, index: Int, zone: Float, v: ArrayList<Float>, f: ArrayList<Short>) {
        if (tile.word != null && word(tile, tile.word, zone, v, f)) return
        if (tile.face != null) { block(tile, tile.face, zone, v, f); return }
        if (tile.pad != null) { pad(tile.at, tile.pad, zone, v, f); return }
        key(tile.at, KEY, false, zone, true, v, f)
        // A few to lead in, before the first.
        val from = before?.takeIf { it.word == null && it.face == null }?.at ?: (tile.at + V(-2.6f * 2 * KEY, 0f, 0.05f))
        val way = tile.at - from
        val many = max(1, Math.round(way.x / (2 * KEY + 0.004f)))
        for (k in 1 until many) key(from + way * (k / many.toFloat()) + V(0f, 0f, -0.004f), way.x / many / 2 - 0.002f, false, zone, false, v, f)
        // Black keys over the joints, in twos and threes.
        for (k in 1..many) if ((k + index * 3) % 7 !in NO_BLACK) key(from + way * ((k - 0.5f) / many) + V(0f, 0.075f, 0.016f), 0.013f, true, zone, false, v, f)
    }

    /** A plain block with its edges taken off, lit as the track is. */
    private fun pad(at: V, size: FloatArray, zone: Float, v: ArrayList<Float>, f: ArrayList<Short>) {
        val (before, after, wide, thick) = size
        val x0 = at.x - before; val x1 = at.x + after
        val y0 = at.y - wide; val y1 = at.y + wide
        val z1 = at.z; val z0 = at.z - thick
        val e = 0.007f
        val top = WALL to RIM
        val foot = WALL to UNDERSIDE
        val mid = 0.118f to 0f
        fun face(n: V, q: List<Pair<Float, Float>>, vararg c: V) {
            val base = v.size / FLOATS
            for ((i, p) in c.withIndex()) for (a in floatArrayOf(p.x, p.y, p.z, 1f, 0f, 0f, 0f, 1f, 0f, q[i].first, q[i].second, n.x, n.y, n.z, zone, 9f, 9f)) v.add(a)
            for (k in intArrayOf(0, 1, 2, 0, 2, 3)) f.add((base + k).toShort())
        }
        val up = V(0f, 0f, 1f)
        val i = 0.030f
        val a = x0 + e; val b = x1 - e; val c = y0 + e; val d = y1 - e
        face(up, List(4) { mid }, V(a + i, c + i, z1), V(b - i, c + i, z1), V(b - i, d - i, z1), V(a + i, d - i, z1))
        val rim = listOf(top, top, mid, mid)
        face(up, rim, V(a, c, z1), V(b, c, z1), V(b - i, c + i, z1), V(a + i, c + i, z1))
        face(up, rim, V(b, c, z1), V(b, d, z1), V(b - i, d - i, z1), V(b - i, c + i, z1))
        face(up, rim, V(b, d, z1), V(a, d, z1), V(a + i, d - i, z1), V(b - i, d - i, z1))
        face(up, rim, V(a, d, z1), V(a, c, z1), V(a + i, c + i, z1), V(a + i, d - i, z1))
        val s = 0.7071f
        val bevel = List(4) { top }
        face(V(0f, -s, s), bevel, V(x0, y0, z1 - e), V(x1, y0, z1 - e), V(b, c, z1), V(a, c, z1))
        face(V(s, 0f, s), bevel, V(x1, y0, z1 - e), V(x1, y1, z1 - e), V(b, d, z1), V(b, c, z1))
        face(V(0f, s, s), bevel, V(x1, y1, z1 - e), V(x0, y1, z1 - e), V(a, d, z1), V(b, d, z1))
        face(V(-s, 0f, s), bevel, V(x0, y1, z1 - e), V(x0, y0, z1 - e), V(a, c, z1), V(a, d, z1))
        val side = listOf(foot, foot, top, top)
        face(V(0f, -1f, 0f), side, V(x0, y0, z0), V(x1, y0, z0), V(x1, y0, z1 - e), V(x0, y0, z1 - e))
        face(V(1f, 0f, 0f), side, V(x1, y0, z0), V(x1, y1, z0), V(x1, y1, z1 - e), V(x1, y0, z1 - e))
        face(V(0f, 1f, 0f), side, V(x1, y1, z0), V(x0, y1, z0), V(x0, y1, z1 - e), V(x1, y1, z1 - e))
        face(V(-1f, 0f, 0f), side, V(x0, y1, z0), V(x0, y0, z0), V(x0, y0, z1 - e), V(x0, y1, z1 - e))
        face(V(0f, 0f, -1f), List(4) { foot }, V(x0, y1, z0), V(x1, y1, z0), V(x1, y0, z0), V(x0, y0, z0))
    }

    private fun key(at: V, half: Float, black: Boolean, zone: Float, struck: Boolean, v: ArrayList<Float>, f: ArrayList<Short>) {
        val x0 = at.x - half
        val x1 = at.x + half
        val y0 = at.y - if (black) 0.060f else 0.165f
        val y1 = at.y + if (black) 0.075f else 0.165f
        val z1 = at.z
        val z0 = z1 - if (black) 0.030f else 0.050f
        val e = 0.0045f
        // The shader knows a key by where it says it is in the section: half way in for a white one, less for a black; and by its ends whether it is ever struck.
        val q = if (black) 0.030f else 0.050f
        val mark = if (struck) 9f else 8f
        fun face(n: V, vararg c: V) {
            val base = v.size / FLOATS
            for (p in c) for (a in floatArrayOf(p.x, p.y, p.z, 1f, 0f, 0f, 0f, 1f, 0f, q, (p.z - z1), n.x, n.y, n.z, zone, mark, mark)) v.add(a)
            for (k in intArrayOf(0, 1, 2, 0, 2, 3)) f.add((base + k).toShort())
        }
        val up = V(0f, 0f, 1f)
        // The top, its edges taken off, and the sides.
        face(up, V(x0 + e, y0 + e, z1), V(x1 - e, y0 + e, z1), V(x1 - e, y1 - e, z1), V(x0 + e, y1 - e, z1))
        val c = 0.7071f
        face(V(0f, -c, c), V(x0, y0, z1 - e), V(x1, y0, z1 - e), V(x1 - e, y0 + e, z1), V(x0 + e, y0 + e, z1))
        face(V(0f, c, c), V(x1, y1, z1 - e), V(x0, y1, z1 - e), V(x0 + e, y1 - e, z1), V(x1 - e, y1 - e, z1))
        face(V(c, 0f, c), V(x1, y0, z1 - e), V(x1, y1, z1 - e), V(x1 - e, y1 - e, z1), V(x1 - e, y0 + e, z1))
        face(V(-c, 0f, c), V(x0, y1, z1 - e), V(x0, y0, z1 - e), V(x0 + e, y0 + e, z1), V(x0 + e, y1 - e, z1))
        face(V(0f, -1f, 0f), V(x0, y0, z0), V(x1, y0, z0), V(x1, y0, z1 - e), V(x0, y0, z1 - e))
        face(V(0f, 1f, 0f), V(x1, y1, z0), V(x0, y1, z0), V(x0, y1, z1 - e), V(x1, y1, z1 - e))
        face(V(1f, 0f, 0f), V(x1, y0, z0), V(x1, y1, z0), V(x1, y1, z1 - e), V(x1, y0, z1 - e))
        face(V(-1f, 0f, 0f), V(x0, y1, z0), V(x0, y0, z0), V(x0, y0, z1 - e), V(x0, y1, z1 - e))
    }

    companion object {
        const val FLOATS = 17

        /** The rods: how thick, how far from the middle, and how low, for a marble that rests on both to be where it is on a block. */
        private const val ROD = 0.0125f
        private const val ROD_AT = 0.040f
        private val ROD_LOW = MARBLE - sqrt((MARBLE + ROD) * (MARBLE + ROD) - ROD_AT * ROD_AT)

        /** Half the width of a white key, and the joints of an octave that have no black one. */
        private const val KEY = 0.036f
        private val NO_BLACK = setOf(2, 6)

        /** The room between two letters, for capitals 1 high. */
        private const val SPACE = 0.10f
        private const val ROOF = 0.28f
    }
}
