package tv.hearth.launcher.now

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BeatClockTest {
    private fun feed(c: BeatClock, period: Float, count: Int, start: Float = 0f, jitter: (Int) -> Float = { 0f }) {
        for (i in 0 until count) c.hit(start + i * period + jitter(i), 0.8f, 0.1f)
    }

    @Test fun aSteadyPulse_isFoundAndLocked() {
        val c = BeatClock()
        feed(c, 0.5f, 16)
        assertTrue(c.locked(8f))
        assertEquals(0.5f, c.period, 0.02f)
    }

    @Test fun beatsAreCalledOnThePulse_notBetweenHits() {
        val c = BeatClock()
        feed(c, 0.5f, 16)
        val n = c.next(8.1f)
        // The pulse sat on whole half-seconds; the next beat after 8.1 is 8.5.
        assertEquals(8.5f, n, 0.04f)
    }

    @Test fun hitsAtDoubleTime_foldIntoTheSameBeat() {
        val c = BeatClock()
        feed(c, 0.25f, 40)
        assertEquals(0.5f, c.period, 0.03f)
    }

    @Test fun aLittleJitter_keepsTheBeatSteady() {
        val c = BeatClock()
        feed(c, 0.46f, 24) { if (it % 2 == 0) 0.02f else -0.02f }
        assertEquals(0.46f, c.period, 0.03f)
        val b1 = c.next(7.0f)
        val b2 = c.next(b1 + 0.01f)
        assertEquals(c.period, b2 - b1, 0.01f)
    }

    @Test fun randomHits_arenotABeat() {
        val c = BeatClock()
        val t = floatArrayOf(0.0f, 0.37f, 0.52f, 1.31f, 1.44f, 2.51f, 2.96f, 3.02f, 4.6f, 5.17f, 5.9f)
        t.forEach { c.hit(it, 0.8f, 0.2f) }
        assertFalse(c.locked(6f) && c.period in 0.2f..0.3f)
    }

    @Test fun silence_losesTheLock() {
        val c = BeatClock()
        feed(c, 0.5f, 16)
        assertTrue(c.locked(8f))
        assertFalse(c.locked(12f))
    }

    @Test fun aTempoChange_isFollowed() {
        val c = BeatClock()
        feed(c, 0.6f, 14)
        feed(c, 0.4f, 24, start = 9f)
        assertTrue("period ${c.period}", abs(c.period - 0.4f) < 0.05f)
    }
}
