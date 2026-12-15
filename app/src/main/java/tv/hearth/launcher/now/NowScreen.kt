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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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

/** Only the tabs that have something to show: words if found, a queue if the app shares one. */
fun tabsFor(hasLyrics: Boolean, hasQueue: Boolean): List<PlayerTab> =
    PlayerTab.entries.filter { (it != PlayerTab.Lyrics || hasLyrics) && (it != PlayerTab.UpNext || hasQueue) }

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
) {
    val tabs = tabsFor(lyrics != null, now.upNext.isNotEmpty())
    val context = LocalContext.current
    val art = rememberNowArt(now, 800)
    val frost = remember(art) { art?.let { BitmapShader(it.frost(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) } }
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
        PlayerBackground(style, art, photo, seed, now.playing, animated = true)
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0x80000000))))
        when (tab) {
            PlayerTab.Backgrounds -> {
                Compact(now, art, frost, seed, Modifier.align(Alignment.TopEnd).padding(top = 70.dp, end = 34.dp))
                Rail(now, Modifier.align(Alignment.BottomStart).padding(start = 48.dp, end = 48.dp, bottom = 168.dp))
                Strip(style, art, photo, seed, now.playing, Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 22.dp))
            }
            PlayerTab.Lyrics -> {
                if (lyrics != null) LyricsPage(now, art, lyrics)
                Transport(now, frost, Modifier.align(Alignment.BottomCenter))
            }
            PlayerTab.UpNext -> {
                UpNextPage(now, art, queueIndex.coerceIn(0, (now.upNext.size - 1).coerceAtLeast(0)), onTabs)
                Transport(now, frost, Modifier.align(Alignment.BottomCenter))
            }
            PlayerTab.NowPlaying -> {
                InfoPage(now, appName, art, seed)
                Transport(now, frost, Modifier.align(Alignment.BottomCenter))
            }
        }
        TabBar(tabs, tab, onTabs, frost, Modifier.align(Alignment.TopCenter).padding(top = 16.dp))
    }
}

