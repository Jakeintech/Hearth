package tv.hearth.launcher.now

import android.graphics.BitmapShader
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
fun NowScreen(now: NowPlaying, appName: String, requester: FocusRequester, modifier: Modifier = Modifier) {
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
                        stringResource(R.string.now_hold_to_open, appName),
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
