package tv.hearth.launcher.now

import android.graphics.BitmapShader
import android.graphics.Shader
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.hearth.launcher.R
import tv.hearth.launcher.ui.Pressable
import tv.hearth.launcher.ui.Type

@Composable
private fun rememberFrost(now: NowPlaying): Pair<android.graphics.Bitmap?, BitmapShader?> {
    val art = rememberNowArt(now, 200)
    val frost = remember(art) { art?.let { BitmapShader(it.frost(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) } }
    return art to frost
}

/** While something plays and nothing is focused up here: a small glass capsule, top centre. */
@Composable
fun NowPill(now: NowPlaying, modifier: Modifier = Modifier) {
    val (art, frost) = rememberFrost(now)
    val label = stringResource(R.string.now_playing, now.title)
    Row(
        modifier.height(34.dp).semantics { contentDescription = label }.frosted(frost, Dp.Infinity, tint = Color(0x59000000)).padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(Color(0x22FFFFFF))) {
            art?.let { Image(it.asImageBitmap(), null, Modifier.size(24.dp), contentScale = ContentScale.Crop) }
        }
        Bars((now.title + now.artist).hashCode(), now.playing, Modifier.width(56.dp).height(16.dp), count = 14)
        Image(painterResource(if (now.playing) R.drawable.ic_pause else R.drawable.ic_play), null, Modifier.padding(end = 8.dp).size(12.dp))
    }
}

/**
 * The same, grown while focused into a medium glass card with its own buttons: left and right move
 * among them, OK presses, holding OK on pause opens the app. [onFocusChange] says whether focus is
 * anywhere inside; [onButton] which of the three (0 previous, 1 pause, 2 next) has it.
 */
@Composable
fun NowPopup(
    now: NowPlaying,
    buttons: List<FocusRequester>,
    onFocusChange: (Boolean) -> Unit,
    onButton: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val (art, frost) = rememberFrost(now)
    Column(
        modifier.width(380.dp).frosted(frost, 28.dp, tint = Color(0x59000000)).padding(16.dp).onFocusChanged { onFocusChange(it.hasFocus) },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Cover(art, 84.dp)
            Column(Modifier.weight(1f).height(84.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(now.title, style = Type.Headline.copy(fontSize = 17.sp()), maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText(now.artist, style = Type.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
                    Bars((now.title + now.artist).hashCode(), now.playing, Modifier.fillMaxWidth().height(34.dp), count = 30)
                }
            }
        }
        Rail(now, Modifier.fillMaxWidth())
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val skip = Modifier.size(width = 70.dp, height = 40.dp)
            Pressable(now.controls::previous, skip, focusRequester = buttons[0], focusedScale = 1.1f, label = stringResource(R.string.now_previous)) { press ->
                androidx.compose.runtime.LaunchedEffect(press.focused) { if (press.focused) onButton(0) }
                GlassButton(R.drawable.ic_next, 16.dp, Modifier.matchParentSize(), frost, rotate = 180f, lit = press.focused)
            }
            Pressable(
                now.controls::playPause, Modifier.size(58.dp), onLongClick = now.controls::open,
                focusRequester = buttons[1], focusedScale = 1.1f,
                label = stringResource(R.string.now_playing, now.title),
            ) { press ->
                androidx.compose.runtime.LaunchedEffect(press.focused) { if (press.focused) onButton(1) }
                GlassButton(if (now.playing) R.drawable.ic_pause else R.drawable.ic_play, 24.dp, Modifier.matchParentSize(), frost, lit = press.focused)
            }
            Pressable(now.controls::next, skip, focusRequester = buttons[2], focusedScale = 1.1f, label = stringResource(R.string.now_next)) { press ->
                androidx.compose.runtime.LaunchedEffect(press.focused) { if (press.focused) onButton(2) }
                GlassButton(R.drawable.ic_next, 16.dp, Modifier.matchParentSize(), frost, lit = press.focused)
            }
        }
    }
}

private fun Int.sp() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)
