package tv.hearth.launcher.home

import java.io.File
import tv.hearth.launcher.shelf.Shelf
import tv.hearth.launcher.shelf.PosterImages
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.widget.Toast
import android.content.Intent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Canvas
import tv.hearth.launcher.saver.SaverActivity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.activity.compose.BackHandler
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
/** Where the dock's shelf ends at rest, whatever the tiles' height. */
private val ShelfBottom = 506.dp
private val ShelfPadding = 19.dp
/** At rest the first grid row peeks a little higher than it sits once scrolled, as on tvOS. */
private val RestLift = 15.dp

/** [homePresses] changes each time Home is pressed while already on Home: back to the top. */
@Composable
fun HomeScreen(model: HomeViewModel, homePresses: Int) {
    val context = LocalContext.current
    val state = model.state
    val focused = model.entry(state.focused)
    val store = remember { BackdropStore(context.getExternalFilesDir("backdrops") ?: context.filesDir) }
    // Bumped when a picture is chosen or cleared, so it is looked up again.
    var pictures by remember { mutableIntStateOf(0) }
    // The art stands still while the grid is browsed, where it cannot be seen.
    var pictured by remember { mutableStateOf<AppEntry?>(null) }
    var grid by remember { mutableStateOf(false) }
    if (!grid) pictured = focused
    // A folder is pictured by the first app in it.
    val art = rememberArt(model.folderApps(pictured?.key).firstOrNull() ?: pictured)
    val image = remember(pictured?.key, pictures) { pictured?.let { store.imageFor(it.key) } }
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
    // The pictured app's posters, stepping through them while nobody is browsing.
    val images = remember { PosterImages(File(context.cacheDir, "posters")) }
    // Only once focus has rested: running along the dock loads nothing.
    val settled = rested(pictured?.key, REST_MILLIS)
    val shelf = if (grid) emptyList() else model.posters[settled].orEmpty()
    var card by remember(pictured?.key) { mutableIntStateOf(0) }
    var onShelf by remember { mutableStateOf(false) }
    val cards = remember(pictured?.key) { HashMap<Int, FocusRequester>() }
    LaunchedEffect(pictured?.key, shelf.size, onShelf) {
        while (!onShelf && shelf.size > 1) {
            delay(6_000)
            card = (card + 1) % shelf.size
        }
    }
    val poster = shelf.getOrNull(card.coerceAtMost(shelf.lastIndex))
    var posterArt by remember { mutableStateOf<Pair<String, Bitmap>?>(null) }
    LaunchedEffect(poster?.art) {
        val url = poster?.art ?: return@LaunchedEffect
        withContext(Dispatchers.IO) { images.load(url) }?.let { posterArt = url to it }
    }
    val shown = posterArt?.takeIf { it.first == poster?.art }?.second
    // Large pictures fill the screen; small ones would blur, so they stand as a card instead.
    val wide = shown?.takeIf { it.width >= 1280 }
    val small = shown?.takeIf { it.width < 1280 }
    val glass by produceState<ImageBitmap?>(null, art, image?.path, image?.lastModified(), wallpaper) {
        value = withContext(Dispatchers.Default) {
            val picture = wallpaper ?: image?.let(::decodeBackdrop)
            val colors = backdropColors(art?.icon?.samples() ?: IntArray(0))
            glassSource(picture, colors).asImageBitmap()
        }
    }
    val first = remember { FocusRequester() }
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    // The side margins and the gaps between tiles.
    val tileWidth = (screenWidth - Side * 2 - Gap * (model.columns - 1)) / model.columns

    val home = state.dock + state.rows.flatten()
    val tileHeight = tileWidth * 3 / 5
    val shelfTop = ShelfBottom - tileHeight - ShelfPadding * 2
    val row = home.indexOfFirst { it.key == state.focused }.coerceAtLeast(0) / model.columns
    var target by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(row, model.columns) { target = scrollFor(row, target, tileHeight.value) }
    val scrolled = animateFloatAsState(target, spring(stiffness = 300f, dampingRatio = 1f), label = "scroll")
    // 0 on the resting page, 1 once the grid has taken over the screen.
    val arriving = scrollFor(1, 0f, tileHeight.value)
    fun gridness() = (scrolled.value / arriving).coerceIn(0f, 1f)
    grid = target > 0f
    val plain = remember { ImageBitmap(1, 1).also { Canvas(it).drawRect(0f, 0f, 1f, 1f, Paint().apply { color = GridShelf }) } }
    val clock = remember { FocusRequester() }
    var onClock by remember { mutableStateOf(false) }

    // Home was pressed, or has its first apps: back to the top, on the first of them.
    LaunchedEffect(state.dock.isNotEmpty(), homePresses) {
        menuFor = null
        model.closeFolder()
        if (state.dock.isNotEmpty()) {
            target = 0f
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

    BackHandler(model.moving == null) {
        if (onShelf) {
            runCatching { requesters[state.focused]?.requestFocus() }
        } else if (onClock || state.focused != state.dock.firstOrNull()?.key) {
            runCatching { first.requestFocus() }
        } else {
            context.startActivity(Intent(context, SaverActivity::class.java))
        }
    }

    // Arrows go where tvOS takes them: rows stop at their ends, and a short last row takes its end.
    fun arrow(dir: Dir) {
        fun focusCard(i: Int) = runCatching { cards[i]?.requestFocus() }
        if (onClock) {
            if (dir == Dir.Down) {
                if (shelf.isNotEmpty()) focusCard(card) else runCatching { requesters[state.focused]?.requestFocus() }
            }
            return
        }
        if (onShelf) {
            when (dir) {
                Dir.Left -> if (card > 0) focusCard(card - 1)
                Dir.Right -> if (card < shelf.lastIndex) focusCard(card + 1)
                Dir.Up -> runCatching { clock.requestFocus() }
                Dir.Down -> runCatching { requesters[state.focused]?.requestFocus() }
            }
            return
        }
        val index = home.indexOfFirst { it.key == state.focused }
        val next = neighbor(index, dir, model.columns, home.size)
        if (next != null) runCatching { requesters[home[next].key]?.requestFocus() }
        else if (dir == Dir.Up) {
            if (shelf.isNotEmpty()) focusCard(card.coerceAtMost(shelf.lastIndex)) else runCatching { clock.requestFocus() }
        }
    }

    val tiles = Tiles(model, tileWidth, requesters, bounds, onMenu = { menuFor = it })
    Box(
        Modifier.fillMaxSize().moveKeys(model).onPreviewKeyEvent { event ->
            val dir = when (event.key) {
                Key.DirectionUp -> Dir.Up
                Key.DirectionDown -> Dir.Down
                Key.DirectionLeft -> Dir.Left
                Key.DirectionRight -> Dir.Right
                else -> return@onPreviewKeyEvent false
            }
            if (event.type == KeyEventType.KeyDown) arrow(dir)
            true
        },
    ) {
        Backdrop(pictured, small ?: art?.image, art?.icon, image, wallpaper = wallpaper ?: wide.takeIf { image == null })
        Box(Modifier.fillMaxSize().drawBehind { drawRect(GridGround, alpha = gridness()) })
        // One tall page, moved as a whole: nothing is laid out again while it scrolls.
        Column(
            Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true)
                .graphicsLayer { translationY = -scrolled.value.dp.toPx() },
        ) {
            Box(Modifier.fillMaxWidth().height(shelfTop), contentAlignment = Alignment.BottomStart) {
                val owner = pictured?.key
                if (shelf.isNotEmpty() && owner != null) {
                    Shelf(
                        shelf, card.coerceAtMost(shelf.lastIndex), images,
                        requester = { cards.getOrPut(it) { FocusRequester() } },
                        onFocus = { card = it },
                        onOpen = { model.openPoster(owner, it) },
                        Modifier.padding(bottom = 10.dp).onFocusChanged { onShelf = it.hasFocus },
                    )
                }
            }
            if (state.dock.isNotEmpty()) {
                GlassPanel(if (grid) plain else glass, Modifier.fillMaxWidth().padding(horizontal = ShelfSide)) {
                    TileRow(tiles, state.dock, Modifier.fillMaxWidth().padding(horizontal = Side - ShelfSide, vertical = ShelfPadding), first)
                }
            } else {
                BasicText(stringResource(R.string.no_apps), Modifier.padding(horizontal = Side), style = Type.LargeTitle)
            }
            Column(Modifier.graphicsLayer { translationY = -(RestLift.toPx()) * (1f - gridness()) }) {
                Spacer(Modifier.height(ROW_GAP.dp - ShelfPadding))
                state.rows.forEach { apps ->
                    TileRow(tiles, apps, Modifier.fillMaxWidth().height(tileHeight + ROW_GAP.dp).padding(horizontal = Side), null, names = true)
                }
            }
        }
        Clock(
            Modifier.align(Alignment.TopEnd).padding(top = 27.dp, end = 26.dp)
                .graphicsLayer { alpha = 1f - gridness() }
                .focusRequester(clock)
                .onFocusChanged { onClock = it.hasFocus },
        )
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

private const val REST_MILLIS = 400L
private val GridGround = Color(0xFF17171A)
private val GridShelf = Color(0xFF454549)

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

/** [value] once it has held for [millis]; null while it is still changing. */
@Composable
internal fun <T> rested(value: T, millis: Long): T? {
    var settled by remember { mutableStateOf<T?>(null) }
    LaunchedEffect(value) {
        delay(millis)
        settled = value
    }
    return settled.takeIf { it == value }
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
    val model = tiles.model
    var place by remember { mutableIntStateOf(0) }
    val at = apps.indexOfFirst { it.key == model.folderFocus }
    if (at >= 0) place = at
    // On opening, and whenever its apps move or one goes: focus on the moved tile, or the same place.
    LaunchedEffect(apps.map { it.key }, model.moving) {
        withFrameNanos { }
        val target = model.moving ?: apps.getOrNull(place.coerceAtMost(apps.lastIndex))?.key
        runCatching { tiles.requesters[target]?.requestFocus() ?: first.requestFocus() }
    }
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
