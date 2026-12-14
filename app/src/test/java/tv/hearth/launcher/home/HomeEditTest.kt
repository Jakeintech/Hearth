package tv.hearth.launcher.home

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class HomeEditTest {
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var model: HomeViewModel

    private fun install(pkg: String, system: Boolean = false) {
        val pm = shadowOf(context.packageManager)
        val component = ComponentName(pkg, "$pkg.Main")
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER) },
        )
        if (system) pm.getInternalMutablePackageInfo(pkg).applicationInfo!!.let { it.flags = it.flags or ApplicationInfo.FLAG_SYSTEM }
    }

    private fun keys() = (model.state.dock + model.state.rows.flatten()).map { it.key }

    @Before fun setUp() {
        listOf("a.one", "b.two", "c.three").forEach { install(it) }
        install("s.system", system = true)
        model = HomeViewModel(context).also { it.reload() }
    }

    @Test fun move_right_swapsWithTheNeighbour_andKeepsFocus() {
        model.startMove("a.one")
        model.move(Dir.Right)
        assertEquals(listOf("b.two", "a.one", "c.three", "s.system"), keys())
        assertEquals("a.one", model.state.focused)
        model.move(Dir.Up)
        model.endMove()
        assertEquals(listOf("b.two", "a.one", "c.three", "s.system"), keys())
        assertNull(model.moving)
    }

    @Test fun hide_removesFromHome_andFocusMovesOn() {
        model.focus("b.two")
        model.hide("b.two")
        assertEquals(listOf("a.one", "c.three", "s.system"), keys())
        assertEquals("c.three", model.state.focused)
    }

    @Test fun addToFolder_makesAFolderTile_thatOpensInsteadOfLaunching() {
        model.addToFolder("b.two", null, "Folder")
        val folder = keys()[1]
        assertTrue(folder.startsWith("folder:"))
        model.addToFolder("c.three", folder, "Folder")
        assertEquals(listOf("a.one", folder, "s.system"), keys())
        assertTrue(model.launch(folder))
        assertEquals(folder, model.openFolder)
        assertEquals(listOf("b.two", "c.three"), model.folderApps(folder).map { it.key })
        assertNull(shadowOf(context).nextStartedActivity)
    }

    @Test fun takeOutOfFolder_putsTheAppBack_andClosesAnEmptyFolder() {
        model.addToFolder("b.two", null, "Folder")
        model.launch(keys()[1])
        model.takeOutOfFolder("b.two")
        assertEquals(listOf("a.one", "b.two", "c.three", "s.system"), keys())
        assertNull(model.openFolder)
    }

    @Test fun launch_anAppInsideAFolder_opensIt() {
        model.addToFolder("b.two", null, "Folder")
        assertTrue(model.launch("b.two"))
        assertEquals("b.two", shadowOf(context).nextStartedActivity.component!!.packageName)
    }

    @Test fun uninstall_asksTheSystem_andIsNotOfferedForSystemApps() {
        assertTrue(model.canUninstall("a.one"))
        assertFalse(model.canUninstall("s.system"))
        model.uninstall("a.one")
        val intent = shadowOf(context).nextStartedActivity
        assertEquals(Intent.ACTION_DELETE, intent.action)
        assertEquals("package:a.one", intent.dataString)
    }

    @Test fun move_insideAFolder_reordersTheFolder() {
        model.addToFolder("b.two", null, "Folder")
        val folder = keys()[1]
        model.addToFolder("c.three", folder, "Folder")
        model.launch(folder)
        model.startMove("b.two")
        model.move(Dir.Right)
        assertEquals(listOf("c.three", "b.two"), model.folderApps(folder).map { it.key })
    }

    @Test fun focus_insideAFolder_isRemembered_withoutMovingHomesFocus() {
        model.addToFolder("b.two", null, "Folder")
        val before = model.state.focused
        model.focus("b.two")
        assertEquals("b.two", model.folderFocus)
        assertEquals(before, model.state.focused)
    }

    @Test fun unhide_putsAHiddenAppBack() {
        model.hide("b.two")
        assertEquals(listOf("b.two"), model.hidden.map { it.key })
        model.unhide("b.two")
        assertEquals(emptyList<String>(), model.hidden.map { it.key })
        assertEquals(listOf("a.one", "b.two", "c.three", "s.system"), keys())
    }

    @Test fun pinToDock_putsTheAppFirst() {
        model.pinToDock("c.three")
        assertEquals("c.three", keys().first())
    }

    @Test fun iconsPerRow_comesFromSettings() {
        tv.hearth.launcher.settings.HearthSettings(context).columns = 4
        model.reload()
        assertEquals(4, model.columns)
    }
}
