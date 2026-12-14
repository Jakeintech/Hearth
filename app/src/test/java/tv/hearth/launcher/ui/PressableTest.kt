package tv.hearth.launcher.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class PressableTest {
    @get:Rule val rule = createComposeRule()

    private var clicks = 0
    private var longClicks = 0

    private fun show() = rule.setContent {
        Column {
            for (tag in listOf("a", "b")) {
                Pressable(
                    onClick = { clicks++ },
                    onLongClick = { longClicks++ },
                    modifier = Modifier.testTag(tag).size(40.dp),
                ) {}
            }
        }
    }

    private fun node(tag: String) = rule.onNodeWithTag(tag)

    @Test fun select_shortPress_clicksOnce() {
        show()
        node("a").requestFocus()
        node("a").performKeyInput { keyDown(Key.DirectionCenter); advanceEventTime(50); keyUp(Key.DirectionCenter) }
        rule.waitForIdle()
        assertEquals(1, clicks)
        assertEquals(0, longClicks)
    }

    @Test fun select_longPress_longClicksOnce_andReleaseDoesNotClick() {
        show()
        node("a").requestFocus()
        node("a").performKeyInput { keyDown(Key.DirectionCenter); advanceEventTime(1_500); keyUp(Key.DirectionCenter) }
        rule.waitForIdle()
        assertEquals(1, longClicks)
        assertEquals(0, clicks)
    }

    @Test fun select_keyUpWithoutKeyDownHere_doesNotClick() {
        show()
        node("a").requestFocus()
        node("a").performKeyInput { keyDown(Key.DirectionCenter) }
        node("b").requestFocus()
        node("b").performKeyInput { keyUp(Key.DirectionCenter) }
        rule.waitForIdle()
        assertEquals(0, clicks)
    }
}
