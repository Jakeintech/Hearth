package tv.hearth.launcher.apps

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AppRepositoryTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun install(pkg: String, cls: String, category: String) {
        val component = ComponentName(pkg, cls)
        val pm = shadowOf(context.packageManager)
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(category) })
    }

    @Test fun load_prefersTheTvActivity_onePerApp_andLeavesHearthOut() {
        install("b.both", "b.both.Phone", Intent.CATEGORY_LAUNCHER)
        install("b.both", "b.both.Tv", Intent.CATEGORY_LEANBACK_LAUNCHER)
        install("a.phone", "a.phone.Main", Intent.CATEGORY_LAUNCHER)
        install(context.packageName, "tv.hearth.launcher.HomeActivity", Intent.CATEGORY_LEANBACK_LAUNCHER)

        val apps = AppRepository(context).load()

        assertEquals(listOf("a.phone" to "a.phone.Main", "b.both" to "b.both.Tv"),
            apps.map { it.key to it.activity }.sortedBy { it.first })
    }
}
