package tv.hearth.launcher.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EditTest {
    @Test fun neighbor_staysOnTheGrid() {
        assertNull(neighbor(0, Dir.Left, 6, 10))
        assertEquals(6, neighbor(0, Dir.Down, 6, 10))
        assertEquals(9, neighbor(5, Dir.Down, 6, 10))
        assertEquals(0, neighbor(6, Dir.Up, 6, 10))
        assertNull(neighbor(9, Dir.Right, 6, 10))
        assertNull(neighbor(2, Dir.Up, 6, 10))
        assertNull(neighbor(7, Dir.Down, 6, 10))
    }
}
