package tv.hearth.launcher.now

import kotlin.math.abs
import android.util.LruCache
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import org.json.JSONArray
import org.json.JSONObject

/** One line of a song, and when it starts. */
data class Lyric(val atMillis: Long, val text: String)

private val STAMP = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

/** Lines of "[mm:ss.xx] words". Tags such as "[ar:...]" are skipped; a line with several times repeats. */
fun parseLrc(text: String): List<Lyric> = text.lineSequence().flatMap { raw ->
    val stamps = STAMP.findAll(raw).toList()
    val words = raw.substring(stamps.lastOrNull()?.range?.last?.plus(1) ?: 0).trim()
    stamps.map { stamp ->
        val (minutes, seconds, fraction) = stamp.destructured
        val millis = fraction.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        Lyric(minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + millis, words)
    }
}.sortedBy { it.atMillis }.toList()

/** The index of the line being sung at [position]: the last one started; -1 before the first. */
fun lineAt(lines: List<Lyric>, position: Long): Int = lines.indexOfLast { it.atMillis <= position }

/**
 * When each word of a line is sung, spread over the line by length: the first at [startMillis], the last
 * a little before [endMillis] (or four seconds in, where the next line is far off or unknown).
 */
fun wordStarts(words: List<String>, startMillis: Long, endMillis: Long?): List<Long> {
    if (words.isEmpty()) return emptyList()
    val span = ((endMillis ?: (startMillis + 4_000)) - startMillis).coerceIn(600, 6_000) * 0.85
    val weights = words.map { it.length + 1 }
    val total = weights.sum().toDouble()
    var before = 0
    return weights.map { w -> (startMillis + span * before / total).toLong().also { before += w } }
}

/**
 * Timed lyrics from LRCLIB (lrclib.net), a free, open database. The only thing sent is the song's
 * artist, title and length. [fetch] returns the body at a https address, or null; blocking.
 */
class LyricsSource(private val fetch: (String) -> String? = ::download) {
    private val known = LruCache<String, List<Lyric>>(24)
    private val none = HashSet<String>()

    /** Blocks: call off the main thread. Null when there are none to show. */
    fun find(artist: String, title: String, durationMillis: Long?): List<Lyric>? {
        if (artist.isBlank() || title.isBlank()) return null
        val key = "$artist\u0000$title\u0000${durationMillis ?: 0}"
        known[key]?.let { return it }
        if (key in none) return null
        val found = runCatching { lookup(artist, title, durationMillis) }.getOrNull()?.takeIf { it.isNotEmpty() }
        if (found != null) known.put(key, found) else none += key
        return found
    }

    private fun lookup(artist: String, title: String, durationMillis: Long?): List<Lyric>? {
        val names = "artist_name=${encode(artist)}&track_name=${encode(title)}"
        val exact = if (durationMillis != null) "$names&duration=${durationMillis / 1000}" else names
        fetch("$BASE/get?$exact")?.let { body ->
            val song = JSONObject(body)
            if (!song.optBoolean("instrumental")) timed(song)?.let { return it }
        }
        // The exact match failed: the version nearest in length that has times. One that is longer or shorter has another intro or another edit, and
        // its times would run ahead of the singer or behind.
        val results = JSONArray(fetch("$BASE/search?$names") ?: return null)
        return (0 until results.length()).map { results.getJSONObject(it) }
            .filter { !it.optBoolean("instrumental") && (durationMillis == null || abs(it.optDouble("duration", 0.0) * 1000 - durationMillis) <= MOST_OFF) }
            .sortedBy { if (durationMillis == null) 0.0 else abs(it.optDouble("duration", 0.0) * 1000 - durationMillis) }
            .firstNotNullOfOrNull(::timed)
    }

    private fun timed(song: JSONObject): List<Lyric>? =
        song.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }?.let(::parseLrc)?.takeIf { it.isNotEmpty() }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")

    private companion object {
        const val BASE = "https://lrclib.net/api"

        /** How far off in length a version may be and still be the same recording, in milliseconds. */
        const val MOST_OFF = 3_000.0
    }
}

private fun download(url: String): String? = runCatching {
    val connection = java.net.URL(url).openConnection() as HttpsURLConnection
    connection.connectTimeout = 5_000
    connection.readTimeout = 8_000
    // LRCLIB asks clients to say who they are, and nothing about the person.
    connection.setRequestProperty("User-Agent", "Hearth (https://github.com/Jakeintech/Hearth)")
    if (connection.responseCode != 200) return null
    connection.inputStream.use { it.readBytes().take(512 * 1024).toByteArray().decodeToString() }
}.getOrNull()
