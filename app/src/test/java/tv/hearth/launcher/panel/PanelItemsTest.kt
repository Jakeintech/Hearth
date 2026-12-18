package tv.hearth.launcher.panel

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PanelItemsTest {
    private fun item(id: String) = PanelItem(id, id, 0, Intent(id))

    @Test fun panelItems_dropsUnresolvableKeepsOrder() {
        val items = panelItems(listOf(item("a"), item("b"), item("c"))) { it.action != "b" }
        assertEquals(listOf("a", "c"), items.map { it.id })
    }

    @Test fun panelItems_nothingResolves_isEmpty() {
        assertTrue(panelItems(listOf(item("a"))) { false }.isEmpty())
    }

    private val context = RuntimeEnvironment.getApplication()

    private fun screen(action: String, exported: Boolean = true, needs: String? = null) {
        val info = ActivityInfo().apply {
            packageName = "tv.settings"
            name = "tv.settings.$action"
            this.exported = exported
            permission = needs
            applicationInfo = ApplicationInfo().apply { packageName = "tv.settings" }
        }
        shadowOf(context.packageManager).apply {
            addOrUpdateActivity(info)
            addIntentFilterForActivity(ComponentName(info.packageName, info.name), IntentFilter(action).apply { addCategory(Intent.CATEGORY_DEFAULT) })
        }
    }

    @Test fun canOpen_onlyScreensTheTvLetsOthersOpen() {
        screen("open")
        screen("private", exported = false)
        screen("guarded", needs = "android.permission.WRITE_SECURE_SETTINGS")
        assertEquals(listOf("open"), listOf("open", "private", "guarded", "missing").filter { canOpen(context, Intent(it)) })
    }

    /** A TV that answers none of Android's settings screens still gets a panel, of Hearth's own two. */
    @Test fun systemItems_onATvWithNoneOfTheSettings_leavesHearthsOwn() {
        assertEquals(listOf("saver", "hearth"), panelItems(systemItems(context)) { canOpen(context, it) }.map { it.id })
    }
}
