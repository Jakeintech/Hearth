package tv.hearth.launcher.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tv.hearth.launcher.R
import tv.hearth.launcher.home.HomeViewModel
import tv.hearth.launcher.isFireTv
import tv.hearth.launcher.saver.saverImages
import tv.hearth.launcher.ui.Palette
import tv.hearth.launcher.ui.Pressable
import tv.hearth.launcher.ui.Type
import tv.hearth.launcher.ui.smoothBackground

private enum class Page(val title: Int) {
    Main(R.string.panel_hearth),
    Wallpaper(R.string.settings_wallpaper),
    Columns(R.string.settings_columns),
    Favourites(R.string.settings_favourites),
    Hidden(R.string.settings_hidden),
    Posters(R.string.settings_posters),
    Sounds(R.string.settings_sounds),
    Lyrics(R.string.settings_lyrics),
    GoBack(R.string.settings_go_back);

    /** On a Fire TV the Home button was never Hearth's, so going back is told another way. */
    fun title(fireTv: Boolean) = if (this == GoBack && fireTv) R.string.settings_go_back_fire else title
}

private class Entry(val label: String, val value: String = "", val onPick: () -> Unit)

/** As tvOS Settings: the title on top, a large symbol at the left, the list at the right. */
@Composable
fun SettingsScreen(model: HomeViewModel) {
    var page by remember { mutableStateOf(Page.Main) }
    val context = LocalContext.current
    val fireTv = remember { isFireTv(context) }
    BackHandler(page != Page.Main) { page = Page.Main }

    Column(Modifier.fillMaxSize().background(Palette.Background)) {
        BasicText(
            stringResource(page.title(fireTv)),
            Modifier.fillMaxWidth().padding(top = 30.dp, bottom = 16.dp),
            style = Type.LargeTitle.copy(textAlign = TextAlign.Center),
        )
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                Image(
                    painterResource(R.drawable.ic_gear), null, Modifier.size(150.dp),
                    colorFilter = ColorFilter.tint(Palette.SecondaryLabel),
                )
            }
            Rows(page, entries(page, model, fireTv) { page = it }, fireTv, Modifier.weight(1f).padding(end = 45.dp))
        }
    }
}

@Composable
private fun entries(page: Page, model: HomeViewModel, fireTv: Boolean, open: (Page) -> Unit): List<Entry> {
    val inUse = stringResource(R.string.settings_selected)
    fun chosen(yes: Boolean) = if (yes) inUse else ""
    return when (page) {
        Page.Main -> Page.entries.drop(1).map { target ->
            val value = when (target) {
                Page.Columns -> model.columns.toString()
                Page.Hidden -> model.hidden.size.toString()
                Page.Posters -> stringResource(if (model.showsPosters) R.string.settings_on else R.string.settings_off)
                Page.Sounds -> stringResource(if (model.playsSounds) R.string.settings_on else R.string.settings_off)
                Page.Lyrics -> stringResource(if (model.showsLyrics) R.string.settings_on else R.string.settings_off)
                else -> ""
            }
            Entry(stringResource(target.title(fireTv)), value) { open(target) }
        }
        Page.Wallpaper -> {
            val context = LocalContext.current
            val perApp = Entry(stringResource(R.string.settings_wallpaper_app), chosen(model.wallpaper == null)) { model.chooseWallpaper(null) }
            listOf(perApp) + saverImages(context).mapIndexed { index, name ->
                Entry(stringResource(R.string.settings_picture, index + 1), chosen(model.wallpaper == name)) { model.chooseWallpaper(name) }
            }
        }
        Page.Columns -> (4..6).map { count ->
            Entry(count.toString(), chosen(model.columns == count)) { model.chooseColumns(count) }
        }
        Page.Favourites -> {
            val inDock = stringResource(R.string.settings_in_dock)
            val dock = model.state.dock.map { it.key }
            model.allApps().map { app -> Entry(app.label, if (app.key in dock) inDock else "") { model.pinToDock(app.key) } }
        }
        Page.Hidden -> {
            val show = stringResource(R.string.settings_show)
            model.hidden.map { app -> Entry(app.label, show) { model.unhide(app.key) } }
        }
        Page.Sounds -> listOf(true, false).map { on ->
            Entry(stringResource(if (on) R.string.settings_on else R.string.settings_off), chosen(model.playsSounds == on)) { model.chooseSounds(on) }
        }
        Page.Lyrics -> listOf(true, false).map { on ->
            Entry(stringResource(if (on) R.string.settings_on else R.string.settings_off), chosen(model.showsLyrics == on)) { model.chooseLyrics(on) }
        }
        Page.Posters -> listOf(true, false).map { on ->
            Entry(stringResource(if (on) R.string.settings_on else R.string.settings_off), chosen(model.showsPosters == on)) { model.choosePosters(on) }
        }
        Page.GoBack -> listOf(Entry(stringResource(R.string.settings_back)) { open(Page.Main) })
    }
}

@Composable
private fun Rows(page: Page, entries: List<Entry>, fireTv: Boolean, modifier: Modifier) {
    val first = remember { FocusRequester() }
    LaunchedEffect(page) { runCatching { first.requestFocus() } }
    // Room for the focused row to grow without being cut off.
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(14.dp, 8.dp)) {
        if (page == Page.GoBack) item {
            BasicText(stringResource(if (fireTv) R.string.settings_go_back_fire_steps else R.string.settings_go_back_steps), Modifier.padding(12.dp), style = Type.Body)
        }
        if (entries.isEmpty()) item {
            BasicText(stringResource(R.string.settings_nothing_hidden), Modifier.padding(12.dp), style = Type.Body)
        }
        items(entries.size) { index ->
            val entry = entries[index]
            Pressable(entry.onPick, Modifier.fillMaxWidth(), focusRequester = first.takeIf { index == 0 }, focusedScale = 1.04f) { press ->
                val ink = if (press.focused) Palette.OnFocus else Palette.Label
                Row(
                    Modifier.fillMaxWidth()
                        .smoothBackground(if (press.focused) Palette.Focus else Palette.Fill, 14.dp)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(entry.label, style = Type.Body.copy(color = ink), maxLines = 1)
                    BasicText(entry.value, style = Type.Body.copy(color = if (press.focused) Palette.OnFocus else Palette.SecondaryLabel), maxLines = 1)
                }
            }
        }
    }
}
