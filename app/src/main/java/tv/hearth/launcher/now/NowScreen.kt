package tv.hearth.launcher.now

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.em
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tv.hearth.launcher.R
import tv.hearth.launcher.saver.loadSaverImage
import tv.hearth.launcher.saver.saverImages
import tv.hearth.launcher.ui.Palette
import tv.hearth.launcher.ui.Pressable
import tv.hearth.launcher.ui.Type

/** The views of the player, as the tabs along its top. */
enum class PlayerTab(@androidx.annotation.StringRes val label: Int) {
    NowPlaying(R.string.tab_now_playing),
    Lyrics(R.string.now_lyrics_tab),
    UpNext(R.string.tab_up_next),
    Backgrounds(R.string.now_backgrounds_hint),
}

/** The tabs: the words are always there (so they can be switched on), a queue only if the app shares one. */
fun tabsFor(hasQueue: Boolean): List<PlayerTab> =
    PlayerTab.entries.filter { it != PlayerTab.UpNext || hasQueue }

/**
 * What is playing, full screen, as tvOS shows its player: the artwork large over a moving picture,
 * the song, bars that move with it, how far in, and glass controls. Tabs along the top switch views:
 * the song, its words, what is up next, and a strip of backgrounds to choose from. Which is showing
 * is decided by the caller. OK pauses, left and right skip, holding OK opens the app.
 */
@Composable
fun NowScreen(
    now: NowPlaying,
    appName: String,
    requester: FocusRequester,
    style: PlayerStyle,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    lyrics: List<Lyric>? = null,
    tab: PlayerTab = PlayerTab.NowPlaying,
    /** Focus is on the tabs, not the page. */
    onTabs: Boolean = false,
    /** Which of [NowPlaying.upNext] is highlighted on the Up Next tab. */
    queueIndex: Int = 0,
    /** 0 to 4: how strongly the visuals move; see [intensityGain]. */
    intensity: Int = 2,
    /** Whether lyrics are switched on; the Lyrics tab says so and offers the switch. */
    lyricsOn: Boolean = false,
    /** How early the words are shown, in milliseconds. */
    lyricsLead: Int = 0,
    /** False after a few idle seconds of playing: the controls fade and only the picture and the words remain. */
    controls: Boolean = true,
) {
    val chrome by androidx.compose.animation.core.animateFloatAsState(if (controls) 1f else 0f, androidx.compose.animation.core.tween(450), label = "chrome")
    val fade = Modifier.graphicsLayer { alpha = chrome }
    val tabs = tabsFor(now.upNext.isNotEmpty())
    val context = LocalContext.current
    val art = rememberNowArt(now, 800)
    val colours = rememberColours(art)
    val pulse = rememberPulse(now, lyrics, intensityGain(intensity))
    val seed = remember(now.title, now.artist) { (now.title + now.artist).hashCode().let { if (it < 0) -it else it } }
    val photo by produceState<Bitmap?>(null, seed) {
        value = withContext(Dispatchers.IO) {
            val names = saverImages(context)
            names.getOrNull(seed % names.size.coerceAtLeast(1))?.let { loadSaverImage(context, it) }
        }
    }
    Pressable(
        onSelect, modifier.fillMaxSize(),
        onLongClick = now.controls::open, focusRequester = requester, focusedScale = 1f,
        label = stringResource(R.string.now_playing, now.title),
    ) {
        PlayerBackground(style, art, photo, seed, now.playing, animated = true, colours = colours, pulse = pulse, calm = tab != PlayerTab.NowPlaying,
            beside = lyricsOn, lyrics = lyrics, position = { heardPositionAt(now.positionMillis, now.updatedAt, now.speed, now.playing, now.durationMillis, SystemClock.elapsedRealtime()) },
            seconds = ((now.durationMillis ?: 0L) / 1000).toInt().coerceIn(0, 3_600))
        when (tab) {
            PlayerTab.Backgrounds -> {
                Tile(colours, 28.dp, fade.align(Alignment.TopEnd).padding(top = 70.dp, end = 34.dp).width(214.dp)) {
                    Compact(now, art, seed, colours, pulse)
                }
                Tile(colours, 20.dp, fade.align(Alignment.BottomStart).padding(start = 40.dp, end = 40.dp, bottom = 168.dp)) {
                    Rail(now, colours, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp))
                }
                Strip(style, art, photo, seed, now.playing, colours, fade.align(Alignment.BottomStart).padding(start = 40.dp, bottom = 22.dp))
                IntensityDots(intensity, colours, fade.align(Alignment.BottomEnd).padding(end = 40.dp, bottom = 128.dp))
            }
            PlayerTab.Lyrics -> {
                when {
                    lyrics != null -> LyricsPage(now, art, lyrics, colours, lyricsLead)
                    !lyricsOn -> LyricsNote(now, art, stringResource(R.string.now_lyrics_off_title), stringResource(R.string.now_lyrics_off_body))
                    else -> LyricsNote(now, art, stringResource(R.string.now_lyrics_none_title), stringResource(R.string.now_lyrics_none_body))
                }
                LyricsSwitch(lyricsOn, lyricsLead, colours, fade.align(Alignment.TopEnd).padding(top = 78.dp, end = 48.dp))
                Transport(now, colours, fade.align(Alignment.BottomCenter))
            }
            PlayerTab.UpNext -> {
                UpNextPage(now, art, queueIndex.coerceIn(0, (now.upNext.size - 1).coerceAtLeast(0)), onTabs, colours)
                Transport(now, colours, fade.align(Alignment.BottomCenter))
            }
            PlayerTab.NowPlaying -> {
                if (style == PlayerStyle.Marble || style == PlayerStyle.Lumen) {
                    MarbleInfo(now, appName, art)
                    // The words down the left, under the title: the run keeps clear of them (see MarbleWorld.beside).
                    // Lumen has them on its wall.
                    if (lyrics != null && style != PlayerStyle.Lumen) Lyrics(now, lyrics, colours, lyricsLead, Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 186.dp).width(344.dp).height(244.dp), small = true)
                } else InfoPage(now, appName, art, seed, colours, pulse)
                Transport(now, colours, fade.align(Alignment.BottomCenter))
            }
        }
        TabBar(tabs, tab, onTabs, colours, fade.align(Alignment.TopCenter).padding(top = 16.dp))
    }
}

