package tv.hearth.launcher.lumen

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Something off a pinball table, beside the track or over it. [at] is its foot, [along], [left] and [up] how it stands, [zone] the light zone of its piece
 * it belongs to: when that is struck, so is this.
 */
internal class Part3(val kind: Kind, val at: V, val along: V, val left: V, val up: V, val zone: Int) {
    enum class Kind {
        /** A mushroom that swells when it is struck. */
        Bumper,
        /** A paddle wheel over the track, set turning by whatever goes under it. */
        Wheel,
        /** A bat under the end of a ramp, which throws the marble off. */
        Flipper,
        /** A ring to fly through. */
        Hoop,
        /** A bass drum on its side by the track, that beats with the kick. */
        Drum,
        /** A cymbal on a stand, for the claps and snares. */
        Cymbal,
        /** Tubes hung in a frame, for the tune. */
        Chimes,
    }

    /** Puts it in the world for a piece standing at [p], [age] seconds after it was struck, or before that if negative; as columns into [o]. */
    fun place(p: Placed, age: Float, o: FloatArray) {
        var a = p.turn(along)
        val l = p.turn(left)
        var u = p.turn(up)
        var wide = 1f
        var tall = 1f
        if (age >= 0) when (kind) {
            Kind.Drum -> { val k = exp(-age / 0.10f); wide = 1 + 0.16f * k; tall = wide }
            Kind.Cymbal, Kind.Chimes -> {
                // It rocks from side to side, and comes to rest.
                val turn = if (kind == Kind.Cymbal) 0.16f * exp(-age / 0.35f) * sin(age * 24f) else 0.30f * exp(-age / 0.55f) * sin(age * 13f)
                val c = cos(turn)
                val s = sin(turn)
                return write(p, a, l * c + u * s, u * c - l * s, o)
            }
            Kind.Bumper -> { val k = exp(-age / 0.09f); wide = 1 + 0.30f * k; tall = 1 - 0.18f * k }
            Kind.Hoop -> wide = 1 + 0.16f * exp(-age / 0.20f)
            Kind.Wheel, Kind.Flipper -> {
                val turn = if (kind == Kind.Wheel) -15f * (1 - exp(-age / 1.1f)) else 0.95f * (if (age < 0.06f) age / 0.06f else exp(-(age - 0.06f) / 0.16f))
                val c = cos(turn)
                val s = sin(turn)
                val b = a * c + u * s
                u = u * c - a * s
                a = b
            }
        }
        val flat = if (kind == Kind.Hoop) 1f else wide
        write(p, a * flat, l * wide, u * (if (kind == Kind.Hoop) wide else tall), o)
    }

    private fun write(p: Placed, a: V, l: V, u: V, o: FloatArray) {
        for ((i, v) in arrayOf(a, l, u, p.place(at)).withIndex()) { o[i * 4] = v.x; o[i * 4 + 1] = v.y; o[i * 4 + 2] = v.z; o[i * 4 + 3] = if (i == 3) 1f else 0f }
    }

