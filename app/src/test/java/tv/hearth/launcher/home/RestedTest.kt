package tv.hearth.launcher.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Running along the dock must not load every app's pictures on the way. */
@RunWith(RobolectricTestRunner::class)
class RestedTest {
    @get:Rule val rule = createComposeRule()

    @Test fun rested_isNullWhileMoving_andTheValueOnceItHolds() {
        var focused by mutableStateOf("a")
        var seen: String? = "unset"
        rule.mainClock.autoAdvance = false
        rule.setContent { seen = rested(focused, 400) }
        rule.mainClock.advanceTimeBy(100)
        assertNull(seen)
        rule.mainClock.advanceTimeBy(500)
        assertEquals("a", seen)
        rule.runOnUiThread { focused = "b"; Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(100)
        assertNull(seen)
        rule.mainClock.advanceTimeBy(500)
        assertEquals("b", seen)
    }
}
