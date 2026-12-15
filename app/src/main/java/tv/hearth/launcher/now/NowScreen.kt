package tv.hearth.launcher.now

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import android.graphics.Matrix
import android.graphics.Shader
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.hearth.launcher.R
import tv.hearth.launcher.shelf.ProgressBar
import tv.hearth.launcher.ui.Palette
import tv.hearth.launcher.ui.Pressable
import tv.hearth.launcher.ui.Type

/**
 * What is playing, full screen, as tvOS shows its player: the artwork large and sharp on a field
 * of its own colours, the song, how far in, and the controls. OK pauses, left and right skip, and
 * holding OK opens the app. The colour field is the artwork shrunk to a few pixels and stretched
 * back, so it is one small picture per song and nothing moves.
 */
@Composable
fun NowScreen(
    now: NowPlaying,
    appName: String,
    requester: FocusRequester,
    modifier: Modifier = Modifier,
    /** Timed lyrics, when they were found; [lyricsView] puts them on screen. */
    lyrics: List<Lyric>? = null,
    lyricsView: Boolean = false,
) {
    val art = rememberNowArt(now, 800)
    val frost = remember(art) { art?.let { BitmapShader(it.frost(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) } }
    val matrix = remember { Matrix() }
    Pressable(
        now.controls::playPause, modifier.fillMaxSize(),
        onLongClick = now.controls::open, focusRequester = requester, focusedScale = 1f,
        label = stringResource(R.string.now_playing, now.title),
    ) {
        Box(
            Modifier.fillMaxSize().drawBehind {
                if (frost != null) {
                    matrix.setScale(size.width / FROST, size.height / FROST)
                    frost.setLocalMatrix(matrix)
                    drawRect(ShaderBrush(frost))
                } else {
                    drawRect(Color(0xFF2A2A2E))
                }
                drawRect(Color(0x66000000))
            }.background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0x99000000))),
        ) {
            if (lyricsView && lyrics != null) {
                LyricsView(now, art, lyrics)
                return@Box
            }
            Row(
                Modifier.align(Alignment.CenterStart).padding(start = 80.dp, end = 80.dp),
                horizontalArrangement = Arrangement.spacedBy(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val shape = RoundedCornerShape(16.dp)
                // Album covers are square; a film's or show's picture keeps its own shape.
                val ratio = art?.let { it.width.toFloat() / it.height }?.coerceIn(0.66f, 1.78f) ?: 1f
                Box(
                    Modifier.height(300.dp).width((300 * ratio).dp.coerceAtMost(420.dp))
                        .shadow(28.dp, shape).clip(shape).background(Color(0x22FFFFFF)),
                ) {
                    art?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        stringResource(R.string.now_eyebrow, appName).uppercase(),
                        style = Type.Eyebrow, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(now.title, style = Type.Hero, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    BasicText(
                        now.artist, style = Type.LargeTitle.copy(color = Palette.SecondaryLabel),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Progress(now, Modifier.padding(top = 18.dp))
                    Row(
                        Modifier.padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(26.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(painterResource(R.drawable.ic_next), null, Modifier.size(26.dp).rotate(180f))
                        Image(painterResource(if (now.playing) R.drawable.ic_pause else R.drawable.ic_play), null, Modifier.size(40.dp))
                        Image(painterResource(R.drawable.ic_next), null, Modifier.size(26.dp))
                    }
                    BasicText(
                        if (lyrics != null) stringResource(R.string.now_lyrics_hint) else stringResource(R.string.now_hold_to_open, appName),
                        Modifier.padding(top = 14.dp), style = Type.Caption.copy(color = Palette.Label.copy(alpha = 0.7f)),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** How far in, with the time gone and the time left. It alone changes each second. */
@Composable
private fun Progress(now: NowPlaying, modifier: Modifier) {
    val clock = rememberNowClock(now)
    val duration = now.durationMillis ?: return
    val at = positionAt(now.positionMillis, now.updatedAt, now.speed, now.playing, duration, clock)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(clockText(at), style = Type.Caption.copy(color = Palette.Label))
        ProgressBar(at.toFloat() / duration, Modifier.weight(1f))
        BasicText("-" + clockText(duration - at), style = Type.Caption.copy(color = Palette.Label))
    }
}

private val Slot = 80.dp
private val Viewport = 400.dp

/** The words, tvOS Music style: the line being sung large and white, the rest dimmed and drifting up. */
@Composable
private fun BoxScope.LyricsView(now: NowPlaying, art: Bitmap?, lyrics: List<Lyric>) {
    Row(
        Modifier.align(Alignment.CenterStart).padding(start = 80.dp, end = 70.dp),
        horizontalArrangement = Arrangement.spacedBy(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(220.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val shape = RoundedCornerShape(14.dp)
            Box(Modifier.size(220.dp).shadow(22.dp, shape).clip(shape).background(Color(0x22FFFFFF))) {
                art?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            BasicText(now.title, Modifier.padding(top = 14.dp), style = Type.Headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(now.artist, style = Type.Callout, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Progress(now, Modifier.padding(top = 8.dp))
            BasicText(
                stringResource(R.string.now_controls_hint),
                Modifier.padding(top = 10.dp), style = Type.Caption.copy(color = Palette.Label.copy(alpha = 0.7f)),
            )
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
    val centred by animateFloatAsState(index.coerceAtLeast(0).toFloat(), spring(stiffness = 120f, dampingRatio = 1f), label = "lyrics")
    Box(modifier.height(Viewport).clipToBounds()) {
        val first = (index - 6).coerceAtLeast(0)
        val last = (index + 6).coerceAtMost(lines.lastIndex)
        for (i in first..last) {
            val sung = i == index
            val scale by animateFloatAsState(if (sung) 1f else 0.74f, label = "scale")
            val strength by animateFloatAsState(
                if (sung) 1f else if (kotlin.math.abs(i - index) <= 2) 0.45f else 0.2f, label = "strength",
            )
            BasicText(
                lines[i].text.ifEmpty { "\u266A" },
                Modifier.fillMaxWidth().height(Slot).graphicsLayer {
                    translationY = (Viewport / 2 - Slot / 2 + Slot * (i - centred)).toPx()
                    scaleX = scale; scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    alpha = strength
                }.wrapContentHeight(Alignment.CenterVertically),
                style = Type.HeroSmall.copy(fontSize = 30.sp, lineHeight = 34.sp), maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
