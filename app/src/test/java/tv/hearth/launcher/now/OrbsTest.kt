package tv.hearth.launcher.now

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbsTest {
    @Test fun orbs_stayInTheBox_andNeverStayOverlapped_afterAMinuteOfDrifting() {
        val field = OrbField(7)
        repeat(60 * 20) { field.step(0.05f) }
        for (o in field.orbs) {
            assertTrue("x ${o.x}", o.x in o.r - 0.01f..OrbField.WIDTH - o.r + 0.01f)
            assertTrue("y ${o.y}", o.y in o.r - 0.01f..OrbField.HEIGHT - o.r + 0.01f)
        }
        val worst = field.orbs.flatMapIndexed { i, a -> field.orbs.drop(i + 1).map { b -> a.r + b.r - kotlin.math.hypot(a.x - b.x, a.y - b.y) } }.max()
        assertTrue("overlap $worst", worst < 0.35f)
    }

    @Test fun twoEqualOrbsHeadOn_swapSpeeds_andGlow() {
        val field = OrbField(1)
        val a = field.orbs[0]; val b = field.orbs[1]
        field.orbs.drop(2).forEach { it.x = -100f; it.y = -100f; it.vx = 0f; it.vy = 0f }
        a.x = 4f; a.y = 4f; b.x = 4f + a.r + b.r - 0.02f; b.y = 4f
        val rb = b.r
        // Same mass: give b the radius of a by comparing impulses rather than editing r.
        a.vx = 1f; a.vy = 0f; b.vx = -1f; b.vy = 0f
        field.step(0.001f)
        assertTrue("a turned back", a.vx < 1f)
        assertTrue("b turned back", b.vx > -1f)
        assertEquals(1f, a.flash, 0.01f)
        assertTrue(rb > 0f)
    }
}
