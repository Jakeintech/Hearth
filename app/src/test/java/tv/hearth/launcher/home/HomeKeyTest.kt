package tv.hearth.launcher.home

import android.view.KeyEvent.ACTION_DOWN
import android.view.KeyEvent.ACTION_UP
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_HOME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.hearth.launcher.home.KeyDecision.Consume
import tv.hearth.launcher.home.KeyDecision.ConsumeAndOpen
import tv.hearth.launcher.home.KeyDecision.Pass

class HomeKeyTest {
    @Test
    fun homeKeyDecision_onlyTakesHome_andOnlyWhenHearthCanOpen() {
        assertEquals(Consume, homeKeyDecision(KEYCODE_HOME, ACTION_DOWN, canOpen = true))
        assertEquals(ConsumeAndOpen, homeKeyDecision(KEYCODE_HOME, ACTION_UP, canOpen = true))
        assertEquals(Pass, homeKeyDecision(KEYCODE_HOME, ACTION_DOWN, canOpen = false))
        assertEquals(Pass, homeKeyDecision(KEYCODE_HOME, ACTION_UP, canOpen = false))
        assertEquals(Pass, homeKeyDecision(KEYCODE_BACK, ACTION_UP, canOpen = true))
    }

    @Test
    fun canOpenHome_givesUp_whenARequestWasNeverAnswered() {
        assertTrue(canOpenHome(requestedAt = 0, resumedAt = 0, now = 10_000))
        assertTrue(canOpenHome(requestedAt = 10_000, resumedAt = 10_400, now = 60_000))
        assertTrue(canOpenHome(requestedAt = 10_000, resumedAt = 500, now = 11_000))
        assertFalse(canOpenHome(requestedAt = 10_000, resumedAt = 500, now = 14_000))
    }

    @Test
    fun canOpenHome_afterAReboot_forgetsOldTimes() {
        assertTrue(canOpenHome(requestedAt = 90_000, resumedAt = 500, now = 5_000))
    }

    @Test fun canOpenHome_aResumeFromBeforeTheReboot_answersNothing() {
        assertFalse(canOpenHome(requestedAt = 3_600_000, resumedAt = 360_000_000, now = 3_610_000))
    }
}
