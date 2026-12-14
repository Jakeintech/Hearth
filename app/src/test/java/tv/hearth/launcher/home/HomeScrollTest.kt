package tv.hearth.launcher.home

import org.junit.Assert.assertEquals
import org.junit.Test

/** The values are what tvOS 27.2 did, in dp: see docs/tvos-measurements.md. */
class HomeScrollTest {
    private fun scroll(row: Int, current: Int) = scrollFor(row, current.toFloat(), tileHeight = 75f).toInt()

    @Test fun dock_isTheRestPosition() = assertEquals(0, scroll(0, 556))

    @Test fun leavingTheDock_jumpsThePageUp() = assertEquals(362, scroll(1, 0))

    @Test fun down_scrollsOnlyOnceTheRowPassesTheLowerLimit() {
        assertEquals(362, scroll(2, 362))
        assertEquals(426, scroll(3, 362))
        assertEquals(556, scroll(4, 426))
    }

    @Test fun up_movesWithinTheScreen_untilTheUpperLimit() {
        assertEquals(556, scroll(3, 556))
        assertEquals(556, scroll(2, 556))
        assertEquals(452, scroll(1, 556))
    }
}