    companion object {
        /** The shape of each kind, standing at nought and facing along x; the corners as [Body]'s. */
        fun shape(kind: Kind): Pair<FloatArray, ShortArray> {
            val v = ArrayList<Float>()
            val f = ArrayList<Short>()
            fun corner(p: V, n: V, a: Float, b: Float) { for (q in floatArrayOf(p.x, p.y, p.z, 1f, 0f, 0f, 0f, 1f, 0f, a, b, n.x * 0.02f, n.y, n.z, 0.5f, 9f, 9f)) v.add(q) }
            /** A shape turned round the upright: [line] is distance from the middle, height, and how bright an edge it is. */
            fun lathe(line: List<Triple<Float, Float, Boolean>>, round: Int) {
                for (i in 0 until line.size - 1) {
                    val (r0, z0, e0) = line[i]
                    val (r1, z1, e1) = line[i + 1]
                    val d = sqrt((r1 - r0) * (r1 - r0) + (z1 - z0) * (z1 - z0)).coerceAtLeast(1e-5f)
                    val base = v.size / Body.FLOATS
                    for (j in 0..round) {
                        val w = 2 * PI.toFloat() * j / round
                        val n = V(cos(w) * (z1 - z0) / d, sin(w) * (z1 - z0) / d, -(r1 - r0) / d)
                        corner(V(r0 * cos(w), r0 * sin(w), z0), n, if (e0) WALL else 0.112f, if (e0) RIM else 0f)
                        corner(V(r1 * cos(w), r1 * sin(w), z1), n, if (e1) WALL else 0.112f, if (e1) RIM else 0f)
                    }
                    for (j in 0 until round) { val a = base + j * 2; for (n in intArrayOf(a, a + 2, a + 1, a + 1, a + 2, a + 3)) f.add(n.toShort()) }
                }
            }
            fun box(x0: Float, x1: Float, y: Float, z0: Float, z1: Float) {
                fun face(n: V, vararg c: V) {
                    val b = v.size / Body.FLOATS
                    for ((i, p) in c.withIndex()) corner(p, n, if (i % 2 == 0) WALL else 0.118f, if (i < 2) RIM else 0.02f)
                    for (k in intArrayOf(0, 1, 2, 0, 2, 3)) f.add((b + k).toShort())
                }
                face(V(0f, 0f, 1f), V(x0, -y, z1), V(x1, -y, z1), V(x1, y, z1), V(x0, y, z1))
                face(V(0f, 0f, -1f), V(x0, y, z0), V(x1, y, z0), V(x1, -y, z0), V(x0, -y, z0))
                face(V(1f, 0f, 0f), V(x1, -y, z0), V(x1, y, z0), V(x1, y, z1), V(x1, -y, z1))
                face(V(-1f, 0f, 0f), V(x0, y, z0), V(x0, -y, z0), V(x0, -y, z1), V(x0, y, z1))
                face(V(0f, 1f, 0f), V(x1, y, z0), V(x0, y, z0), V(x0, y, z1), V(x1, y, z1))
                face(V(0f, -1f, 0f), V(x0, -y, z0), V(x1, -y, z0), V(x1, -y, z1), V(x0, -y, z1))
            }
            when (kind) {
                Kind.Bumper -> lathe(listOf(Triple(0.062f, -0.12f, false), Triple(0.062f, 0.030f, false), Triple(0.100f, 0.052f, true), Triple(0.104f, 0.072f, true), Triple(0.085f, 0.098f, false), Triple(0.045f, 0.112f, false), Triple(0.001f, 0.116f, false)), 20)
                Kind.Wheel -> {
                    // Eight paddles on a hub, between two hoops.
                    for (i in 0 until 8) {
                        val w = 2 * PI.toFloat() * i / 8
                        val from = v.size
                        box(-0.006f, 0.006f, 0.052f, 0.028f, 0.138f)
                        val c = cos(w)
                        val k = sin(w)
                        for (q in from until v.size step Body.FLOATS) {
                            val (x, z) = v[q] to v[q + 2]
                            v[q] = x * c + z * k; v[q + 2] = z * c - x * k
                            val (n, m) = v[q + 11] / 0.02f to v[q + 13]
                            v[q + 11] = n * c + m * k; v[q + 13] = m * c - n * k
                        }
                    }
                    val round = 16
                    for (i in 0 until round) {
                        val a = 2 * PI.toFloat() * i / round
                        val b = 2 * PI.toFloat() * (i + 1) / round
                        for (side in floatArrayOf(-1f, 1f)) for (face in floatArrayOf(-1f, 1f)) {
                            val at = v.size / Body.FLOATS
                            for ((w, r) in listOf(a to 0.085f, b to 0.085f, b to 0.104f, a to 0.104f)) corner(V(r * sin(w), side * 0.054f, r * cos(w)), V(0f, face, 0f), 0.118f, 0f)
                            for (n in if (face > 0) intArrayOf(0, 1, 2, 0, 2, 3) else intArrayOf(0, 2, 1, 0, 3, 2)) f.add((at + n).toShort())
                            for (n in if (face > 0) intArrayOf(0, 2, 1, 0, 3, 2) else intArrayOf(0, 1, 2, 0, 2, 3)) f.add((at + n).toShort())
                        }
                    }
                }
                Kind.Cymbal -> {
                    lathe(listOf(Triple(0.009f, -0.12f, false), Triple(0.009f, 0.27f, false)), 6)
                    lathe(listOf(Triple(0.002f, 0.262f, false), Triple(0.135f, 0.268f, true), Triple(0.135f, 0.274f, true), Triple(0.040f, 0.288f, false), Triple(0.030f, 0.302f, false), Triple(0.001f, 0.306f, false)), 20)
                }
                Kind.Drum -> {
                    lathe(listOf(Triple(0.001f, -0.075f, false), Triple(0.128f, -0.075f, false), Triple(0.140f, -0.075f, true), Triple(0.140f, 0.075f, true), Triple(0.128f, 0.075f, false), Triple(0.001f, 0.075f, false)), 20)
                    // Laid on its side, the skins to left and right.
                    for (q in v.indices step Body.FLOATS) {
                        val (y, z) = v[q + 1] to v[q + 2]
                        v[q + 1] = z; v[q + 2] = -y
                        val (n, m) = v[q + 12] to v[q + 13]
                        v[q + 12] = m; v[q + 13] = -n
                    }
                }
                Kind.Chimes -> {
                    box(-0.17f, 0.17f, 0.012f, -0.010f, 0.010f)
                    for (i in 0 until 6) { val x = -0.14f + 0.056f * i; box(x - 0.014f, x + 0.014f, 0.014f, -0.13f - 0.026f * i, -0.022f) }
                }
                Kind.Flipper -> box(-0.20f, 0.012f, 0.055f, -0.030f, 0f)
                Kind.Hoop -> {
                    val around = 28
                    val tube = 6
                    for (i in 0..around) for (j in 0..tube) {
                        val w = 2 * PI.toFloat() * i / around
                        val q = 2 * PI.toFloat() * j / tube
                        val n = V(sin(q), cos(w) * cos(q), sin(w) * cos(q))
                        corner(V(0f, 0.155f * cos(w), 0.155f * sin(w)) + n * 0.016f, n, WALL, RIM)
                    }
                    for (i in 0 until around) for (j in 0 until tube) { val a = i * (tube + 1) + j; val b = a + tube + 1; for (n in intArrayOf(a, b, a + 1, a + 1, b, b + 1)) f.add(n.toShort()) }
                }
            }
            return v.toFloatArray() to f.toShortArray()
        }
    }
}
