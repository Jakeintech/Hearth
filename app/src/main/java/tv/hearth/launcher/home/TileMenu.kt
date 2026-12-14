package tv.hearth.launcher.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import tv.hearth.launcher.R
import tv.hearth.launcher.ui.Palette
import tv.hearth.launcher.ui.Pressable
import tv.hearth.launcher.ui.Type
import tv.hearth.launcher.ui.smoothBackground

class MenuItem(val label: String, val destructive: Boolean = false, val onPick: () -> Unit)

private val Destructive = Color(0xFFFF453A)

/** As on tvOS: the menu starts at the tile's left edge, centred on it, and never leaves the screen. */
fun menuOffset(tile: IntRect, menu: IntSize, screen: IntSize, margin: Int): IntOffset {
    fun fit(wanted: Int, size: Int, space: Int) = wanted.coerceAtMost(space - size - margin).coerceAtLeast(margin)
    return IntOffset(
        fit(tile.left, menu.width, screen.width),
        fit(tile.center.y - menu.height / 2, menu.height, screen.height),
    )
}

/** A small menu over its tile, in its own window, so focus cannot wander behind it and Back closes it. */
@Composable
fun TileMenu(anchor: IntRect, items: List<MenuItem>, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var screen by remember { mutableStateOf(IntSize.Zero) }
    val margin = with(LocalDensity.current) { 20.dp.roundToPx() }
    LaunchedEffect(items.size) { runCatching { first.requestFocus() } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0.3f) }
        Box(Modifier.fillMaxSize().onSizeChanged { screen = it }) {
            Column(
                Modifier.offset { menuOffset(anchor, size, screen, margin) }
                    .onSizeChanged { size = it }
                    .width(234.dp).heightIn(max = 500.dp)
                    .smoothBackground(Palette.Glass, 24.dp).padding(8.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                items.forEachIndexed { index, item ->
                    Pressable(item.onPick, Modifier.fillMaxWidth(), focusRequester = first.takeIf { index == 0 }, focusedScale = 1.03f) { press ->
                        val ink = if (item.destructive) Destructive else if (press.focused) Palette.OnFocus else Palette.Label
                        Box(
                            Modifier.fillMaxWidth()
                                .smoothBackground(if (press.focused) Palette.Focus else Color.Transparent, 19.dp)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            BasicText(item.label, style = Type.Body.copy(color = ink), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MenuAction.label(): String = stringResource(
    when (this) {
        MenuAction.Move -> R.string.menu_move
        MenuAction.Folder -> R.string.menu_new_folder
        MenuAction.RemoveFromFolder -> R.string.menu_remove_from_folder
        MenuAction.Ungroup -> R.string.menu_ungroup
        MenuAction.Hide -> R.string.menu_hide
        MenuAction.ChangeBackdrop -> R.string.menu_change_backdrop
        MenuAction.ClearBackdrop -> R.string.menu_clear_backdrop
        MenuAction.Uninstall -> R.string.menu_uninstall
    },
)
