package tv.hearth.launcher.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.hearth.launcher.apps.AppEntry

class HomeStateTest {
    private fun apps(n: Int) = (0 until n).map { AppEntry("app$it", "App $it", "Main") }

    @Test fun dockIsFirstRow_restIsChunked() {
        val state = homeState(apps(14), columns = 6, focused = null, lastIndex = 0)
        assertEquals(6, state.dock.size)
        assertEquals(listOf(6, 2), state.rows.map { it.size })
        assertEquals("app0", state.focused)
    }

    @Test fun focusedAppKept_whenStillThere() {
        assertEquals("app8", homeState(apps(14), 6, "app8", 8).focused)
    }

    @Test fun focusedAppRemoved_focusMovesToSameIndex_orTheLastApp() {
        val left = apps(14).filterNot { it.key == "app8" }
        assertEquals("app9", homeState(left, 6, "app8", 8).focused)
        assertEquals("app2", homeState(apps(3), 6, "app8", 8).focused)
    }

    @Test fun noApps_emptyDockAndNullFocus() {
        val state = homeState(emptyList(), 6, "app1", 1)
        assertTrue(state.dock.isEmpty() && state.rows.isEmpty())
        assertNull(state.focused)
    }
}
