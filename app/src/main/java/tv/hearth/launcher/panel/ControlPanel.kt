package tv.hearth.launcher.panel

import tv.hearth.launcher.now.NowPlaying
import tv.hearth.launcher.now.NowCard
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import tv.hearth.launcher.ui.Palette
import tv.hearth.launcher.ui.Pressable
import tv.hearth.launcher.ui.Type
import tv.hearth.launcher.ui.smoothBackground
import java.util.Date

private val Tile = 80.dp
private val Space = 8.dp
private val PillHeight = (Tile - Space) / 2
private val PillWidth = 104.dp
private val Panel = Tile + Space + PillWidth
private val Round = 40.dp
private val Plate = Color(0xE63A3A40)

/**
 * The panel at the top right, laid out as tvOS Control Center: the time, one large tile, pills
 * beside and below it. Its own window keeps focus inside and lets Back close it.
 */
@Composable
fun ControlPanel(time: String, playing: NowPlaying?, onClose: () -> Unit) {
    val context = LocalContext.current
    val items = remember { panelItems(systemItems(context) + passthroughInputs(context)) { resolves(context, it) } }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    fun open(item: PanelItem) {
        onClose()
        runCatching { context.startActivity(Intent(item.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
            Column(
                Modifier.padding(top = 30.dp, end = 26.dp).width(Panel).verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(Space),
                horizontalAlignment = Alignment.End,
            ) {
                BasicText(time, Modifier.padding(end = 14.dp, bottom = 6.dp), style = Type.SmallClock.copy(fontSize = 15.sp))
                if (playing != null) NowCard(playing, Panel, requester = null)
                val layout = panelLayout(items)
                Row(horizontalArrangement = Arrangement.spacedBy(Space)) {
                    layout.large?.let { item -> LargeTile(item, first) { open(item) } }
                    Column(verticalArrangement = Arrangement.spacedBy(Space)) {
                        layout.pills.forEach { Pill(it, PillWidth) { open(it) } }
                    }
                }
                var named by remember { mutableStateOf("") }
                layout.round.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space, Alignment.End)) {
                        row.forEach { item -> RoundButton(item, onFocus = { named = item.label }, onBlur = { if (named == item.label) named = "" }) { open(item) } }
                    }
                }
                // The round buttons are bare symbols; the one with focus is named here.
                if (layout.round.isNotEmpty()) BasicText(named, Modifier.padding(end = 8.dp), style = Type.Caption.copy(color = Palette.Label))
                layout.inputs.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space)) {
                        pair.forEach { Pill(it, (Panel - Space) / 2) { open(it) } }
                    }
                }
            }
        }
    }
}

private fun resolves(context: Context, intent: Intent): Boolean =
    context.packageManager.resolveActivity(intent, 0) != null

@Composable
private fun LargeTile(item: PanelItem, focus: FocusRequester, onClick: () -> Unit) {
    Pressable(onClick, Modifier.size(Tile), focusRequester = focus) { press ->
        val ink = if (press.focused) Palette.OnFocus else Palette.Label
        Column(
            Modifier.fillMaxSize().smoothBackground(if (press.focused) Palette.Focus else Plate, 20.dp).padding(horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(painterResource(item.icon), null, Modifier.size(28.dp), colorFilter = ColorFilter.tint(ink))
            BasicText(
                item.label, Modifier.padding(top = 6.dp),
                style = Type.Caption.copy(color = ink, textAlign = TextAlign.Center), maxLines = 1,
            )
        }
    }
}

@Composable
private fun Pill(item: PanelItem, width: Dp, onClick: () -> Unit) {
    Pressable(onClick, Modifier.width(width).height(PillHeight)) { press ->
        val ink = if (press.focused) Palette.OnFocus else Palette.Label
        Row(
            Modifier.fillMaxSize()
                .smoothBackground(if (press.focused) Palette.Focus else Plate, PillHeight / 2)
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource(item.icon), null, Modifier.size(15.dp), colorFilter = ColorFilter.tint(ink))
            BasicText(item.label, Modifier.padding(start = 6.dp), style = Type.Caption.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RoundButton(item: PanelItem, onFocus: () -> Unit, onBlur: () -> Unit, onClick: () -> Unit) {
    Pressable(onClick, Modifier.size(Round), label = item.label) { press ->
        LaunchedEffect(press.focused) { if (press.focused) onFocus() else onBlur() }
        Box(
            Modifier.fillMaxSize().smoothBackground(if (press.focused) Palette.Focus else Plate, Round / 2),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painterResource(item.icon), null, Modifier.size(19.dp),
                colorFilter = ColorFilter.tint(if (press.focused) Palette.OnFocus else Palette.Label),
            )
        }
    }
}
