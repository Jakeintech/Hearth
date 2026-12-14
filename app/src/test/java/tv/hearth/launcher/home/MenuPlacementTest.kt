package tv.hearth.launcher.home

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class MenuPlacementTest {
    private val screen = IntSize(960, 540)

    @Test fun menuOffset_startsAtTheTilesLeft_centredOnIt() =
        assertEquals(IntOffset(343, 389), menuOffset(IntRect(343, 412, 468, 487), IntSize(234, 120), screen, 20))

    @Test fun menuOffset_staysOnScreen_atTheRightAndBottom() =
        assertEquals(IntOffset(706, 320), menuOffset(IntRect(790, 440, 915, 515), IntSize(234, 200), screen, 20))

    @Test fun menuOffset_tallerThanTheScreen_startsAtTheTop() =
        assertEquals(20, menuOffset(IntRect(45, 412, 170, 487), IntSize(234, 900), screen, 20).y)
}
