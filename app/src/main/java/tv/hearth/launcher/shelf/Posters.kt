package tv.hearth.launcher.shelf

import android.content.ContentResolver
import android.content.Intent
import android.database.Cursor
import android.net.Uri

/** Something an app offers on the home screen: a film, a show, a playlist, and what it said about it. */
data class Poster(
    val title: String,
    val art: String,
    val intent: String?,
    val watchNext: Boolean,
    val episodeTitle: String? = null,
    val season: String? = null,
    val episode: String? = null,
    val description: String? = null,
    val durationMillis: Long? = null,
    val positionMillis: Long? = null,
    /** Android's "watch next" type: 0 continue, 1 next episode, 2 new, 3 saved for later. */
    val kind: Int? = null,
)

/** One row as an app published it to the TV, before anything is trusted. */
data class Row(
    val packageName: String,
    val title: String?,
    val art: String?,
    val intent: String?,
    val watchNext: Boolean,
    val episodeTitle: String? = null,
    val season: String? = null,
    val episode: String? = null,
    val description: String? = null,
    val durationMillis: Long? = null,
    val positionMillis: Long? = null,
    val kind: Int? = null,
)

/** Per app: what to show, unfinished things first. Only pictures fetched over https are used. */
fun postersByApp(rows: List<Row>, cap: Int = 10): Map<String, List<Poster>> =
    rows.filter { it.art?.startsWith("https://") == true }
        .groupBy { it.packageName }
        .mapValues { (_, mine) ->
            mine.sortedByDescending { it.watchNext }.take(cap).map {
                Poster(
                    it.title.orEmpty(), it.art!!, it.intent, it.watchNext, it.episodeTitle, it.season, it.episode,
                    it.description, it.durationMillis, it.positionMillis, it.kind,
                )
            }
        }

/** How far through, or null when that is not known or means nothing. */
fun progress(position: Long?, duration: Long?): Float? =
    if (position == null || duration == null || position <= 0 || position >= duration) null else position.toFloat() / duration

fun minutesLeft(position: Long?, duration: Long?): Int? =
    progress(position, duration)?.let { ((duration!! - position!! + 59_999) / 60_000).toInt() }

/**
 * Where OK on a poster goes. The link was written by another app and is started by us, so it is
 * cut down to that app alone: no other app's screens (ours included), no permission grants.
 */
fun openIntent(uri: String?, packageName: String): Intent? {
    val intent = uri?.let { runCatching { Intent.parseUri(it, Intent.URI_INTENT_SCHEME) }.getOrNull() } ?: return null
    if (intent.component?.packageName != packageName) intent.component = null
    intent.selector = null
    intent.clipData = null
    intent.setPackage(packageName)
    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
    return intent
}

/** What apps have published to the TV. Empty without the TV listings permission. */
fun readPosters(resolver: ContentResolver): Map<String, List<Poster>> {
    fun Cursor.text(column: String): String? = getColumnIndex(column).let { if (it < 0) null else getString(it) }
    fun rows(table: String, watchNext: Boolean): List<Row> = runCatching {
        // No selection: the TV's provider refuses one from an ordinary app.
        resolver.query(Uri.parse("content://android.media.tv/$table"), null, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val packageName = cursor.text("package_name") ?: continue
                    if (cursor.text("browsable") == "0") continue
                    add(
                        Row(
                            packageName, cursor.text("title"), cursor.text("poster_art_uri"), cursor.text("intent_uri"), watchNext,
                            episodeTitle = cursor.text("episode_title"),
                            season = cursor.text("season_display_number"),
                            episode = cursor.text("episode_display_number"),
                            description = cursor.text("short_description"),
                            durationMillis = cursor.text("duration_millis")?.toLongOrNull(),
                            positionMillis = cursor.text("last_playback_position_millis")?.toLongOrNull(),
                            kind = cursor.text("watch_next_type")?.toIntOrNull(),
                        ),
                    )
                }
            }
        }.orEmpty()
    }.getOrDefault(emptyList())
    return postersByApp(rows("watch_next_program", true) + rows("preview_program", false))
}
