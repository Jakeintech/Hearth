package tv.hearth.launcher.now

import kotlin.math.roundToInt

/** Where the marble is at one moment of a sung song, worked out from the words alone. */
internal class Pose(
    /** Distance along the pads, in pads: 3.5 is halfway from the fourth pad to the fifth. */
    val along: Float,
    /** Height above the pads, in pad units. */
    val height: Float,
    /** The pad it has landed on most recently (changes the instant it lands). */
    val landed: Int,
    /** True while rolling through a rest rather than hopping between words. */
    val gliding: Boolean,
    /** How big the landing was, 0 to 1: bigger for longer words. */
    val weight: Float,
)

/**
 * The marble's whole run, laid out from the lyrics. Each sung word is a pad and the marble lands on it at the
 * word's start, having left the last word's pad exactly one word earlier, so the flight takes as long as the
 * word before it. A long gap (a held note, a rest, an instrumental) is not one huge jump: it is a run of
 * small pads the marble rolls across, one every [GLIDE_PAD_MILLIS], landing on the next word on time.
 * Everything is a function of the playback position, so seeking and pausing cannot lose its place.
 */
internal class WordTrack private constructor(
    private val starts: LongArray,
    private val lengths: IntArray,
    private val base: IntArray,
) {
    val words: Int get() = starts.size

    fun pose(position: Long, playing: Boolean = true, loudness: Float = 0.6f): Pose {
        if (starts.isEmpty() || position < starts[0]) return Pose(0f, 0.02f, 0, false, 0f)
        var k = starts.size - 1
        var low = 0
        var high = starts.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (starts[mid] <= position) { k = mid; low = mid + 1 } else high = mid - 1
        }
        if (k >= starts.size - 1) return Pose(base[starts.size - 1].toFloat(), 0.02f, base[starts.size - 1], false, 0f)
        val span = (starts[k + 1] - starts[k]).coerceAtLeast(1L)
        val u = ((position - starts[k]).toFloat() / span).coerceIn(0f, 1f)
        val pads = base[k + 1] - base[k]
        if (!playing) return Pose(base[k] + (pads * u).roundToInt().toFloat(), 0.02f, base[k], false, 0f)
        val loud = 0.65f + 0.7f * loudness
        if (pads > 1) {
            // Rolling through a rest: even pace, a hair of bob on each small pad.
            val x = pads * u
            val j = x.toInt().coerceAtMost(pads - 1)
            val local = x - j
            return Pose(base[k] + x, 0.05f + 0.16f * 4f * local * (1f - local) * loud * 0.4f, base[k] + j, true, 0.15f)
        }
        val reach = heightFor(span, lengths[k]) * loud
        return Pose(base[k] + smooth(u), reach * 4f * u * (1f - u), base[k], false, (lengths[k] / 9f).coerceIn(0.2f, 1f))
    }

    /** True for the pads laid across a rest: they are drawn as a narrow metal rail, not a glass slab. */
    fun isRest(pad: Int): Boolean {
        if (pad <= 0) return false
        var k = base.lastIndex
        while (k > 0 && base[k] >= pad) k--
        return k + 1 < base.size && pad > base[k] && pad < base[k + 1]
    }

    private fun smooth(u: Float) = u * u * (3f - 2f * u)

    companion object {
        const val GLIDE_PAD_MILLIS = 380f
        private const val REST_MILLIS = 800L

        /** Hop height in pad units from how long the flight lasts: short words skip, long ones leap. */
        fun heightFor(spanMillis: Long, wordLength: Int): Float {
            val byTime = when {
                spanMillis < 150 -> 0.2f
                spanMillis < 300 -> 0.2f + (spanMillis - 150) / 150f * 0.25f
                spanMillis < 600 -> 0.45f + (spanMillis - 300) / 300f * 0.4f
                else -> 0.85f + ((spanMillis - 600) / 600f).coerceAtMost(1f) * 0.3f
            }
            return (byTime + 0.012f * wordLength.coerceAtMost(10)).coerceAtMost(1.3f)
        }

        fun of(lines: List<Lyric>): WordTrack {
            val starts = ArrayList<Long>()
            val lengths = ArrayList<Int>()
            lines.forEachIndexed { i, line ->
                val words = line.text.split(' ').filter { it.isNotBlank() }
                if (words.isEmpty()) return@forEachIndexed
                val at = wordStarts(words, line.atMillis, lines.getOrNull(i + 1)?.atMillis)
                at.forEachIndexed { n, t ->
                    starts.add(t)
                    lengths.add(words[n].length)
                }
            }
            if (starts.isEmpty()) return WordTrack(LongArray(0), IntArray(0), IntArray(0))
            // A last pad a moment after the final word, so the final word has somewhere to go.
            starts.add(starts.last() + 900)
            lengths.add(0)
            val base = IntArray(starts.size)
            for (k in 1 until starts.size) {
                val span = starts[k] - starts[k - 1]
                base[k] = base[k - 1] + if (span > REST_MILLIS) (span / GLIDE_PAD_MILLIS).roundToInt().coerceIn(2, 8) else 1
            }
            return WordTrack(starts.toLongArray(), lengths.toIntArray(), base)
        }
    }
}

/** For tests and the preview: how far apart in time the nearest two landings are. */
internal fun WordTrack.isEmpty() = words == 0
