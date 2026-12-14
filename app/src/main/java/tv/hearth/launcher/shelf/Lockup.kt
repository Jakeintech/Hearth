package tv.hearth.launcher.shelf

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.hearth.launcher.R
import tv.hearth.launcher.ui.Palette
import tv.hearth.launcher.ui.Type

/** "S2, E5 · The episode", from whichever parts the app gave. */
@Composable
fun episodeLine(poster: Poster): String? {
    val number = if (poster.season != null && poster.episode != null) {
        stringResource(R.string.shelf_season_episode, poster.season, poster.episode)
    } else {
        null
    }
    return listOfNotNull(number, poster.episodeTitle).joinToString(" · ").ifEmpty { null }
}

@Composable
fun timeLeft(poster: Poster): String? = minutesLeft(poster.positionMillis, poster.durationMillis)?.let {
    if (it < 60) stringResource(R.string.shelf_minutes_left, it) else stringResource(R.string.shelf_hours_left, it / 60, it % 60)
}

/** The bar showing how far in, as under tvOS's Up Next pictures. */
@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(2.dp)
    Box(modifier.height(4.dp).background(Color(0x55FFFFFF), shape)) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Color.White, shape))
    }
}

/**
 * The words over full-screen art, set like a magazine cover: a small spaced label, the name large
 * and heavy, then the episode, what happens, and how far in.
 */
@Composable
fun Lockup(poster: Poster, appName: String, full: Boolean, modifier: Modifier = Modifier) {
    val eyebrow = if (!poster.watchNext) appName else stringResource(
        when (poster.kind) {
            1 -> R.string.shelf_up_next
            2 -> R.string.shelf_new
            3 -> R.string.shelf_saved
            else -> R.string.shelf_continue
        },
    )
    Column(modifier.width(if (full) 520.dp else 330.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        BasicText(eyebrow.uppercase(), style = Type.Eyebrow, maxLines = 1)
        BasicText(poster.title, style = if (full) Type.Hero else Type.HeroSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        episodeLine(poster)?.let { BasicText(it, style = Type.Headline, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        if (full) poster.description?.let {
            BasicText(it, style = Type.Callout, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        val done = progress(poster.positionMillis, poster.durationMillis)
        Row(
            Modifier.padding(top = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (full) {
                BasicText(
                    stringResource(if (done != null) R.string.shelf_resume else R.string.shelf_open),
                    Modifier.background(Color.White, RoundedCornerShape(20.dp)).padding(horizontal = 24.dp, vertical = 8.dp),
                    style = Type.Headline.copy(color = Palette.PlateText),
                )
            }
            if (done != null) {
                ProgressBar(done, Modifier.width(120.dp))
                timeLeft(poster)?.let { BasicText(it, style = Type.Caption.copy(color = Palette.Label)) }
            }
        }
    }
}
