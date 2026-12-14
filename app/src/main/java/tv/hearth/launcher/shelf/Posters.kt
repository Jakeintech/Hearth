package tv.hearth.launcher.shelf

import android.content.ContentResolver
import android.content.Intent
import android.database.Cursor
import android.net.Uri

/** Something an app offers on the home screen: a film, a show, a playlist. */
data class Poster(val title: String, val art: String, val intent: String?, val watchNext: Boolean)

/** One row as an app published it to the TV, before anything is trusted. */
data class Row(val packageName: String, val title: String?, val art: String?, val intent: String?, val watchNext: Boolean)

/** Per app: what to show, unfinished things first. Only pictures fetched over https are used. */
fun postersByApp(rows: List<Row>, cap: Int = 10): Map<String, List<Poster>> =
    rows.filter { it.art?.startsWith("https://") == true }
        .groupBy { it.packageName }
        .mapValues { (_, mine) ->
            mine.sortedByDescending { it.watchNext }.take(cap)
                .map { Poster(it.title.orEmpty(), it.art!!, it.intent, it.watchNext) }
        }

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
                    add(Row(packageName, cursor.text("title"), cursor.text("poster_art_uri"), cursor.text("intent_uri"), watchNext))
                }
            }
        }.orEmpty()
    }.getOrDefault(emptyList())
    return postersByApp(rows("watch_next_program", true) + rows("preview_program", false))
}
