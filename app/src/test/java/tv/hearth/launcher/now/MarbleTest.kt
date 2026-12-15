package tv.hearth.launcher.now

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarbleTest {
    @Test fun pads_areTheSameEveryTimeForASeed_andDifferAcrossSeeds() {
        val a = MarbleWorld(5).pad(7)
        val b = MarbleWorld(5).pad(7)
        assertEquals(a.x, b.x, 0f)
        assertEquals(a.width, b.width, 0f)
        assertTrue(MarbleWorld(5).pad(7).x != MarbleWorld(99).pad(7).x)
    }

    @Test fun aHit_sendsTheMarbleToTheNextPad_andLightsTheOneItLeft() {
        val w = MarbleWorld(1)
        w.onset(0.8f, 0.1f)
        assertTrue((w.glow[0] ?: 0f) > 0.5f)
        repeat(30) { w.step(0.02f) }
        assertEquals(1, w.from)
        assertEquals(1, w.to)
        assertEquals(1f, w.along(), 0.001f)
        assertTrue(w.height() < 0.05f)
    }

    @Test fun midHop_theMarbleIsAboveThePads_andFartherOnAfterEachHit() {
        val w = MarbleWorld(1)
        w.onset(1f, 0.5f)
        w.step(0.15f)
        assertTrue(w.height() > 0.3f)
        repeat(3) { w.onset(0.5f, 0.5f); repeat(30) { w.step(0.02f) } }
        assertEquals(4f, w.along(), 0.001f)
    }

    @Test fun aHitMidHop_doesNotLoseGround() {
        val w = MarbleWorld(2)
        w.onset(0.6f, 0.5f)
        w.step(0.1f)
        w.onset(0.6f, 0.5f)
        repeat(40) { w.step(0.02f) }
        assertTrue(w.along() >= 2f)
    }

    @Test fun theCameraFollowsTheMarble() {
        val w = MarbleWorld(3)
        repeat(6) { w.onset(0.6f, 0.5f); repeat(30) { w.step(0.02f) } }
        repeat(100) { w.step(0.02f) }
        assertEquals(6f, w.cameraAt, 0.05f)
    }

    @Test fun glowAndRings_dieAway() {
        val w = MarbleWorld(4)
        w.onset(1f, 0.9f)
        repeat(200) { w.step(0.02f) }
        assertTrue(w.rings.isEmpty())
        assertTrue(w.glow.isEmpty())
    }

    @Test fun onsetDetector_findsAJump_andIgnoresSteadySound() {
        val d = OnsetDetector()
        val quiet = FloatArray(48) { 0.2f }
        var t = 0L
        var hits = 0
        repeat(30) { t += 50; if (d.feed(quiet, t) != null) hits++ }
        assertEquals(0, hits)
        val loud = FloatArray(48) { if (it < 8) 0.95f else 0.3f }
        val hit = d.feed(loud, t + 50)
        assertNotNull(hit)
        assertTrue(hit!!.band < 0.3f)
        assertNull(d.feed(quiet, t + 100))
    }

    @Test fun onsetDetector_waitsBetweenHits() {
        val d = OnsetDetector(minGapMillis = 200)
        val a = FloatArray(48) { 0.1f }
        val b = FloatArray(48) { 0.9f }
        var t = 0L
        repeat(20) { t += 50; d.feed(a, t) }
        assertNotNull(d.feed(b, t + 50))
        assertNull(d.feed(a, t + 100))
        assertNull(d.feed(b, t + 150))
    }

    @Test fun preview_hasTheMarbleMidRun() {
        val w = MarbleWorld.preview(7)
        assertTrue(w.along() > 1f)
    }
}
