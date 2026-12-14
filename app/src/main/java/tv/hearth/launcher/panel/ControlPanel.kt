package tv.hearth.launcher.panel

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

private val Tile = 102.dp
private val Space = 10.dp
private val Plate = Color(0xE63A3A40)

/**
 * The panel at the top right, laid out as tvOS Control Center: the time, one large tile, pills
 * beside and below it. Its own window keeps focus inside and lets Back close it.
 */
@Composable
fun ControlPanel(time: String, onClose: () -> Unit) {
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
                Modifier.padding(top = 30.dp, end = 26.dp).width(Tile * 2 + Space).verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(Space),
                horizontalAlignment = Alignment.End,
            ) {
                BasicText(time, Modifier.padding(end = 14.dp, bottom = 6.dp), style = Type.SmallClock.copy(fontSize = 15.sp))
                val large = items.firstOrNull()
                val beside = items.drop(1).take(2)
                Row(horizontalArrangement = Arrangement.spacedBy(Space)) {
                    if (large != null) LargeTile(large, first) { open(large) }
                    Column(verticalArrangement = Arrangement.spacedBy(Space)) {
                        beside.forEach { Pill(it, (Tile - Space) / 2) { open(it) } }
                    }
                }
                items.drop(3).chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space)) {
                        pair.forEach { Pill(it, 46.dp) { open(it) } }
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
            Modifier.fillMaxSize().smoothBackground(if (press.focused) Palette.Focus else Plate, 24.dp).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(painterResource(item.icon), null, Modifier.size(40.dp), colorFilter = ColorFilter.tint(ink))
            BasicText(
                item.label, Modifier.padding(top = 10.dp),
                style = Type.Caption.copy(color = ink, textAlign = TextAlign.Center), maxLines = 1,
            )
        }
    }
}

@Composable
private fun Pill(item: PanelItem, height: Dp, onClick: () -> Unit) {
    Pressable(onClick, Modifier.width(Tile).height(height)) { press ->
        val ink = if (press.focused) Palette.OnFocus else Palette.Label
        Row(
            Modifier.fillMaxSize().smoothBackground(if (press.focused) Palette.Focus else Plate, height / 2).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource(item.icon), null, Modifier.size(20.dp), colorFilter = ColorFilter.tint(ink))
            BasicText(
                item.label, Modifier.padding(start = 7.dp),
                style = Type.Caption.copy(color = ink), maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
