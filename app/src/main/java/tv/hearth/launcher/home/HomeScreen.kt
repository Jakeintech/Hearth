package tv.hearth.launcher.home

import tv.hearth.launcher.now.arrowSkip
import androidx.compose.runtime.mutableLongStateOf
import android.os.SystemClock
import tv.hearth.launcher.sound.LocalSounds
import tv.hearth.launcher.now.NowPill
import tv.hearth.launcher.now.NowPopup
import tv.hearth.launcher.now.PlayerStyle
import tv.hearth.launcher.now.PlayerTab
import tv.hearth.launcher.now.tabsFor
import tv.hearth.launcher.now.NowScreen
import tv.hearth.launcher.now.Lyric
import tv.hearth.launcher.now.LyricsSource
import tv.hearth.launcher.now.NowPlaying
import java.io.File
import tv.hearth.launcher.shelf.PosterImages
import tv.hearth.launcher.shelf.shelfStyle
import tv.hearth.launcher.shelf.ShelfStyle
import tv.hearth.launcher.shelf.RowShelf
import tv.hearth.launcher.shelf.FullScreenShelf
import tv.hearth.launcher.shelf.FullScreenHint
import kotlinx.coroutines.delay
import java.util.Date
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import tv.hearth.launcher.shelf.Lockup
import android.text.format.DateFormat
import tv.hearth.launcher.panel.ControlPanel
import tv.hearth.launcher.panel.canOpen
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
fun HomeScreen(model: HomeViewModel, homePresses: Int, images: PosterImages? = null, lyricsFrom: LyricsSource? = null) {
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
    val hero = rememberHero(model.folderApps(pictured?.key).firstOrNull() ?: pictured)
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
    // The pictured app's posters. Only once focus has rested: running along the dock loads nothing.
    val pictureSource = images ?: remember { PosterImages(File(context.cacheDir, "posters")) }
    val settled = rested(pictured?.key, REST_MILLIS)
    val shelf = if (grid) emptyList() else model.posters[settled].orEmpty()
    var card by remember(pictured?.key) { mutableIntStateOf(0) }
    var onShelf by remember { mutableStateOf(false) }
    val cards = remember(pictured?.key) { HashMap<Int, FocusRequester>() }
    // The app's first picture decides which of the two shelves it gets.
    var firstWidth by remember(pictured?.key) { mutableStateOf<Int?>(null) }
    LaunchedEffect(pictured?.key, shelf.firstOrNull()?.art) {
        val url = shelf.firstOrNull()?.art ?: return@LaunchedEffect
        firstWidth = withContext(Dispatchers.IO) { pictureSource.load(url)?.width }
    }
    val style = if (shelf.isEmpty()) ShelfStyle.None else shelfStyle(firstWidth)
    val poster = shelf.getOrNull(card.coerceAtMost(shelf.lastIndex))
    // The last picture stays up until the next one is ready.
    var posterArt by remember(pictured?.key) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(style, poster?.art) {
        if (style != ShelfStyle.Carousel) return@LaunchedEffect
        val url = poster?.art ?: return@LaunchedEffect
        withContext(Dispatchers.IO) { pictureSource.load(url) }?.let { posterArt = it }
    }
    var wantsFull by remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(true) }
    val full = wantsFull && style == ShelfStyle.Carousel
    val stage = remember { FocusRequester() }
    LaunchedEffect(full) { if (full) runCatching { stage.requestFocus() } }
    LaunchedEffect(style, full, shelf.size) {
        while (style == ShelfStyle.Carousel && !full && shelf.size > 1) {
            delay(10_000)
            card = (card + 1) % shelf.size
        }
    }
    val wide = posterArt?.takeIf { style == ShelfStyle.Carousel }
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
    val playing = model.now
    var onNow by remember { mutableStateOf(false) }
    // The capsule grows into a card while focus is on it; its three buttons take focus one by one.
    var nowOpen by remember { mutableStateOf(false) }
    var nowHad by remember { mutableStateOf(false) }
    var popupFocused by remember { mutableStateOf(false) }
    // Focus passes between the buttons through a moment of none: close only if it has really left.
    LaunchedEffect(popupFocused, nowOpen) {
        if (nowOpen && nowHad && !popupFocused) {
            delay(120)
            nowHad = false
            nowOpen = false
        }
    }
    var nowButton by remember { mutableIntStateOf(1) }
    val nowButtons = remember { List(3) { FocusRequester() } }
    LaunchedEffect(nowOpen) {
        if (nowOpen) {
            withFrameNanos { }
            runCatching { nowButtons[1].requestFocus() }
        }
    }
    // The player, full screen: opened from the card, closed with Back.
    var player by remember { mutableStateOf(false) }
    val playerRequester = remember { FocusRequester() }
    LaunchedEffect(player) { if (player) runCatching { playerRequester.requestFocus() } }
    // Lyrics are fetched only while the player is open and only if they were turned on in settings.
    val lyricsSource = lyricsFrom ?: remember { LyricsSource() }
    val lyrics by produceState<List<Lyric>?>(null, player, model.showsLyrics, playing?.title, playing?.artist) {
        val song = playing
        value = if (player && model.showsLyrics && song != null) {
            withContext(Dispatchers.IO) { lyricsSource.find(song.artist, song.title, song.durationMillis) }
        } else {
            null
        }
    }
    var tab by remember { mutableStateOf(PlayerTab.NowPlaying) }
    var onTabs by remember { mutableStateOf(false) }
    // As on Apple TV, the controls leave after a few idle seconds of playing and any key brings them back.
    var wake by remember { mutableLongStateOf(0L) }
    var controlsShown by remember { mutableStateOf(true) }
    LaunchedEffect(wake, player, playing?.playing) {
        controlsShown = true
        if (player && playing?.playing == true) {
            delay(IDLE_MILLIS)
            controlsShown = false
        }
    }
    val lastSkip = remember { longArrayOf(0L, 0L) }
    var queueIndex by remember { mutableIntStateOf(0) }
    val tabs = tabsFor(playing?.upNext?.isNotEmpty() == true)
    // A tab whose content went (the song changed, the queue emptied) gives way to the song.
    LaunchedEffect(tabs) { if (tab !in tabs) tab = PlayerTab.NowPlaying }
    // The card went from under the focus: back to the app. Between two songs an app can report nothing for a
    // moment, so the player waits a little before it gives the screen up.
    val current by androidx.compose.runtime.rememberUpdatedState(playing)
    LaunchedEffect(playing == null) {
        if (playing != null) return@LaunchedEffect
        delay(PLAYER_GRACE_MILLIS)
        if (current != null) return@LaunchedEffect
        nowOpen = false
        if (player || onNow) {
            player = false
            onNow = false
            runCatching { requesters[model.state.focused]?.requestFocus() }
        }
    }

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

    val sounds = LocalSounds.current
    BackHandler(model.moving == null) {
        sounds.back()
        if (player && onTabs) {
            onTabs = false
        } else if (player && tab != PlayerTab.NowPlaying) {
            tab = PlayerTab.NowPlaying
        } else if (player) {
            player = false
            nowOpen = true
            runCatching { nowButtons[1].requestFocus() }
        } else if (full) {
            wantsFull = false
            runCatching { requesters[state.focused]?.requestFocus() }
        } else if (onShelf || onNow) {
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
        fun focusTile() = runCatching { requesters[state.focused]?.requestFocus() }
        fun focusTop() = runCatching { if (playing != null) nowOpen = true else clock.requestFocus() }
        if (player) {
            val hidden = !controlsShown
            wake = SystemClock.uptimeMillis()
            // With the controls gone, Up and Down only bring them back.
            if (hidden && (dir == Dir.Up || dir == Dir.Down)) return
            val styles = PlayerStyle.entries
            fun style(by: Int) = model.choosePlayerStyle(styles[(styles.indexOf(model.playerStyle) + by).coerceIn(0, styles.lastIndex)])
            if (onTabs) {
                when (dir) {
                    Dir.Left -> tab = tabs[(tabs.indexOf(tab) - 1).coerceAtLeast(0)]
                    Dir.Right -> tab = tabs[(tabs.indexOf(tab) + 1).coerceAtMost(tabs.lastIndex)]
                    Dir.Up, Dir.Down -> onTabs = false
                }
            } else {
                val queue = playing?.upNext.orEmpty()
                when (dir) {
                    Dir.Up -> if (tab == PlayerTab.UpNext && queueIndex > 0) queueIndex-- else onTabs = true
                    Dir.Down -> when {
                        tab == PlayerTab.UpNext && queueIndex < queue.lastIndex -> queueIndex++
                        tab == PlayerTab.Backgrounds -> model.chooseIntensity((model.visualIntensity + 1) % 5)
                        tab == PlayerTab.Lyrics -> model.stepLyrics()
                    }
                    Dir.Left, Dir.Right -> if (tab == PlayerTab.Backgrounds) style(if (dir == Dir.Left) -1 else 1) else playing?.let { song ->
                        val now = SystemClock.uptimeMillis()
                        val forward = dir == Dir.Right
                        // Two presses of the same arrow within half a second: the next (or previous) song.
                        val double = lastSkip[0] == (if (forward) 1L else 2L) && now - lastSkip[1] < DOUBLE_TAP_MILLIS
                        lastSkip[0] = if (double) 0L else if (forward) 1L else 2L
                        lastSkip[1] = now
                        arrowSkip(song, forward, double, SystemClock.elapsedRealtime())
                    }
                }
            }
            return
        }
        if (onNow) {
            // Up opens the player, as it opens full-screen posters; the clock is to the right.
            when (dir) {
                Dir.Up -> player = true
                Dir.Right -> runCatching { if (nowButton < 2) nowButtons[nowButton + 1].requestFocus() else clock.requestFocus() }
                Dir.Left -> runCatching { if (nowButton > 0) nowButtons[nowButton - 1].requestFocus() }
                Dir.Down -> if (style == ShelfStyle.Row) focusCard(card) else focusTile()
            }
            return
        }
        if (full) {
            when (dir) {
                Dir.Left -> { chrome = true; if (card > 0) card-- }
                Dir.Right -> { chrome = true; if (card < shelf.lastIndex) card++ }
                Dir.Down -> chrome = false
                Dir.Up -> { wantsFull = false; focusTop() }
            }
            return
        }
        if (onClock) {
            if (dir == Dir.Down) if (style == ShelfStyle.Row) focusCard(card) else focusTile()
            if (dir == Dir.Left && playing != null) nowOpen = true
            return
        }
        if (onShelf) {
            when (dir) {
                Dir.Left -> if (card > 0) focusCard(card - 1)
                Dir.Right -> if (card < shelf.lastIndex) focusCard(card + 1)
                Dir.Up -> focusTop()
                Dir.Down -> focusTile()
            }
            return
        }
        val index = home.indexOfFirst { it.key == state.focused }
        val next = neighbor(index, dir, model.columns, home.size)
        if (next != null) runCatching { requesters[home[next].key]?.requestFocus() }
        else if (dir == Dir.Up) {
            // On the app that is playing, Up goes straight to what it plays.
            if (playing != null && state.focused == playing.packageName) { focusTop(); return }
            when (style) {
                ShelfStyle.Carousel -> { chrome = true; wantsFull = true }
                ShelfStyle.Row -> focusCard(card.coerceAtMost(shelf.lastIndex))
                ShelfStyle.None -> focusTop()
            }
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
        // Under the full-screen player nothing of Home needs drawing: a layer with no alpha is skipped by the GPU,
        // which is a great deal of work saved on a TV that is short of fill rate.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (player && playing != null) 0f else 1f }) {
        Backdrop(pictured, hero, art?.icon, image, wallpaper = wide ?: wallpaper)
        // The row of cards stands on the plain dark ground, as the grid does.
        Box(Modifier.fillMaxSize().drawBehind { drawRect(GridGround, alpha = if (style == ShelfStyle.Row) 1f else gridness()) })
        // Shade under the words; only there once focus has rested.
        if (style == ShelfStyle.Carousel && !full) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xB3000000))))
        }
        // One tall page, moved as a whole: nothing is laid out again while it scrolls.
        Column(
            Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true)
                .graphicsLayer { translationY = -scrolled.value.dp.toPx(); alpha = if (full) 0f else 1f },
        ) {
            Box(Modifier.fillMaxWidth().height(shelfTop), contentAlignment = Alignment.BottomStart) {
                val owner = pictured?.key
                if (style == ShelfStyle.Carousel) {
                    poster?.let {
                        Lockup(it, pictured?.label.orEmpty(), full = false, Modifier.align(Alignment.BottomStart).padding(start = 45.dp, bottom = 14.dp))
                    }
                    FullScreenHint(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp))
                } else if (style == ShelfStyle.Row && owner != null) {
                    RowShelf(
                        if (shelf.first().watchNext) stringResource(R.string.shelf_continue) else pictured?.label.orEmpty(),
                        shelf, pictureSource,
                        requester = { cards.getOrPut(it) { FocusRequester() } },
                        onFocus = { card = it },
                        onOpen = { model.openPoster(owner, it) },
                        Modifier.padding(bottom = 16.dp).onFocusChanged { onShelf = it.hasFocus },
                    )
                }
            }
            if (state.dock.isNotEmpty()) {
                GlassPanel(if (grid || style == ShelfStyle.Row) plain else glass, Modifier.fillMaxWidth().padding(horizontal = ShelfSide)) {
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
            playing,
            Modifier.align(Alignment.TopEnd).padding(top = 27.dp, end = 26.dp)
                .graphicsLayer { alpha = if (full) 0f else 1f - gridness() }
                .focusRequester(clock)
                .onFocusChanged { onClock = it.hasFocus },
        )
        if (playing != null) {
            val top = Modifier.align(Alignment.TopCenter).padding(top = 16.dp).graphicsLayer { alpha = if (full) 0f else 1f - gridness() }
            if (nowOpen) {
                NowPopup(
                    playing, nowButtons,
                    onFocusChange = { has ->
                        onNow = has
                        popupFocused = has
                        if (has) nowHad = true
                    },
                    onButton = { nowButton = it },
                    modifier = top,
                )
            } else {
                NowPill(playing, top)
            }
        }
        val owner = pictured?.key
        if (full && owner != null) {
            FullScreenShelf(shelf, card.coerceAtMost(shelf.lastIndex), chrome, pictured?.label.orEmpty(), stage, onOpen = { model.openPoster(owner, it) })
        }
        }
        if (player && playing != null) {
            NowScreen(
                playing, model.entry(playing.packageName)?.label ?: playing.packageName, playerRequester,
                model.playerStyle,
                onSelect = {
                    wake = SystemClock.uptimeMillis()
                    when {
                        onTabs -> onTabs = false
                        tab == PlayerTab.Backgrounds -> tab = PlayerTab.NowPlaying
                        tab == PlayerTab.Lyrics && !model.showsLyrics -> model.chooseLyrics(true)
                        tab == PlayerTab.UpNext -> playing.upNext.getOrNull(queueIndex)?.let { playing.controls.skipTo(it.id) }
                        else -> playing.controls.playPause()
                    }
                },
                lyrics = lyrics, tab = tab, onTabs = onTabs, queueIndex = queueIndex, intensity = model.visualIntensity, lyricsOn = model.showsLyrics, lyricsLead = model.lyricsLead,
                controls = controlsShown,
            )
        }
    }

    model.openFolder?.let { folder ->
        FolderDialog(tiles, model.entry(folder)?.label.orEmpty(), model.folderApps(folder), onDismiss = model::closeFolder)
    }

    val menuApp = model.entry(menuFor)
    if (menuApp != null) {
        val key = menuApp.key
        val isFolder = key.startsWith(FOLDER_KEY_PREFIX)
        val canPick = remember { canOpen(context, Intent(Intent.ACTION_GET_CONTENT).setType("image/*")) }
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
                MenuAction.ChangeBackdrop -> listOf(item(label) { pickingFor = key; runCatching { picker.launch("image/*") } })
                MenuAction.ClearBackdrop -> listOf(item(label) { store.clear(key); pictures++ })
                MenuAction.Uninstall -> listOf(item(label, destructive = true) { model.uninstall(key) })
            }
        }
        TileMenu(bounds[key] ?: IntRect.Zero, items, onDismiss = { menuFor = null })
    }
}

private const val REST_MILLIS = 400L
private const val IDLE_MILLIS = 5_000L
private const val PLAYER_GRACE_MILLIS = 1_500L
private const val DOUBLE_TAP_MILLIS = 500L
private val GridGround = Color(0xFF17171A)
private val GridShelf = Color(0xFF454549)

/** The time, top right, as on tvOS. It opens the control panel. */
@Composable
private fun Clock(playing: NowPlaying?, modifier: Modifier) {
    val context = LocalContext.current
    val time by produceState("") {
        while (true) {
            value = DateFormat.getTimeFormat(context).format(Date())
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    var open by remember { mutableStateOf(false) }
    if (open) ControlPanel(time, playing, onClose = { open = false })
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
