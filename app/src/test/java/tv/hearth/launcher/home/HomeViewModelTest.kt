package tv.hearth.launcher.home

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class HomeViewModelTest {
    private val context = RuntimeEnvironment.getApplication()
    private val component = ComponentName("com.example", "com.example.Main")

    private fun install() {
        val pm = shadowOf(context.packageManager)
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER) },
        )
    }

    @Test fun launch_opensTheApp() {
        install()
        shadowOf(context).checkActivities(true)
        val model = HomeViewModel(context).also { it.reload() }
        assertTrue(model.launch("com.example"))
        assertEquals(component, shadowOf(context).nextStartedActivity.component)
    }

    @Test fun launch_anAppThatIsGone_returnsFalse_andReloads() {
        install()
        shadowOf(context).checkActivities(true)
        val model = HomeViewModel(context).also { it.reload() }
        shadowOf(context.packageManager).removeActivity(component)

        assertFalse(model.launch("com.example"))
        assertTrue(model.state.dock.isEmpty())
        assertNull(model.state.focused)
    }
}
