package tv.hearth.launcher.home

import org.junit.Assert.assertEquals
import org.junit.Test

/** Distances on the 540 high canvas, where a focused dock tile rests at 411. */
class ShelfScrollTest {
    private fun scroll(offset: Float) = shelfScroll(offset, size = 77f, container = 540f, margin = 40f, restTop = 411f)

    @Test fun atRest_doesNotScroll() = assertEquals(0f, scroll(411f), 0f)

    @Test fun belowTheScreen_scrollsJustIntoView() = assertEquals(177f, scroll(600f), 0f)

    @Test fun aboveRest_comesBackDownToRest() = assertEquals(-150f, scroll(261f), 0f)

    @Test fun lowButVisible_doesNotScroll() = assertEquals(0f, scroll(420f), 0f)
}
