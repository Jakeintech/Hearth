package tv.hearth.launcher.home

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-xhdpi")
class HomeFocusTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var model: HomeViewModel

    @Before fun setUp() {
        val pm = shadowOf(context.packageManager)
        for (name in listOf("alpha", "bravo", "charlie")) {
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

    private fun tile(name: String) = rule.onNodeWithContentDescription(name)

    @Test fun focus_followsTheTileBeingMoved() {
        tile("alpha").assertIsFocused()
        rule.runOnIdle { model.startMove("alpha") }
        rule.onRoot().performKeyInput { keyDown(Key.DirectionRight); keyUp(Key.DirectionRight) }
        rule.waitForIdle()
        tile("alpha").assertIsFocused()
    }

    @Test fun focus_staysAtTheSamePlace_whenTheFocusedTileIsHidden() {
        rule.runOnIdle { model.hide("alpha") }
        rule.waitForIdle()
        tile("bravo").assertIsFocused()
    }

    @Test fun focus_isOnTheNewFolder_afterTheFocusedAppGoesIntoIt() {
        rule.onRoot().performKeyInput { keyDown(Key.DirectionRight); keyUp(Key.DirectionRight) }
        tile("bravo").assertIsFocused()
        rule.runOnIdle { model.addToFolder("bravo", null, "Folder") }
        rule.waitForIdle()
        tile("Folder").assertIsFocused()
    }
}
