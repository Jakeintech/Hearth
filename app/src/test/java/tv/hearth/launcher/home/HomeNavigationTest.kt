package tv.hearth.launcher.home

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Six in the dock (a1 to a6) and three below (a7 to a9), moved through as tvOS does it. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-xhdpi")
class HomeNavigationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var model: HomeViewModel

    @Before fun setUp() {
        val pm = shadowOf(context.packageManager)
        for (name in (1..9).map { "a$it" }) {
            val component = ComponentName(name, "$name.Main")
            pm.addActivityIfNotPresent(component).nonLocalizedLabel = name
            pm.addIntentFilterForActivity(
                component,
                IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER) },
            )
        }
        model = HomeViewModel(context).also { it.reload() }
        rule.setContent { HomeScreen(model, homePresses = 0) }
        rule.waitForIdle()
    }

    private fun press(keys: List<Key>) {
        for (key in keys) {
            rule.onRoot().performKeyInput { keyDown(key); keyUp(key) }
            rule.waitForIdle()
        }
    }

    private fun assertFocus(name: String) = rule.onNodeWithContentDescription(name).assertIsFocused()

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test fun right_atTheEndOfAShortRow_staysPut() {
        press(listOf(Key.DirectionDown, Key.DirectionRight, Key.DirectionRight, Key.DirectionRight))
        assertFocus("a9")
    }

    @Test fun down_fromTheLastColumn_takesTheEndOfAShortRow() {
        press(listOf(Key.DirectionRight, Key.DirectionRight, Key.DirectionRight, Key.DirectionRight, Key.DirectionRight))
        press(listOf(Key.DirectionDown))
        assertFocus("a9")
    }

    @Test fun upThenDown_keepsTheColumn() {
        press(listOf(Key.DirectionRight, Key.DirectionDown))
        assertFocus("a8")
        press(listOf(Key.DirectionUp))
        assertFocus("a2")
    }

    @Test fun up_fromTheDock_reachesTheClock_andDownComesBack() {
        press(listOf(Key.DirectionRight, Key.DirectionUp))
        assertFocus("Control Center")
        press(listOf(Key.DirectionDown))
        assertFocus("a2")
    }

    @Test fun back_returnsToTheFirstApp() {
        press(listOf(Key.DirectionDown, Key.DirectionRight))
        back()
        assertFocus("a1")
    }

    @Test fun back_onTheFirstApp_startsTheScreensaver() {
        back()
        val started = shadowOf(rule.activity).nextStartedActivity
        assertEquals("tv.hearth.launcher.saver.SaverActivity", started?.component?.className)
    }

    private fun publish() {
        val posters = listOf("First film", "Second film").map { tv.hearth.launcher.shelf.Poster(it, "https://x.test/$it.jpg", null, false) }
        rule.runOnIdle { model.showPosters(mapOf("a1" to posters)) }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    @Test fun up_fromAnAppWithPosters_entersThem_thenTheClock_andDownComesBack() {
        publish()
        press(listOf(Key.DirectionUp))
        assertFocus("First film")
        press(listOf(Key.DirectionRight))
        assertFocus("Second film")
        press(listOf(Key.DirectionUp))
        assertFocus("Control Center")
        press(listOf(Key.DirectionDown, Key.DirectionDown))
        assertFocus("a1")
    }

    @Test fun back_fromThePosters_returnsToTheirApp() {
        publish()
        press(listOf(Key.DirectionUp))
        back()
        assertFocus("a1")
    }

    @Test fun fourPerRow_keepsTheDockOnTheScreen() {
        tv.hearth.launcher.settings.HearthSettings(context).columns = 4
        rule.runOnIdle { model.reload() }
        rule.waitForIdle()
        val bottom = rule.onNodeWithContentDescription("a1").getUnclippedBoundsInRoot().bottom
        org.junit.Assert.assertTrue("dock bottom at $bottom", bottom.value <= 520f)
    }

    @Test fun insideAFolder_focusSurvivesRemovingTheFocusedApp() {
        rule.runOnIdle {
            model.addToFolder("a1", null, "Folder")
            model.addToFolder("a2", model.folderChoices().first().key, "Folder")
            model.launch(model.folderChoices().first().key)
        }
        rule.waitForIdle()
        assertFocus("a1")
        rule.runOnIdle { model.takeOutOfFolder("a1") }
        rule.waitForIdle()
        assertFocus("a2")
    }
}
