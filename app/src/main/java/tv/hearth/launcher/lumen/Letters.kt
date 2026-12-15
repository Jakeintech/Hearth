package tv.hearth.launcher.lumen

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * A word as flat shapes to build letters from, the height of a capital being 1: [faces] fill it, each a strip with level edges (the low one from x0 to
 * x1 at y0, the high one from x2 to x3 at y1), and [edges] go round it, each from one point to the next with the way it faces.
 */
internal class Letters(outlines: List<FloatArray>) {
    val faces = ArrayList<FloatArray>()
    val edges = ArrayList<FloatArray>()
    val width: Float

    init {
        var left = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        for (o in outlines) for (i in o.indices step 2) { left = minOf(left, o[i]); right = max(right, o[i]) }
        width = max(0.2f, right - left)
        class Side(val x0: Float, val y0: Float, val x1: Float, val y1: Float)
        val sides = ArrayList<Side>()
        for (o in outlines) {
            val n = o.size / 2
            for (i in 0 until n) {
                val j = (i + 1) % n
                val s = Side(o[2 * i] - left, o[2 * i + 1], o[2 * j] - left, o[2 * j + 1])
                val long = hypot(s.x1 - s.x0, s.y1 - s.y0)
                if (long < 1e-4f) continue
                sides.add(s)
                // Which side is out is settled below, where it is known what is filled.
                edges.add(floatArrayOf(s.x0, s.y0, s.x1, s.y1, (s.y1 - s.y0) / long, -(s.x1 - s.x0) / long))
            }
        }
        // Cut into level strips at every corner; between two cuts no outline bends, so what is filled there are plain four-sided pieces.
        val cuts = sides.flatMap { listOf(it.y0, it.y1) }.sorted().fold(ArrayList<Float>()) { a, y -> if (a.isEmpty() || y - a.last() > 0.004f) a.add(y); a }
        for ((low, high) in cuts.zipWithNext()) {
            val mid = (low + high) / 2
            val across = sides.filter { (it.y0 <= mid) != (it.y1 <= mid) }.map { s ->
                fun x(y: Float) = s.x0 + (s.x1 - s.x0) * ((y - s.y0) / (s.y1 - s.y0)).coerceIn(0f, 1f)
                Triple(x(mid), floatArrayOf(x(low), x(high)), if (s.y1 > s.y0) 1 else -1)
            }.sortedBy { it.first }
            var round = 0
            for (i in 0 until across.size - 1) {
                round += across[i].third
                if (round != 0 && across[i + 1].first - across[i].first > 1e-4f)
                    faces.add(floatArrayOf(across[i].second[0], across[i + 1].second[0], low, across[i].second[1], across[i + 1].second[1], high))
            }
        }
        for (e in edges) {
            val x = (e[0] + e[2]) / 2 + e[4] * 0.01f
            val y = (e[1] + e[3]) / 2 + e[5] * 0.01f
            if (faces.any { filled(it, x, y) }) { e[4] = -e[4]; e[5] = -e[5] }
        }
    }

    private fun filled(f: FloatArray, x: Float, y: Float): Boolean {
        if (y < f[2] || y > f[5]) return false
        val k = (y - f[2]) / (f[5] - f[2])
        return x > f[0] + (f[3] - f[0]) * k && x < f[1] + (f[4] - f[1]) * k
    }

    /** How much of the plane it fills. */
    val area get() = faces.sumOf { (abs(it[1] - it[0] + it[4] - it[3]) / 2 * (it[5] - it[2])).toDouble() }.toFloat()

    companion object {
        /** Gives the outlines of a word as closed lines of x, y, capitals being 1 high. Set by whoever has a typeface. */
        @Volatile var outline: ((String) -> List<FloatArray>)? = null
        private val made = object : LinkedHashMap<String, Letters?>(64, 0.75f, true) { override fun removeEldestEntry(e: Map.Entry<String, Letters?>) = size > 80 }

        fun of(text: String): Letters? = synchronized(made) {
            val draw = outline ?: return null
            made.getOrPut(text) { runCatching { Letters(draw(text.uppercase())) }.getOrNull()?.takeIf { it.faces.isNotEmpty() && it.faces.size < 900 } }
        }
    }
}
