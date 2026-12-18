package tv.hearth.launcher.apps

import android.R
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import tv.hearth.launcher.isFireTv

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HelpersTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val pm = context.packageManager

    private fun helper(fireTv: Boolean = true, preinstalled: Boolean = true, hasBanner: Boolean = false, settingsOrStore: Boolean = false, defaultIcon: Boolean = true) =
        isHelper(fireTv, preinstalled, hasBanner, settingsOrStore) { defaultIcon }

    @Test fun isHelper_onlyWhenEverythingSaysSo() {
        assertTrue(helper())
        assertFalse("another maker's TV", helper(fireTv = false))
        assertFalse("a person installed it", helper(preinstalled = false))
        assertFalse("has a banner", helper(hasBanner = true))
        assertFalse("the TV's settings or store", helper(settingsOrStore = true))
        assertFalse("has an icon of its own", helper(defaultIcon = false))
    }

    @Test fun isHelper_drawsNoIcon_whenTheRestHasDecided() {
        isHelper(fireTv = false, preinstalled = true, hasBanner = false, settingsOrStore = false) { error("drawn for nothing") }
    }

    @Test fun isFireTv_byAmazonsMarkOrTheMaker() {
        assertTrue(isFireTv(marked = true, maker = "Toshiba"))
        assertTrue(isFireTv(marked = false, maker = "Amazon"))
        assertFalse(isFireTv(marked = false, maker = "TCL"))
        assertFalse(isFireTv(marked = false, maker = null))
    }

    private fun look(draw: (Canvas) -> Unit): IntArray? {
        val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
        return iconLook(IntArray(96 * 96).also { bitmap.getPixels(it, 0, 96, 0, 0, 96, 96) }, 96)
    }

    private fun Drawable.at(left: Int, top: Int, size: Int): (Canvas) -> Unit = {
        setBounds(left, top, left + size, top + size)
        draw(it)
    }

    @Test fun sameLook_theDefaultIcon_andASmallerCopyOfIt() {
        val full = look(pm.defaultActivityIcon.at(0, 0, 96))
        assertTrue(sameLook(look(pm.defaultActivityIcon.at(11, 9, 74)), full))
        assertFalse(sameLook(look { it.drawColor(Color.rgb(0xE5, 0x09, 0x14)) }, full))
        // The robot's own green, with nothing drawn on it, is not the robot.
        assertFalse(sameLook(look { it.drawColor(full!![0]) }, full))
    }

    @Test fun iconLook_nothingSolid_isNull_andLooksLikeNothing() {
        assertNull(iconLook(IntArray(16) { 0x40FFFFFF }, 4))
        assertFalse(sameLook(null, null))
    }

    private fun install(pkg: String, category: String, system: Boolean, icon: Int = 0, banner: Int = 0, action: String? = null) {
        val info = ActivityInfo().apply {
            packageName = pkg
            name = "$pkg.Main"
            this.icon = icon
            this.banner = banner
            applicationInfo = ApplicationInfo().apply {
                packageName = pkg
                sourceDir = "/system/app/$pkg.apk"
                flags = if (system) ApplicationInfo.FLAG_SYSTEM else 0
            }
        }
        val shadow = shadowOf(pm)
        shadow.addOrUpdateActivity(info)
        val component = ComponentName(pkg, info.name)
        shadow.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(category) })
        if (action != null) shadow.addIntentFilterForActivity(component, IntentFilter(action).apply { addCategory(Intent.CATEGORY_DEFAULT) })
    }

    private fun installAll() {
        install("tv.helper", Intent.CATEGORY_LAUNCHER, system = true)
        install("tv.helper.leanback", Intent.CATEGORY_LEANBACK_LAUNCHER, system = true)
        install("tv.photos", Intent.CATEGORY_LAUNCHER, system = true, icon = R.drawable.ic_delete)
        install("tv.films", Intent.CATEGORY_LEANBACK_LAUNCHER, system = true, banner = R.drawable.ic_delete)
        install("tv.settings", Intent.CATEGORY_LAUNCHER, system = true, action = Settings.ACTION_SETTINGS)
        install("person.sideloaded", Intent.CATEGORY_LAUNCHER, system = false)
    }

    private fun helpers() = AppRepository(context).load().filter { it.helper }.map { it.key }.sorted()

    @Test fun load_onAFireTv_marksOnlyTheTvsOwnAppsWithNoPictureOfTheirOwn() {
        shadowOf(pm).setSystemFeature("amazon.hardware.fire_tv", true)
        installAll()
        assertEquals(listOf("tv.helper", "tv.helper.leanback"), helpers())
    }

    @Test fun load_onAnotherTv_marksNothing() {
        installAll()
        val apps = AppRepository(context).load()
        assertEquals(6, apps.size)
        assertTrue(apps.none { it.helper })
    }
}
