package tv.hearth.launcher.saver

import android.app.Application
import android.content.ComponentName
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Back on the first app shows the TV's own screensaver, such as moving flyovers, when it has one. */
@RunWith(RobolectricTestRunner::class)
class SaverActivityTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val tv = ComponentName("com.android.systemui", "com.android.systemui.Somnambulator")

    @Test fun onATvThatCanStartItsScreensaver_thatOneStarts() {
        shadowOf(app.packageManager).addActivityIfNotPresent(tv)
        shadowOf(app).checkActivities(true)
        val saver = Robolectric.buildActivity(SaverActivity::class.java).create().get()
        assertEquals(tv, shadowOf(app).nextStartedActivity?.component)
        assertTrue(saver.isFinishing)
    }

    @Test fun otherwise_hearthShowsItsOwnPictures() {
        shadowOf(app).checkActivities(true)
        val saver = Robolectric.buildActivity(SaverActivity::class.java).create().get()
        assertFalse(saver.isFinishing)
    }
}
