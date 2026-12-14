// Adapted from Aerial (MIT). See THIRD_PARTY_NOTICES.md.
package tv.hearth.launcher.ui

import tv.hearth.launcher.sound.LocalSounds
import android.view.KeyEvent as NativeKeyEvent
import android.view.SoundEffectConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

private fun KeyEvent.isSelect(): Boolean = when (nativeKeyEvent.keyCode) {
    NativeKeyEvent.KEYCODE_DPAD_CENTER, NativeKeyEvent.KEYCODE_ENTER, NativeKeyEvent.KEYCODE_NUMPAD_ENTER,
    NativeKeyEvent.KEYCODE_BUTTON_A, NativeKeyEvent.KEYCODE_BUTTON_SELECT -> true
    else -> false
}

class PressState {
    var focused by mutableStateOf(false)
    var pressed by mutableStateOf(false)

    /** A press that began here and has not yet clicked or long-clicked. */
    internal var armed = false
}

/**
 * A focusable control for the remote. It clicks on key up, and only for a press that began on it,
 * so the key up that ends a long press never also chooses the first item of the menu it opened.
 */
@Composable
fun Pressable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    focusedScale: Float = 1.06f,
    /** What a screen reader says, where the content alone says too little. */
    label: String? = null,
    content: @Composable BoxScope.(PressState) -> Unit,
) {
    val state = remember { PressState() }
    val ownRequester = remember { FocusRequester() }
    val view = LocalView.current
    val sounds = LocalSounds.current
    val reduced = LocalReducedMotion.current
    val scale by animateFloatAsState(
        targetValue = when {
            reduced -> 1f
            state.pressed -> focusedScale - 0.05f
            state.focused -> focusedScale
            else -> 1f
        },
        animationSpec = if (state.pressed) tween(100, easing = Motion.EaseOut) else spring(dampingRatio = 1f, stiffness = 520f),
        label = "pressable-scale",
    )
    Box(
        modifier
            .focusRequester(focusRequester ?: ownRequester)
            .onFocusChanged {
                if (it.isFocused && !state.focused) sounds.moved()
                state.focused = it.isFocused
                if (!it.isFocused) {
                    state.pressed = false
                    state.armed = false
                }
            }
            .onKeyEvent { e ->
                if (!e.isSelect()) return@onKeyEvent false
                when (e.type) {
                    KeyEventType.KeyDown -> {
                        if (e.nativeKeyEvent.repeatCount == 0) {
                            state.pressed = true
                            state.armed = true
                        } else if (state.armed && onLongClick != null) {
                            state.pressed = false
                            state.armed = false
                            onLongClick()
                        }
                        true
                    }
                    KeyEventType.KeyUp -> {
                        val click = state.armed
                        state.pressed = false
                        state.armed = false
                        if (click) {
                            if (!sounds.selected()) view.playSoundEffect(SoundEffectConstants.CLICK)
                            onClick()
                        }
                        true
                    }
                    else -> false
                }
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                label?.let { contentDescription = it }
                onClick { onClick(); true }
            }
            .focusable()
            // After focusable, so that a scroll container brings the unscaled bounds into view.
            .graphicsLayer { scaleX = scale; scaleY = scale },
    ) { content(state) }
}