/** How much each intensity step scales the movement. */
fun intensityGain(step: Int): Float = floatArrayOf(0.45f, 0.75f, 1f, 1.3f, 1.7f)[step.coerceIn(0, 4)]

/** Five dots for the intensity, with the one chosen lit; Down on the Backgrounds tab steps it. */
@Composable
private fun IntensityDots(step: Int, colours: NowColours, modifier: Modifier) {
    Row(
        modifier.liquidGlass(Dp.Infinity, colours.accent).padding(horizontal = 18.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(stringResource(R.string.now_intensity), Modifier.padding(end = 6.dp), style = Type.Caption.copy(color = Color.White))
        for (i in 0..4) {
            Box(Modifier.size((6 + i * 2).dp).clip(CircleShape).background(if (i <= step) Color.White else Color(0x40FFFFFF)))
        }
    }
}

/** A bento tile: a piece of liquid glass that holds one thing. */
@Composable
internal fun Tile(colours: NowColours, corner: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // Its own texture: the layers of glass are painted once, then only placed over the moving picture.
    Box(modifier.liquidGlass(corner, colours.accent)) { content() }
}

/** The views along the top, in a glass capsule; the one showing is a white plate. */
@Composable
private fun TabBar(tabs: List<PlayerTab>, current: PlayerTab, focused: Boolean, colours: NowColours, modifier: Modifier) {
    Row(
        modifier.liquidGlass(Dp.Infinity, colours.accent).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        tabs.forEach { tab ->
            val chosen = tab == current
            BasicText(
                stringResource(tab.label),
                Modifier.clip(RoundedCornerShape(50))
                    .background(if (chosen) (if (focused) Color.White else Color(0xB8FFFFFF)) else Color.Transparent)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                style = Type.Caption.copy(color = if (chosen) Palette.PlateText else Color(0xE6FFFFFF), fontSize = 13.sp),
                maxLines = 1,
            )
        }
    }
}

/** The songs after this one; OK on one plays it. */
@Composable
private fun BoxScope.UpNextPage(now: NowPlaying, art: Bitmap?, index: Int, onTabs: Boolean, colours: NowColours) {
    Row(
        Modifier.align(Alignment.TopStart).padding(start = 48.dp, end = 48.dp, top = 76.dp),
        horizontalArrangement = Arrangement.spacedBy(34.dp),
    ) {
        Column(Modifier.width(220.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Cover(art, 220.dp)
            BasicText(titleParts(now.title).first, Modifier.padding(top = 12.dp), style = Type.Headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(now.artist, style = Type.Callout, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.weight(1f).height(292.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val from = (index - 3).coerceAtLeast(0)
            now.upNext.drop(from).take(5).forEachIndexed { n, entry ->
                val chosen = from + n == index && !onTabs
                Column(
                    Modifier.fillMaxWidth().then(if (chosen) Modifier.liquidGlass(20.dp, colours.accent, lit = true, shade = 0.1f) else Modifier)
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    BasicText(entry.title, style = Type.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (entry.artist.isNotEmpty()) BasicText(entry.artist, style = Type.Callout, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * With the marble run behind, the song is a small card in the corner and the scene gets the screen. It must stay inside
 * the corner [MarbleWorld] keeps clear, which ends at TITLE_EDGE and TITLE_BOTTOM.
 */
@Composable
private fun BoxScope.MarbleInfo(now: NowPlaying, appName: String, art: Bitmap?) {
    Row(
        Modifier.align(Alignment.TopStart).padding(start = 40.dp, top = 72.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(art, 96.dp)
        Column(Modifier.width(194.dp)) {
            Chip(appName)
            val (name, detail) = titleParts(now.title)
            BasicText(name, Modifier.padding(top = 6.dp), style = Type.Hero.copy(fontSize = 24.sp, lineHeight = 26.sp, letterSpacing = (-0.03).em), maxLines = 2, overflow = TextOverflow.Ellipsis)
            detail?.let { BasicText(it, Modifier.padding(top = 2.dp), style = Type.Callout.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            BasicText(now.artist, style = Type.Title.copy(color = Color(0xE6FFFFFF), fontSize = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun BoxScope.InfoPage(now: NowPlaying, appName: String, art: Bitmap?, seed: Int, colours: NowColours, pulse: Pulse) {
    // Layers, back to front: the mesh, the bars rising from the foot of the screen, the words, the glass controls.
    Bars(
        seed, now.playing, colours,
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(230.dp).padding(horizontal = 24.dp),
        count = 56, pulse = pulse, alpha = 0.5f,
    )
    Row(
        Modifier.align(Alignment.TopStart).padding(start = 48.dp, end = 48.dp, top = 76.dp),
        horizontalArrangement = Arrangement.spacedBy(34.dp),
    ) {
        Cover(art, 268.dp)
        Column(Modifier.weight(1f).height(268.dp), verticalArrangement = Arrangement.Center) {
            Chip(appName)
            val (name, detail) = titleParts(now.title)
            BasicText(
                name, Modifier.padding(top = 12.dp),
                style = (if (name.length > 28) Type.Hero.copy(fontSize = 40.sp, lineHeight = 43.sp) else Type.Hero.copy(fontSize = 54.sp, lineHeight = 56.sp)).copy(letterSpacing = (-0.035).em),
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            detail?.let { BasicText(it, Modifier.padding(top = 4.dp), style = Type.Title.copy(color = Color(0xCCFFFFFF), fontSize = 21.sp), maxLines = 2, overflow = TextOverflow.Ellipsis) }
            BasicText(now.artist, Modifier.padding(top = 6.dp), style = Type.Title.copy(color = Color(0xE6FFFFFF), fontSize = 26.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            now.album?.let { BasicText(it, Modifier.padding(top = 2.dp), style = Type.Callout.copy(fontSize = 18.sp), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
internal fun Cover(art: Bitmap?, size: Dp) {
    val shape = RoundedCornerShape(size / 8)
    Box(Modifier.size(size).shadow(26.dp, shape).clip(shape).background(Color(0x22FFFFFF))) {
        art?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Box(Modifier.fillMaxSize().drawBehind {
            drawRoundRect(
                androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xA6FFFFFF), Color(0x14FFFFFF))),
                cornerRadius = CornerRadius(size.toPx() / 8), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()),
            )
        })
    }
}

@Composable
private fun Chip(appName: String) {
    BasicText(
        appName,
        Modifier.clip(RoundedCornerShape(50)).background(Color(0x38FFFFFF)).padding(horizontal = 12.dp, vertical = 3.dp),
        style = Type.Caption.copy(color = Color.White, fontSize = 12.sp), maxLines = 1,
    )
}

/** Progress and the controls, in one tile at the foot. */
@Composable
private fun Transport(now: NowPlaying, colours: NowColours, modifier: Modifier) {
    // One capsule of liquid glass holds the whole player: the three controls, then the progress.
    Tile(colours, Dp.Infinity, modifier.padding(bottom = 30.dp).width(900.dp).height(76.dp)) {
        Row(
            Modifier.fillMaxSize().padding(start = 14.dp, end = 30.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlButton(R.drawable.ic_next, 18.dp, Modifier.size(44.dp), rotate = 180f, plate = false)
            ControlButton(if (now.playing) R.drawable.ic_pause else R.drawable.ic_play, 24.dp, Modifier.size(52.dp), lit = true)
            ControlButton(R.drawable.ic_next, 18.dp, Modifier.size(44.dp), plate = false)
            Rail(now, colours, Modifier.weight(1f).padding(start = 16.dp))
        }
    }
}

/** A control on a tile: a pale pill; the main one a white plate with a dark mark, as tvOS draws focus. */
@Composable
internal fun ControlButton(icon: Int, glyph: Dp, modifier: Modifier, rotate: Float = 0f, lit: Boolean = false, plate: Boolean = true) {
    Box(
        modifier.clip(RoundedCornerShape(50)).background(if (lit) Color(0xEBFFFFFF) else if (plate) Color(0x2EFFFFFF) else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(icon), null, Modifier.size(glyph).rotate(rotate),
            colorFilter = if (lit) androidx.compose.ui.graphics.ColorFilter.tint(Palette.PlateText) else null,
        )
    }
}

/** Time gone, a bar with a knob, time left. Only this part changes each second. */
@Composable
internal fun Rail(now: NowPlaying, colours: NowColours, modifier: Modifier) {
    val clock = rememberNowClock(now)
    val duration = now.durationMillis
    val at = positionAt(now.positionMillis, now.updatedAt, now.speed, now.playing, duration, clock)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(clockText(at), style = Type.Callout.copy(color = Color(0xCCFFFFFF)))
        Box(
            Modifier.weight(1f).height(16.dp).drawBehind {
                val y = size.height / 2
                val track = 4.dp.toPx()
                drawRoundRect(Color(0x40FFFFFF), Offset(0f, y - track / 2), Size(size.width, track), CornerRadius(track / 2))
                val done = duration?.let { (at.toFloat() / it).coerceIn(0f, 1f) } ?: 0f
                // The part played takes the cover's colours, ending in its brightest.
                drawRoundRect(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.85f), colours.accent), 0f, (size.width * done).coerceAtLeast(1f)),
                    Offset(0f, y - track / 2), Size(size.width * done, track), CornerRadius(track / 2),
                )
                if (duration != null) drawCircle(Color.White, 7.dp.toPx(), Offset(size.width * done, y))
            },
        )
        BasicText(duration?.let { "-" + clockText(it - at) } ?: "", style = Type.Callout.copy(color = Color(0xCCFFFFFF)))
    }
}

/** What a small glass tile shows while the backgrounds are being chosen. */
@Composable
private fun Compact(now: NowPlaying, art: Bitmap?, seed: Int, colours: NowColours, pulse: Pulse) {
    Column(
        Modifier.padding(16.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Cover(art, 110.dp)
        BasicText(titleParts(now.title).first, Modifier.padding(top = 8.dp), style = Type.Headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicText(now.artist, style = Type.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Bars(seed, now.playing, colours, Modifier.padding(top = 6.dp).fillMaxWidth().height(24.dp), count = 30, pulse = pulse)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ControlButton(R.drawable.ic_next, 11.dp, Modifier.size(width = 44.dp, height = 28.dp), rotate = 180f)
            ControlButton(if (now.playing) R.drawable.ic_pause else R.drawable.ic_play, 16.dp, Modifier.size(36.dp), lit = true)
            ControlButton(R.drawable.ic_next, 11.dp, Modifier.size(width = 44.dp, height = 28.dp))
        }
    }
}

/** The choices of moving background, each a still of what it looks like; the one in use is ringed. */
@Composable
private fun Strip(current: PlayerStyle, art: Bitmap?, photo: Bitmap?, seed: Int, playing: Boolean, colours: NowColours, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PlayerStyle.entries.forEach { style ->
            val chosen = style == current
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val shape = RoundedCornerShape(16.dp)
                Box(
                    Modifier.size(width = 118.dp, height = 70.dp).clip(shape).drawBehind {
                        if (chosen) drawRoundRect(Color.White, cornerRadius = CornerRadius(16.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
                    }.padding(if (chosen) 3.dp else 0.dp).clip(shape),
                ) {
                    // Drawn once into its own texture: the TV only has to place it, not paint it, each frame.
                    Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }) {
                        PlayerBackground(style, art, photo, seed, playing, animated = false, colours = colours)
                    }
                }
                BasicText(
                    stringResource(style.label), Modifier.padding(top = 6.dp),
                    style = Type.Caption.copy(color = if (chosen) Color.White else Color(0xB3FFFFFF)),
                )
            }
        }
    }
}

/** Where the words would be: why there are none, and what to press. */
@Composable
private fun BoxScope.LyricsNote(now: NowPlaying, art: Bitmap?, title: String, body: String) {
    Row(
        Modifier.align(Alignment.TopStart).padding(start = 48.dp, end = 48.dp, top = 76.dp),
        horizontalArrangement = Arrangement.spacedBy(36.dp),
    ) {
        Column(Modifier.width(176.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Cover(art, 176.dp)
            BasicText(titleParts(now.title).first, Modifier.padding(top = 12.dp), style = Type.Headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(now.artist, style = Type.Callout, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.weight(1f).height(292.dp), verticalArrangement = Arrangement.Center) {
            BasicText(title, style = Type.Hero.copy(fontSize = 44.sp, lineHeight = 47.sp, letterSpacing = (-0.03).em))
            BasicText(body, Modifier.padding(top = 10.dp).width(560.dp), style = Type.Callout.copy(fontSize = 20.sp, lineHeight = 27.sp))
        }
    }
}

/** A small glass capsule that says whether lyrics are on; Down on this tab (or OK, when off) switches it. */
@Composable
private fun LyricsSwitch(on: Boolean, lead: Int, colours: NowColours, modifier: Modifier) {
    Row(
        modifier.liquidGlass(Dp.Infinity, colours.accent, lit = on).padding(horizontal = 18.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(if (on) Color.White else Color(0x59FFFFFF)))
        BasicText(stringResource(if (on) R.string.now_lyrics_on else R.string.now_lyrics_off), style = Type.Caption.copy(color = Color.White))
        if (on) {
            val seconds = java.text.NumberFormat.getInstance().apply { maximumFractionDigits = 2 }.format(lead / 1000.0)
            BasicText(stringResource(R.string.now_lyrics_lead, seconds), style = Type.Caption.copy(color = Color(0xCCFFFFFF)))
        }
        BasicText(stringResource(R.string.now_lyrics_switch_hint), style = Type.Caption.copy(color = Color(0x99FFFFFF)))
    }
}

/** The words: one line at a time, large at the top of the tile, lit word by word as it is sung. */
@Composable
private fun BoxScope.LyricsPage(now: NowPlaying, art: Bitmap?, lyrics: List<Lyric>, colours: NowColours, lead: Int) {
    Row(
        Modifier.align(Alignment.TopStart).padding(start = 48.dp, end = 48.dp, top = 76.dp),
        horizontalArrangement = Arrangement.spacedBy(36.dp),
    ) {
        Column(Modifier.width(176.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Cover(art, 176.dp)
            BasicText(titleParts(now.title).first, Modifier.padding(top = 12.dp), style = Type.Headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(now.artist, style = Type.Callout, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Lyrics(now, lyrics, colours, lead, Modifier.weight(1f).height(292.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.animation.ExperimentalAnimationApi::class)
@Composable
private fun Lyrics(now: NowPlaying, lines: List<Lyric>, colours: NowColours, lead: Int, modifier: Modifier, small: Boolean = false) {
    // Beside a picture the words take a narrow column, at a size still read from a sofa.
    val scale = if (small) 0.6f else 1f
    var index by remember(lines) { mutableIntStateOf(-1) }
    var position by remember(lines) { mutableLongStateOf(0L) }
    // Wake often while a line is being sung, so the words light on time; the line changes on its own beat.
    LaunchedEffect(lines, now, lead) {
        while (true) {
            position = heardPositionAt(now.positionMillis, now.updatedAt, now.speed, now.playing, now.durationMillis, SystemClock.elapsedRealtime()) + lead
            val before = index
            index = lineAt(lines, position)
            // Developer aid: `setprop log.tag.HearthSync DEBUG` logs each line change with the clock, to line up against hits.
            if (index != before && android.util.Log.isLoggable("HearthSync", android.util.Log.DEBUG)) {
                android.util.Log.d("HearthSync", "line=$index at=${lines.getOrNull(index)?.atMillis} pos=$position up=${SystemClock.uptimeMillis()}")
            }
            if (!now.playing) break
            delay(70)
        }
    }
    androidx.compose.animation.AnimatedContent(
        // Small, the words stand in from the edges, so that their glow is not cut off there.
        targetState = index, modifier = modifier.clipToBounds().then(if (small) Modifier.padding(horizontal = 22.dp, vertical = 20.dp) else Modifier), label = "line",
        transitionSpec = {
            (androidx.compose.animation.slideInVertically(tween(520, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { it / 5 } +
                androidx.compose.animation.fadeIn(tween(420)) +
                androidx.compose.animation.scaleIn(tween(520), initialScale = 0.96f, transformOrigin = TransformOrigin(0f, 0f))) togetherWith
                (androidx.compose.animation.slideOutVertically(tween(380)) { -it / 6 } + androidx.compose.animation.fadeOut(tween(260)))
        },
    ) { at ->
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val line = lines.getOrNull(at)
            val text = line?.text.orEmpty()
            if (line == null) {
                BasicText("\u266A", style = LyricStyle(54.sp * scale).copy(color = Color(0x66FFFFFF)))
            } else if (text.isEmpty()) {
                BasicText("\u266A \u266A \u266A", style = LyricStyle(54.sp * scale).copy(color = Color(0x80FFFFFF)))
            } else {
                val words = text.split(' ').filter { it.isNotBlank() }
                val starts = remember(line) { wordStarts(words, line.atMillis, lines.getOrNull(at + 1)?.atMillis) }
                val size = when { text.length > 70 -> 36.sp; text.length > 44 -> 44.sp; else -> 54.sp } * scale
                FlowRow(horizontalArrangement = Arrangement.spacedBy(size.value.dp * 0.28f), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    words.forEachIndexed { n, word ->
                        val lit by animateFloatAsState(if (position >= starts[n]) 1f else 0f, tween(220), label = "word")
                        // Sung words go white and glow in the cover's colour; the rest wait, tinted by it.
                        val waiting = androidx.compose.ui.graphics.lerp(if (small) colours.accent else colours.second, Color.White, if (small) 0.45f else 0.35f).copy(alpha = 0.5f)
                        BasicText(
                            word,
                            Modifier.graphicsLayer { val pop = 1f + 0.035f * lit; scaleX = pop; scaleY = pop; transformOrigin = TransformOrigin(0.5f, 1f) },
                            style = LyricStyle(size).copy(
                                color = androidx.compose.ui.graphics.lerp(waiting, Color.White, lit),
                                shadow = androidx.compose.ui.graphics.Shadow(colours.accent.copy(alpha = (if (small) 0.6f else 0.85f) * lit), Offset.Zero, 26f * scale * lit),
                            ),
                        )
                    }
                }
            }
            // What comes next, close under it and much smaller.
            lines.drop(at + 1).take(2).forEachIndexed { n, next ->
                BasicText(
                    next.text.ifEmpty { "\u266A" },
                    style = LyricStyle((if (n == 0) 26.sp else 22.sp) * (if (small) 0.7f else 1f)).copy(color = Color.White.copy(alpha = if (n == 0) 0.58f else 0.32f), fontWeight = androidx.compose.ui.text.font.FontWeight.W700),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun LyricStyle(size: androidx.compose.ui.unit.TextUnit) =
    Type.Hero.copy(fontSize = size, lineHeight = size * 1.04f, letterSpacing = (-0.035).em)

@Composable
internal fun rememberColours(art: Bitmap?): NowColours = remember(art) { art?.let { coloursOf(sampleOf(it)) } ?: NowColours.Neutral }

/** What the visuals follow: the measured music, while it plays and Hearth may listen; else the lyrics' liveliness. */
@Composable
internal fun rememberPulse(now: NowPlaying, lyrics: List<Lyric>?, gain: Float = 1f): Pulse {
    val context = androidx.compose.ui.platform.LocalContext.current
    val drawn = rememberEnergy(now, lyrics)
    val levels = remember { Listening.levels(context) }
    androidx.compose.runtime.DisposableEffect(now.playing) {
        if (now.playing) Listening.acquire(context)
        onDispose { if (now.playing) Listening.release() }
    }
    return remember(levels, gain) { Pulse(levels, drawn, gain) }
}

/** How lively the song is, smoothed; read it where it is drawn. From the lyrics where there are any. */
@Composable
internal fun rememberEnergy(now: NowPlaying, lyrics: List<Lyric>?): () -> Float {
    val target by produceState(0.8f, now, lyrics) {
        while (true) {
            val at = positionAt(now.positionMillis, now.updatedAt, now.speed, now.playing, now.durationMillis, SystemClock.elapsedRealtime())
            value = if (lyrics == null) 0.8f else energyAt(lyrics, at)
            if (!now.playing) break
            delay(400)
        }
    }
    val smooth = animateFloatAsState(target, androidx.compose.animation.core.tween(700), label = "energy")
    return { smooth.value }
}
