package tv.hearth.launcher.home

import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import tv.hearth.launcher.HomeActivity
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class HomeHealthTest {
    private fun resumedAt() = RuntimeEnvironment.getApplication()
        .getSharedPreferences("home_health", Context.MODE_PRIVATE).getLong("resumed", 0)

    /** A crash while the first screen is drawn must not count as a healthy start. */
    @Test fun health_isRecordedOnlyAfterTheScreenHasRunAWhile() {
        shadowOf(android.os.Looper.getMainLooper()).pause()
        Robolectric.buildActivity(HomeActivity::class.java).create().start().resume()
        assertEquals(0, resumedAt())
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertTrue(resumedAt() > 0)
    }

    /** Pressing Home on Hearth goes back to the first app, as the TV button does on tvOS. */
    @Test fun theHomeButtonService_saysItWasHome() {
        val service = Robolectric.buildService(HomeKeyService::class.java).create().get()
        service.onKeyEventForTest(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_HOME))
        service.onKeyEventForTest(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_HOME))
        assertTrue(shadowOf(service).nextStartedActivity.hasCategory(Intent.CATEGORY_HOME))
    }
}
