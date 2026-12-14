package tv.hearth.launcher.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import tv.hearth.launcher.R
import tv.hearth.launcher.ui.Palette
import tv.hearth.launcher.ui.Pressable
import tv.hearth.launcher.ui.Type
import tv.hearth.launcher.ui.smoothBackground

class MenuItem(val label: String, val onPick: () -> Unit)

/** A centred list in its own window, so focus cannot wander behind it and Back closes it. */
@Composable
fun TileMenu(title: String, items: List<MenuItem>, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(title, items.size) { runCatching { first.requestFocus() } }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(300.dp).smoothBackground(Palette.Glass, 24.dp).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(title, Modifier.padding(start = 12.dp, bottom = 6.dp), style = Type.Headline, maxLines = 1)
            items.forEachIndexed { index, item ->
                Pressable(item.onPick, Modifier.fillMaxWidth(), focusRequester = first.takeIf { index == 0 }) { press ->
                    Box(
                        Modifier.fillMaxWidth()
                            .smoothBackground(if (press.focused) Palette.Focus else Palette.Fill, 12.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        BasicText(item.label, style = Type.Body.copy(color = if (press.focused) Palette.OnFocus else Palette.Label))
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
