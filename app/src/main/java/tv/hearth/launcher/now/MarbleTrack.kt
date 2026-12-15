package tv.hearth.launcher.now

import kotlin.math.roundToInt

/** Where the marble is in its run at one moment of a sung song: on its way from [pad] to the next. */
internal class Pose(
    /** The pad it last landed on (changes the instant it lands on the next). */
    val pad: Int,
    /** How far through the flight to the next pad: 0 just landed, 1 landing. */
    val u: Float,
    /** How long that flight lasts, in seconds. */
    val seconds: Float,
    /** True while rolling down a rail through a rest rather than dropping between words. */
    val gliding: Boolean,
    /** How big the landing on [pad] was, 0 to 1: bigger for longer words. */
    val weight: Float,
)

/**
 * The marble's whole run, laid out from the lyrics. Each sung word is a pad and the marble lands on it at the
 * word's start; the drop to the next pad lasts exactly as long as the gap between the two words. A long gap
 * (a held note, a rest, an instrumental) is not one huge fall: it is a run of small rail pads the marble rolls
 * down, one every [GLIDE_PAD_MILLIS], landing on the next word on time. Everything is a function of the
 * playback position, so seeking and pausing cannot lose its place.
 */
internal class WordTrack private constructor(
    /** When each pad is landed on, in milliseconds of the song. */
    val landAt: LongArray,
    private val rest: BooleanArray,
    private val weights: FloatArray,
) {
    val pads: Int get() = landAt.size

    fun isEmpty() = landAt.isEmpty()

    /** True for the small pads laid across a rest: they are drawn as a metal rail, not a glass key. */
    fun isRest(pad: Int) = pad in rest.indices && rest[pad]

    fun weight(pad: Int) = weights.getOrElse(pad) { 0f }

    /** Seconds from landing on [pad] to landing on the next. */
    fun seconds(pad: Int): Float = if (pad + 1 in landAt.indices && pad >= 0) (landAt[pad + 1] - landAt[pad]) / 1000f else 0.5f

    fun pose(position: Long, playing: Boolean = true): Pose {
        if (isEmpty()) return Pose(0, 0f, 0.5f, false, 0f)
        if (position < landAt[0]) return Pose(0, 0f, seconds(0), false, 0f)
        var low = 0
        var high = landAt.lastIndex
        while (low < high) {
            val mid = (low + high + 1) ushr 1
            if (landAt[mid] <= position) low = mid else high = mid - 1
        }
        val j = low
        if (j >= landAt.lastIndex) return Pose(j, 0f, 0.5f, false, 0f)
        val span = (landAt[j + 1] - landAt[j]).coerceAtLeast(1L)
        // Paused, it waits on its pad rather than hanging in the air.
        val u = if (playing) ((position - landAt[j]).toFloat() / span).coerceIn(0f, 1f) else 0f
        return Pose(j, u, span / 1000f, rest[j] || rest[j + 1], weights[j])
    }

    companion object {
        const val GLIDE_PAD_MILLIS = 380f
        private const val REST_MILLIS = 800L

        fun of(lines: List<Lyric>): WordTrack {
            val starts = ArrayList<Long>()
            val lengths = ArrayList<Int>()
            lines.forEachIndexed { i, line ->
                val words = line.text.split(' ').filter { it.isNotBlank() }
                if (words.isEmpty()) return@forEachIndexed
                wordStarts(words, line.atMillis, lines.getOrNull(i + 1)?.atMillis).forEachIndexed { n, t ->
                    starts.add(t)
                    lengths.add(words[n].length)
                }
            }
            if (starts.isEmpty()) return WordTrack(LongArray(0), BooleanArray(0), FloatArray(0))
            val at = ArrayList<Long>()
            val rests = ArrayList<Boolean>()
            val weights = ArrayList<Float>()
            starts.forEachIndexed { k, t ->
                at.add(t); rests.add(false); weights.add((lengths[k] / 9f).coerceIn(0.2f, 1f))
                val next = starts.getOrNull(k + 1)
                if (next != null && next - t > REST_MILLIS) {
                    val n = ((next - t) / GLIDE_PAD_MILLIS).roundToInt().coerceIn(2, 8)
                    for (m in 1 until n) {
                        at.add(t + (next - t) * m / n); rests.add(true); weights.add(0.15f)
                    }
                }
            }
            // A last pad a moment after the final word, so the final word has somewhere to go.
            at.add(starts.last() + 900); rests.add(false); weights.add(0f)
            return WordTrack(at.toLongArray(), rests.toBooleanArray(), weights.toFloatArray())
        }
    }
}
