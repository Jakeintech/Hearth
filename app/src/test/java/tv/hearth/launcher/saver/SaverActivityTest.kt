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

/** Back on the first app shows moving flyovers when Aerial Views is installed. */
@RunWith(RobolectricTestRunner::class)
class SaverActivityTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val flyovers = ComponentName("com.neilturner.aerialviews", "com.neilturner.aerialviews.ui.screensaver.TestActivity")

    @Test fun withAerialViews_itsFlyoversPlay() {
        shadowOf(app.packageManager).addActivityIfNotPresent(flyovers)
        shadowOf(app).checkActivities(true)
        val saver = Robolectric.buildActivity(SaverActivity::class.java).create().get()
        assertEquals(flyovers, shadowOf(app).nextStartedActivity?.component)
        assertTrue(saver.isFinishing)
    }

    @Test fun otherwise_hearthShowsItsOwnPictures() {
        shadowOf(app).checkActivities(true)
        val saver = Robolectric.buildActivity(SaverActivity::class.java).create().get()
        assertFalse(saver.isFinishing)
    }
}