/** The views along the top, in a glass capsule; the one showing is a white plate. */
@Composable
private fun TabBar(tabs: List<PlayerTab>, current: PlayerTab, focused: Boolean, frost: BitmapShader?, modifier: Modifier) {
    Row(
        modifier.frosted(frost, Dp.Infinity, tint = Color(0x33000000)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        tabs.forEach { tab ->
            val chosen = tab == current
            BasicText(
                stringResource(tab.label),
                Modifier.clip(RoundedCornerShape(50))
                    .background(if (chosen) (if (focused) Color.White else Color(0xB3FFFFFF)) else Color.Transparent)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                style = Type.Caption.copy(
                    color = if (chosen) Palette.PlateText else Color(0xE6FFFFFF), fontSize = 13.sp,
                ),
                maxLines = 1,
            )
        }
    }
}

/** The songs after this one; OK on one plays it. */
@Composable
private fun BoxScope.UpNextPage(now: NowPlaying, art: Bitmap?, index: Int, onTabs: Boolean) {
    Row(
        Modifier.align(Alignment.TopStart).padding(start = 56.dp, end = 56.dp, top = 76.dp),
        horizontalArrangement = Arrangement.spacedBy(44.dp),
    ) {
        Column(Modifier.width(200.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Cover(art, 200.dp)
            BasicText(now.title, Modifier.padding(top = 12.dp), style = Type.Headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(now.artist, style = Type.Callout, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val from = (index - 3).coerceAtLeast(0)
            now.upNext.drop(from).take(6).forEachIndexed { n, entry ->
                val chosen = from + n == index && !onTabs
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (chosen) Color(0x40FFFFFF) else Color.Transparent).padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    BasicText(entry.title, style = Type.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (entry.artist.isNotEmpty()) BasicText(entry.artist, style = Type.Callout, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun BoxScope.InfoPage(now: NowPlaying, appName: String, art: Bitmap?, seed: Int) {
    Row(
        Modifier.align(Alignment.TopStart).padding(start = 56.dp, end = 56.dp, top = 76.dp),
        horizontalArrangement = Arrangement.spacedBy(36.dp),
    ) {
        Cover(art, 236.dp)
        Column(Modifier.weight(1f).height(236.dp), verticalArrangement = Arrangement.Top) {
            Chip(appName)
            BasicText(now.title, Modifier.padding(top = 10.dp), style = Type.Hero, maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(now.artist, style = Type.LargeTitle.copy(color = Color(0xCCFFFFFF)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            now.album?.let { BasicText(it, Modifier.padding(top = 2.dp), style = Type.Callout, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
                Bars(seed, now.playing, Modifier.fillMaxWidth().height(86.dp), count = 56)
            }
        }
    }
}

@Composable
internal fun Cover(art: Bitmap?, size: Dp) {
    val shape = RoundedCornerShape(size / 9)
    Box(Modifier.size(size).shadow(30.dp, shape).clip(shape).background(Color(0x22FFFFFF))) {
        art?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Box(Modifier.fillMaxSize().drawBehind {
            drawRoundRect(
                androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0x99FFFFFF), Color(0x14FFFFFF))),
                cornerRadius = CornerRadius(size.toPx() / 9), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()),
            )
        })
    }
}

@Composable
private fun Chip(appName: String) {
    BasicText(
        appName,
        Modifier.clip(RoundedCornerShape(50)).background(Color(0x38FFFFFF)).padding(horizontal = 12.dp, vertical = 4.dp),
        style = Type.Caption.copy(color = Color.White, fontSize = 12.sp), maxLines = 1,
    )
}

/** Progress and the controls, drawn as glass. */
@Composable
private fun Transport(now: NowPlaying, frost: BitmapShader?, modifier: Modifier) {
    Column(modifier.padding(start = 48.dp, end = 48.dp, bottom = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Rail(now, Modifier.fillMaxWidth())
        Row(
            Modifier.padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassButton(R.drawable.ic_next, 18.dp, Modifier.size(width = 84.dp, height = 46.dp), frost, rotate = 180f)
            GlassButton(if (now.playing) R.drawable.ic_pause else R.drawable.ic_play, 30.dp, Modifier.size(70.dp), frost, lit = true)
            GlassButton(R.drawable.ic_next, 18.dp, Modifier.size(width = 84.dp, height = 46.dp), frost)
        }
    }
}

@Composable
internal fun GlassButton(icon: Int, glyph: Dp, modifier: Modifier, frost: BitmapShader?, rotate: Float = 0f, lit: Boolean = false) {
    Box(modifier.frosted(frost, Dp.Infinity, lit = lit, tint = Color(0x2EFFFFFF)), contentAlignment = Alignment.Center) {
        Image(painterResource(icon), null, Modifier.size(glyph).rotate(rotate))
    }
}

/** Time gone, a bar with a knob, time left. Only this part changes each second. */
@Composable
internal fun Rail(now: NowPlaying, modifier: Modifier) {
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
                drawRoundRect(Color(0xF2FFFFFF), Offset(0f, y - track / 2), Size(size.width * done, track), CornerRadius(track / 2))
                if (duration != null) drawCircle(Color.White, 7.dp.toPx(), Offset(size.width * done, y))
            },
        )
        BasicText(duration?.let { "-" + clockText(it - at) } ?: "", style = Type.Callout.copy(color = Color(0xCCFFFFFF)))
    }
}

/** What a small glass card shows while the backgrounds are being chosen. */
@Composable
private fun Compact(now: NowPlaying, art: Bitmap?, frost: BitmapShader?, seed: Int, modifier: Modifier) {
    Column(
        modifier.width(210.dp).frosted(frost, 26.dp, tint = Color(0x40000000)).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Cover(art, 110.dp)
        BasicText(now.title, Modifier.padding(top = 8.dp), style = Type.Headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicText(now.artist, style = Type.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Bars(seed, now.playing, Modifier.padding(top = 6.dp).fillMaxWidth().height(24.dp), count = 30)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassButton(R.drawable.ic_next, 11.dp, Modifier.size(width = 44.dp, height = 28.dp), frost, rotate = 180f)
            GlassButton(if (now.playing) R.drawable.ic_pause else R.drawable.ic_play, 16.dp, Modifier.size(38.dp), frost, lit = true)
            GlassButton(R.drawable.ic_next, 11.dp, Modifier.size(width = 44.dp, height = 28.dp), frost)
        }
    }
}

/** The choices of moving background, each a still of what it looks like; the one in use is ringed. */
@Composable
private fun Strip(current: PlayerStyle, art: Bitmap?, photo: Bitmap?, seed: Int, playing: Boolean, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        PlayerStyle.entries.forEach { style ->
            val chosen = style == current
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val shape = RoundedCornerShape(12.dp)
                Box(
                    Modifier.size(width = 160.dp, height = 90.dp).clip(shape).drawBehind {
                        if (chosen) drawRoundRect(Color.White, cornerRadius = CornerRadius(12.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
                    }.padding(if (chosen) 3.dp else 0.dp).clip(shape),
                ) {
                    PlayerBackground(style, art, photo, seed, playing, animated = false)
                }
                BasicText(
                    stringResource(style.label), Modifier.padding(top = 6.dp),
                    style = Type.Caption.copy(color = if (chosen) Color.White else Color(0xB3FFFFFF)),
                )
            }
        }
    }
}

private val Slot = 96.dp
private val Viewport = 300.dp

/** The words: the line being sung large and white, the rest smaller and dimmed, drifting up. */
@Composable
private fun BoxScope.LyricsPage(now: NowPlaying, art: Bitmap?, lyrics: List<Lyric>) {
    Row(
        Modifier.align(Alignment.TopStart).padding(start = 56.dp, end = 56.dp, top = 66.dp),
        horizontalArrangement = Arrangement.spacedBy(44.dp),
    ) {
        Column(Modifier.width(210.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Cover(art, 210.dp)
            BasicText(now.title, Modifier.padding(top = 12.dp), style = Type.Headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(now.artist, style = Type.Callout, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Lyrics(now, lyrics, Modifier.weight(1f))
    }
}

@Composable
private fun Lyrics(now: NowPlaying, lines: List<Lyric>, modifier: Modifier) {
    var index by remember(lines) { mutableIntStateOf(-1) }
    // Wake when the next line starts, not once a second: a line is never late by more than a frame.
    LaunchedEffect(lines, now) {
        while (true) {
            val at = positionAt(now.positionMillis, now.updatedAt, now.speed, now.playing, now.durationMillis, SystemClock.elapsedRealtime())
            index = lineAt(lines, at)
            if (!now.playing) break
            val next = lines.getOrNull(index + 1)?.atMillis
            delay(if (next == null) 1_000 else ((next - at) / now.speed.coerceAtLeast(0.1f)).toLong().coerceIn(40, 1_000))
        }
    }
    val centred by animateFloatAsState(index.coerceAtLeast(0).toFloat(), spring(stiffness = 110f, dampingRatio = 1f), label = "lyrics")
    Row(modifier.height(Viewport), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
        // The rail with a dot at the line being sung, as tvOS marks it.
        Box(Modifier.width(10.dp).fillMaxSize().drawBehind {
            drawRoundRect(Color(0x33FFFFFF), Offset(size.width / 2 - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height), CornerRadius(1.dp.toPx()))
            drawCircle(Color.White, 5.dp.toPx(), Offset(size.width / 2, size.height / 2))
        })
        Box(Modifier.weight(1f).fillMaxSize().clipToBounds()) {
            val first = (index - 4).coerceAtLeast(0)
            val last = (index + 4).coerceAtMost(lines.lastIndex)
            for (i in first..last) {
                val sung = i == index
                val scale by animateFloatAsState(if (sung) 1f else 0.6f, label = "scale")
                val strength by animateFloatAsState(if (sung) 1f else if (kotlin.math.abs(i - index) <= 1) 0.5f else 0.24f, label = "strength")
                BasicText(
                    lines[i].text.ifEmpty { "♪" },
                    Modifier.fillMaxWidth().height(Slot).graphicsLayer {
                        translationY = (Viewport / 2 - Slot / 2 + Slot * (i - centred) * 0.82f).toPx()
                        scaleX = scale; scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        alpha = strength
                    }.wrapContentHeight(Alignment.CenterVertically),
                    style = Type.Hero.copy(fontSize = 38.sp, lineHeight = 42.sp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
