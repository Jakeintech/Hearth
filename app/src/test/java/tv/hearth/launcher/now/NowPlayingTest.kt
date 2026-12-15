package tv.hearth.launcher.now

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NowPlayingTest {
    private val minute = 60_000L
    private fun session(app: String, playing: Boolean = false, paused: Boolean = false, title: String? = "t", idle: Long = 0) =
        Session(app, playing, paused, title, idle)

    @Test fun whatIsPlayingWins_overSomethingPaused() =
        assertEquals(1, chooseSession(listOf(session("video", paused = true), session("music", playing = true)), shown = null))

    @Test fun somethingPausedStaysUp_ifItWasShowingOrPausedLately() {
        val old = session("video", paused = true, idle = 60 * minute)
        assertNull(chooseSession(listOf(old), shown = null))
        assertEquals(0, chooseSession(listOf(old), shown = "video"))
        assertEquals(0, chooseSession(listOf(session("music", paused = true, idle = minute)), shown = null))
    }

    @Test fun aSessionWithoutATitle_orStopped_isNotShown() {
        assertNull(chooseSession(listOf(session("a", playing = true, title = null)), shown = null))
        assertNull(chooseSession(listOf(session("a")), shown = "a"))
    }

    @Test fun position_movesOnWhilePlaying_andStandsStillWhenPaused_neverPastTheEnd() {
        assertEquals(70_000, positionAt(60_000, updatedAt = 1_000, speed = 1f, playing = true, duration = 200_000, now = 11_000))
        assertEquals(60_000, positionAt(60_000, updatedAt = 1_000, speed = 1f, playing = false, duration = 200_000, now = 11_000))
        assertEquals(65_000, positionAt(60_000, updatedAt = 1_000, speed = 1f, playing = true, duration = 65_000, now = 99_000))
    }

    /** Notification access is asked for only to see what is playing: no notification is to reach Hearth. */
    @Test fun theListener_tellsAndroidToSendItNoNotifications() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val info = app.packageManager.getServiceInfo(ComponentName(app, NowListenerService::class.java), PackageManager.GET_META_DATA)
        assertEquals(
            "conversations|alerting|silent|ongoing",
            info.metaData.getString("android.service.notification.disabled_filter_types"),
        )
        assertEquals(emptyList<String>(), NowListenerService::class.java.declaredMethods.map { it.name })
    }

    @org.junit.Test fun clockText_showsMinutesAndSeconds_andHoursOnlyWhenThereAreSome() {
        org.junit.Assert.assertEquals("0:00", clockText(-5))
        org.junit.Assert.assertEquals("3:05", clockText(185_000))
        org.junit.Assert.assertEquals("1:02:05", clockText(3_725_000))
    }
}
