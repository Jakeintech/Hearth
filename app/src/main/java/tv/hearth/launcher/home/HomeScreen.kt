package tv.hearth.launcher.home

import kotlinx.coroutines.delay
import java.util.Date
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Spacer
import android.text.format.DateFormat
import tv.hearth.launcher.panel.ControlPanel
import tv.hearth.launcher.apps.FOLDER_KEY_PREFIX
import kotlinx.coroutines.launch
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.widget.Toast
import android.content.Intent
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
import android.graphics.Bitmap
import tv.hearth.launcher.saver.loadSaverImage
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
private val Gap = 24.dp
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
    // A folder is pictured by the first app in it.
    val art = rememberArt(model.folderApps(state.focused).firstOrNull() ?: focused)
    val store = remember { BackdropStore(context.getExternalFilesDir("backdrops") ?: context.filesDir) }
    // Bumped when a picture is chosen or cleared, so it is looked up again.
    var pictures by remember { mutableIntStateOf(0) }
    val image = remember(focused?.key, pictures) { focused?.let { store.imageFor(it.key) } }
    val wallpaper by produceState<Bitmap?>(null, model.wallpaper) {
        value = model.wallpaper?.let { withContext(Dispatchers.IO) { loadSaverImage(context, it) } }
    }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var pickingFor by remember { mutableStateOf<String?>(null) }
    val requesters = remember { HashMap<String, FocusRequester>() }
    val bounds = remember { HashMap<String, IntRect>() }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val key = pickingFor
        if (uri != null && key != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) { store.save(key) { context.contentResolver.openInputStream(uri) } }
                if (saved) pictures++ else Toast.makeText(context, R.string.not_an_image, Toast.LENGTH_LONG).show()
            }
        }
    }
    val glass by produceState<ImageBitmap?>(null, art, image?.path, image?.lastModified(), wallpaper) {
        value = withContext(Dispatchers.Default) {
            val picture = wallpaper ?: image?.let(::decodeBackdrop)
            val colors = backdropColors(art?.icon?.samples() ?: IntArray(0))
            glassSource(picture, colors).asImageBitmap()
        }
    }
    val list = rememberLazyListState()
    val first = remember { FocusRequester() }
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    // The side margins and the gaps between tiles.
    val tileWidth = (screenWidth - Side * 2 - Gap * (model.columns - 1)) / model.columns

    // Home was pressed, or has its first apps: back to the top, on the first of them.
    LaunchedEffect(state.dock.isNotEmpty(), homePresses) {
        if (state.dock.isNotEmpty()) {
            list.scrollToItem(0)
            runCatching { first.requestFocus() }
        }
    }

    // A move, a new folder or a removed app rearranges the tiles; focus goes where it belongs.
    var arranged by remember { mutableStateOf(false) }
    LaunchedEffect(state.dock, state.rows, model.moving) {
        if (arranged && model.openFolder == null) {
            runCatching { requesters[model.moving ?: model.state.focused]?.requestFocus() }
        }
        arranged = true
    }

    val tiles = Tiles(model, tileWidth, requesters, bounds, onMenu = { menuFor = it })
    Box(Modifier.fillMaxSize().moveKeys(model)) {
        Backdrop(focused, art?.image, art?.icon, image, wallpaper = wallpaper)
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
                    TileRow(tiles, state.dock, Modifier.fillMaxWidth().padding(horizontal = Side - ShelfSide, vertical = ShelfPadding), first)
                }
            } else item {
                BasicText(stringResource(R.string.no_apps), Modifier.padding(horizontal = Side), style = Type.LargeTitle)
            }
            itemsIndexed(state.rows) { _, row ->
                TileRow(tiles, row, Modifier.fillMaxWidth().padding(horizontal = Side), null, names = true)
            }
        }
        }
        Clock(Modifier.align(Alignment.TopEnd).padding(top = 27.dp, end = 26.dp))
    }

    model.openFolder?.let { folder ->
        FolderDialog(tiles, model.entry(folder)?.label.orEmpty(), model.folderApps(folder), onDismiss = model::closeFolder)
    }

    val menuApp = model.entry(menuFor)
    if (menuApp != null) {
        val key = menuApp.key
        val isFolder = key.startsWith(FOLDER_KEY_PREFIX)
        val canPick = remember { Intent(Intent.ACTION_GET_CONTENT).setType("image/*").resolveActivity(context.packageManager) != null }
        val folderName = stringResource(R.string.folder_name)
        fun item(label: String, destructive: Boolean = false, pick: () -> Unit) = MenuItem(label, destructive) {
            menuFor = null
            pick()
        }
        val items = menuActions(
            isFolder = isFolder,
            inFolder = model.openFolder != null && model.folderApps(model.openFolder).any { it.key == key },
            canPick = canPick,
            hasImage = store.imageFor(key) != null,
            canUninstall = !isFolder && model.canUninstall(key),
        ).flatMap { action ->
            val label = action.label()
            when (action) {
                MenuAction.Move -> listOf(item(label) { model.startMove(key) })
                MenuAction.Folder -> listOf(item(label) { model.addToFolder(key, null, folderName) }) +
                    model.folderChoices().map { folder ->
                        item(stringResource(R.string.menu_add_to, folder.label)) { model.addToFolder(key, folder.key, folderName) }
                    }
                MenuAction.RemoveFromFolder -> listOf(item(label) { model.takeOutOfFolder(key) })
                MenuAction.Ungroup -> listOf(item(label) { model.ungroup(key) })
                MenuAction.Hide -> listOf(item(label) { model.hide(key) })
                MenuAction.ChangeBackdrop -> listOf(item(label) { pickingFor = key; picker.launch("image/*") })
                MenuAction.ClearBackdrop -> listOf(item(label) { store.clear(key); pictures++ })
                MenuAction.Uninstall -> listOf(item(label, destructive = true) { model.uninstall(key) })
            }
        }
        TileMenu(bounds[key] ?: IntRect.Zero, items, onDismiss = { menuFor = null })
    }
}

