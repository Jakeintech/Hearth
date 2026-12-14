package tv.hearth.launcher.home

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** A spare button on the remote, such as a TV maker's own, can be given to any app. */
@RunWith(RobolectricTestRunner::class)
class RemoteButtonTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val globe = ComponentName("com.example.globe", "com.example.globe.Main")

    private fun installGlobe() {
        val pm = shadowOf(app.packageManager)
        pm.addActivityIfNotPresent(globe)
        pm.addIntentFilterForActivity(globe, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER) })
    }

    private fun give(value: String) = Settings.Global.putString(app.contentResolver, "hearth_remote_button", value)

    private fun press(code: Int): List<Boolean> {
        val service = Robolectric.buildService(HomeKeyService::class.java).create().get()
        return listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).map { service.onKeyEventForTest(KeyEvent(it, code)) }
    }

    @Test fun remoteButton_readsACodeAndAPackage() {
        assertEquals(RemoteButton(4184, "com.example.globe"), remoteButton("4184=com.example.globe"))
        assertNull(remoteButton(null))
        assertNull(remoteButton("4184"))
        assertNull(remoteButton("x=com.example.globe"))
        assertNull(remoteButton("4184="))
        // Home has its own safeguards.
        assertNull(remoteButton("${KeyEvent.KEYCODE_HOME}=com.example.globe"))
    }

    @Test fun theChosenButton_opensTheChosenApp_andIsKeptFromTheSystem() {
        installGlobe()
        give("4184=com.example.globe")
        assertEquals(listOf(true, true), press(4184))
        assertEquals("com.example.globe", shadowOf(app).nextStartedActivity?.component?.packageName)
    }

    @Test fun otherButtons_andAMissingApp_areLeftToTheTv() {
        give("4184=com.example.globe")
        assertEquals(listOf(false, false), press(4184))
        installGlobe()
        assertEquals(listOf(false, false), press(KeyEvent.KEYCODE_BACK))
        give("")
        assertEquals(listOf(false, false), press(4184))
    }
}
