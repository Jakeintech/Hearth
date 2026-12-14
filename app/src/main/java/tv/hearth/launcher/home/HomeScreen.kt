package tv.hearth.launcher.home

import kotlinx.coroutines.delay
import java.util.Date
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Spacer
import android.text.format.DateFormat
import android.provider.Settings
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.ExperimentalFoundationApi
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

// Measured from Apple's tvOS 26 Home, on a 960 by 540 canvas.
private val ShelfSide = 20.dp
private val Side = 45.dp
private val Gap = 20.dp
private val ShelfTop = 392.dp
private val ShelfPadding = 19.dp
private val ScrollMargin = 40.dp

/** [homePresses] changes each time Home is pressed while already on Home: back to the top. */
@OptIn(ExperimentalFoundationApi::class)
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
    // The side margins and the gaps between tiles.
    val tileWidth = (screenWidth - Side * 2 - Gap * (model.columns - 1)) / model.columns

    LaunchedEffect(dockKey, homePresses) {
        if (dockKey != null) {
            list.scrollToItem(0)
            runCatching { first.requestFocus() }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(focused, art?.image, art?.icon, image)
        val density = LocalDensity.current
        val scrolling = remember(density) {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                    with(density) { shelfScroll(offset, size, containerSize, ScrollMargin.toPx(), (ShelfTop + ShelfPadding).toPx()) }
            }
        }
        CompositionLocalProvider(LocalBringIntoViewSpec provides scrolling) {
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(Gap),
        ) {
            // The artwork has the top of the screen to itself; the shelf sits low, with the next row peeking.
            item { Spacer(Modifier.height(ShelfTop - Gap)) }
            if (state.dock.isNotEmpty()) item {
                GlassPanel(glass, Modifier.fillMaxWidth().padding(horizontal = ShelfSide)) {
                    TileRow(model, state.dock, Modifier.fillMaxWidth().padding(horizontal = Side - ShelfSide, vertical = ShelfPadding), first, tileWidth)
                }
            } else item {
                BasicText(stringResource(R.string.no_apps), Modifier.padding(horizontal = Side), style = Type.LargeTitle)
            }
            itemsIndexed(state.rows) { _, row ->
                TileRow(model, row, Modifier.fillMaxWidth().padding(horizontal = Side), null, tileWidth, names = true)
            }
        }
        }
        Clock(Modifier.align(Alignment.TopEnd).padding(top = 27.dp, end = 26.dp))
    }
}

/** The time, top right, as on tvOS. It opens the TV's settings until the control panel exists. */
@Composable
private fun Clock(modifier: Modifier) {
    val context = LocalContext.current
    val time by produceState("") {
        while (true) {
            value = DateFormat.getTimeFormat(context).format(Date())
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    Pressable(
        onClick = { context.startActivity(android.content.Intent(Settings.ACTION_SETTINGS)) },
        modifier = modifier,
        label = stringResource(R.string.settings),
    ) { press ->
        Box(Modifier.smoothBackground(if (press.focused) Palette.Focus else Color(0x59000000), 14.dp).padding(horizontal = 14.dp, vertical = 6.dp)) {
            BasicText(time, style = Type.SmallClock.copy(fontSize = 13.sp, color = if (press.focused) Palette.OnFocus else Palette.Label))
        }
    }
}

@Composable
private fun TileRow(
    model: HomeViewModel,
    apps: List<AppEntry>,
    modifier: Modifier,
    first: FocusRequester?,
    tileWidth: Dp,
    names: Boolean = false,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Gap)) {
        apps.forEachIndexed { index, app ->
            Column(Modifier.width(tileWidth), horizontalAlignment = Alignment.CenterHorizontally) {
                AppTile(
                    app,
                    onClick = { model.launch(app.key) },
                    onFocus = { model.focus(app.key) },
                    modifier = Modifier.fillMaxWidth(),
                    focusRequester = first.takeIf { index == 0 },
                )
                // As on tvOS, a grid app is named only while it has focus; the space is always there.
                if (names) {
                    BasicText(
                        if (model.state.focused == app.key) app.label else "",
                        Modifier.padding(top = 9.dp),
                        style = Type.Caption.copy(color = Palette.Label), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