/** The time, top right, as on tvOS. It opens the control panel. */
@Composable
private fun Clock(modifier: Modifier) {
    val context = LocalContext.current
    val time by produceState("") {
        while (true) {
            value = DateFormat.getTimeFormat(context).format(Date())
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    var open by remember { mutableStateOf(false) }
    if (open) ControlPanel(time, onClose = { open = false })
    Pressable(
        onClick = { open = true },
        // The panel shows the time itself.
        modifier = modifier.alpha(if (open) 0f else 1f),
        label = stringResource(R.string.panel_open),
    ) { press ->
        Box(Modifier.smoothBackground(if (press.focused) Palette.Focus else Color(0x59000000), 14.dp).padding(horizontal = 14.dp, vertical = 6.dp)) {
            BasicText(time, style = Type.SmallClock.copy(fontSize = 13.sp, color = if (press.focused) Palette.OnFocus else Palette.Label))
        }
    }
}

/** What every row of tiles needs, on Home and inside a folder. */
private class Tiles(
    val model: HomeViewModel,
    val width: Dp,
    val requesters: HashMap<String, FocusRequester>,
    val bounds: HashMap<String, IntRect>,
    val onMenu: (String) -> Unit,
)

/** While a tile is being moved, the arrows move it and OK or Back puts it down. */
private fun Modifier.moveKeys(model: HomeViewModel): Modifier = onPreviewKeyEvent { event ->
    if (model.moving == null) return@onPreviewKeyEvent false
    if (event.type == KeyEventType.KeyDown) {
        when (event.key) {
            Key.DirectionUp -> model.move(Dir.Up)
            Key.DirectionDown -> model.move(Dir.Down)
            Key.DirectionLeft -> model.move(Dir.Left)
            Key.DirectionRight -> model.move(Dir.Right)
            Key.DirectionCenter, Key.Enter, Key.Back -> model.endMove()
        }
    }
    true
}

@Composable
private fun TileRow(tiles: Tiles, apps: List<AppEntry>, modifier: Modifier, first: FocusRequester?, names: Boolean = false) {
    val model = tiles.model
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Gap)) {
        apps.forEachIndexed { index, app ->
            key(app.key) {
                val requester = remember { FocusRequester() }
                tiles.requesters[app.key] = requester
                Column(Modifier.width(tiles.width), horizontalAlignment = Alignment.CenterHorizontally) {
                    AppTile(
                        app,
                        onClick = { model.launch(app.key) },
                        onFocus = { model.focus(app.key) },
                        modifier = Modifier.fillMaxWidth().onGloballyPositioned {
                            tiles.bounds[app.key] = IntRect(it.positionOnScreen().round(), it.size)
                        }.then(
                            if (first != null && index == 0) Modifier.focusRequester(first) else Modifier,
                        ),
                        focusRequester = requester,
                        onLongClick = { tiles.onMenu(app.key) },
                        moving = model.moving == app.key,
                        inside = model.folderApps(app.key).takeIf { app.key.startsWith(FOLDER_KEY_PREFIX) },
                    )
                    // As on tvOS, a grid app is named only while it has focus; the space is always there.
                    if (names) {
                        BasicText(
                            if (model.state.focused == app.key || model.folderFocus == app.key) app.label else "",
                            Modifier.padding(top = 9.dp),
                            style = Type.Caption.copy(color = Palette.Label), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** An open folder: its apps on a panel over Home, under the folder's name. */
@Composable
private fun FolderDialog(tiles: Tiles, name: String, apps: List<AppEntry>, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.moveKeys(tiles.model), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(name, Modifier.padding(bottom = 18.dp), style = Type.LargeTitle)
            Column(
                Modifier.smoothBackground(Palette.Glass, 28.dp).padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(Gap),
            ) {
                apps.chunked(tiles.model.columns).forEachIndexed { row, chunk ->
                    TileRow(tiles, chunk, Modifier, first.takeIf { row == 0 }, names = true)
                }
            }
        }
    }
}
