package tv.hearth.launcher.home

import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.hearth.launcher.R
import tv.hearth.launcher.apps.AppEntry
import tv.hearth.launcher.backdrop.Backdrop
import tv.hearth.launcher.backdrop.BackdropStore
import tv.hearth.launcher.backdrop.backdropColors
import tv.hearth.launcher.backdrop.decodeBackdrop
import tv.hearth.launcher.backdrop.samples
import tv.hearth.launcher.ui.Palette
import tv.hearth.launcher.ui.Pressable
import tv.hearth.launcher.ui.Type
import tv.hearth.launcher.ui.smoothBackground

private val Side = 48.dp
private val Gap = 16.dp

/** [homePresses] changes each time Home is pressed while already on Home: back to the top. */
@Composable
fun HomeScreen(model: HomeViewModel, homePresses: Int) {
    val context = LocalContext.current
    val state = model.state
    val focused = model.entry(state.focused)
    val art = rememberArt(focused)
    val store = remember { BackdropStore(context.getExternalFilesDir("backdrops") ?: context.filesDir) }
    val image = focused?.let { store.imageFor(it.key) }
    val glass by produceState<ImageBitmap?>(null, art, image?.path, image?.lastModified()) {
        value = withContext(Dispatchers.Default) {
            val picture = image?.let(::decodeBackdrop)
            val colors = backdropColors(art?.icon?.samples() ?: IntArray(0))
            glassSource(picture, colors).asImageBitmap()
        }
    }
    val list = rememberLazyListState()
    val first = remember { FocusRequester() }
    val dockKey = state.dock.firstOrNull()?.key
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    // Side margins, the dock's own padding and the gaps between tiles.
    val tileWidth = (screenWidth - Side * 2 - 32.dp - Gap * (model.columns - 1)) / model.columns

    LaunchedEffect(dockKey, homePresses) {
        if (dockKey != null) {
            list.scrollToItem(0)
            runCatching { first.requestFocus() }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(focused, art?.image, art?.icon, image)
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = Side, end = Side, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(Gap),
        ) {
            item {
                Box(Modifier.fillMaxWidth().height(350.dp), contentAlignment = Alignment.BottomStart) {
                    BasicText(focused?.label ?: stringResource(R.string.no_apps), style = Type.LargeTitle)
                }
            }
            if (state.dock.isNotEmpty()) item {
                // The dock hugs its apps and sits in the middle, however few there are.
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    GlassPanel(glass) {
                        TileRow(model, state.dock, Modifier.padding(16.dp), first, tileWidth)
                    }
                }
            }
            itemsIndexed(state.rows) { _, row ->
                TileRow(model, row, Modifier.fillMaxWidth().padding(horizontal = 16.dp), null, tileWidth)
            }
        }
        Pressable(
            onClick = { context.startActivity(android.content.Intent(Settings.ACTION_SETTINGS)) },
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 32.dp, end = Side),
            label = stringResource(R.string.settings),
        ) { press ->
            Box(Modifier.smoothBackground(if (press.focused) Palette.Focus else Palette.FillStrong, 18.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
                BasicText(
                    stringResource(R.string.settings),
                    style = Type.Headline.copy(color = if (press.focused) Palette.OnFocus else Palette.Label),
                )
            }
        }
    }
}

@Composable
private fun TileRow(model: HomeViewModel, apps: List<AppEntry>, modifier: Modifier, first: FocusRequester?, tileWidth: Dp) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Gap)) {
        apps.forEachIndexed { index, app ->
            AppTile(
                app,
                onClick = { model.launch(app.key) },
                onFocus = { model.focus(app.key) },
                modifier = Modifier.width(tileWidth),
                focusRequester = first.takeIf { index == 0 },
            )
        }
    }
}
