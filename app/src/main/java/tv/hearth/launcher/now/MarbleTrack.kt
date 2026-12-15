package tv.hearth.launcher.now

/**
 * The sung words of a song, as the moments the marble should land: one per word, at the word's start, with a weight
 * for how big the landing is (longer words land harder). It says nothing about the time between words: there the
 * marble follows the beat it hears, so an intro, an instrumental or a held note still moves.
 */
internal class WordTrack private constructor(
    /** When each word starts, in milliseconds of the song. */
    val landAt: LongArray,
    private val weights: FloatArray,
    /** The sung word at each landing, as written in the lyrics (punctuation stripped). */
    val texts: Array<String>,
) {
    val words: Int get() = landAt.size

    fun isEmpty() = landAt.isEmpty()

    fun weight(word: Int) = weights.getOrElse(word) { 0.4f }

    /** The first word that starts after [position]; [words] when there is none. */
    fun firstAfter(position: Long): Int {
        var low = 0
        var high = landAt.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (landAt[mid] <= position) low = mid + 1 else high = mid
        }
        return low
    }

    companion object {
        fun of(lines: List<Lyric>): WordTrack {
            val starts = ArrayList<Long>()
            val weights = ArrayList<Float>()
            val texts = ArrayList<String>()
            lines.forEachIndexed { i, line ->
                val words = line.text.split(' ').filter { it.isNotBlank() }
                if (words.isEmpty()) return@forEachIndexed
                wordStarts(words, line.atMillis, lines.getOrNull(i + 1)?.atMillis).forEachIndexed { n, t ->
                    starts.add(t)
                    weights.add((words[n].length / 9f).coerceIn(0.2f, 1f))
                    texts.add(words[n].trim(',', '.', '!', '?', ';', ':', '"', '(', ')'))
                }
            }
            return WordTrack(starts.toLongArray(), weights.toFloatArray(), texts.toTypedArray())
        }
    }
}
