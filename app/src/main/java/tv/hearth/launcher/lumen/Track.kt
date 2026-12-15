package tv.hearth.launcher.lumen

import kotlin.math.PI
import kotlin.math.asin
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
internal class Span(way: Way, mirror: Boolean) {
    val step: Float
    val length: Float
    val p: Array<V>
    val t: Array<V>
    val l: Array<V>
    val u: Array<V>
    val zones: Int

    init {
        val o = FloatArray(4)
        val n = 600
        val arc = FloatArray(n + 1)
        val side = if (mirror) -1f else 1f
        fun at(x: Float): V { way(x, o); return V(o[0], o[1] * side, o[2]) }
        var last = at(0f)
        for (i in 1..n) { val q = at(i.toFloat() / n); arc[i] = arc[i - 1] + (q - last).length; last = q }
        length = arc[n]
        zones = max(1, Math.round(length / ZONE_LENGTH))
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

/** A kind of piece. [turns] is how far it turns, in degrees to the left; [mirrored] pieces turn the other way. */
internal class Piece(val name: String, val mirrored: Boolean, ways: List<Way>, degrees: Float) {
    val spans = ways.map { Span(it, mirrored) }
    val turn = Math.toRadians((if (mirrored) -degrees else degrees).toDouble()).toFloat()
    val end: V = spans.last().p.last()
    val zones = spans.sumOf { it.zones }
    val length = spans.sumOf { it.length.toDouble() }.toFloat()

    /** Points along it about 8 cm apart, to see what it would run into. */
    val rough: List<V> = spans.flatMap { s -> val k = max(1, (0.08f / s.step).toInt()); s.p.indices.filter { it % k == 0 || it == s.p.lastIndex }.map { s.p[it] } }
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
            val k = max(5, (s.length / 0.022f).toInt())
            val at = listOf(0f, bevel) + (1 until k).map { bevel + (s.length - 2 * bevel) * it / k } + listOf(s.length - bevel, s.length)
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
                    for (n in floatArrayOf(w.x, w.y, w.z, t.x, t.y, t.z, l.x, l.y, l.z, y, z, tilt, c[2], c[3], zone + a / s.length * s.zones)) v.add(n)
                }
            }
            for (i in 0 until at.lastIndex) for (j in 0 until m) {
                val a = base + i * m + j
                val b = base + i * m + (j + 1) % m
                for (n in intArrayOf(a, b, a + m, b, b + m, a + m)) f.add(n.toShort())
            }
            zone += s.zones
        }
        corners = v.toFloatArray()
        faces = f.toShortArray()
    }

    companion object { const val FLOATS = 15 }
}
