package tv.hearth.launcher.now

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarbleTest {
    private fun course(seed: Int = 7, seconds: Float = 0.5f) = Course(seed, { seconds }, { false }, { 0.5f })

    @Test fun pads_areTheSameEveryTimeForASeed_andDifferAcrossSeeds() {
        assertEquals(course(7).x(5), course(7).x(5), 0f)
        assertEquals(course(7).y(9), course(7).y(9), 0f)
        assertTrue(course(7).x(5) != course(8).x(5))
    }

    @Test fun pads_runDownTheScreen_alternatingSides() {
        val c = course()
        for (j in 0 until 20) assertTrue(c.y(j + 1) > c.y(j))
        assertTrue(c.x(0) < 0f && c.x(1) > 0f && c.x(2) < 0f)
    }

    @Test fun aLongerGap_makesALongerDrop() {
        assertTrue(course(seconds = 1.0f).drop(0) > course(seconds = 0.2f).drop(0))
    }

    @Test fun aFlight_leavesRising_peaksAtTheApex_thenFallsOntoTheNextPad() {
        val c = course()
        val out = FloatArray(2)
        c.flight(3, 0f, out)
        assertEquals(c.y(3), out[1], 1e-4f)
        assertEquals(c.x(3), out[0], 1e-4f)
        c.flight(3, c.riseShare(3), out)
        assertEquals(c.y(3) - c.apex(3), out[1], 1e-4f)
        c.flight(3, 1f, out)
        assertEquals(c.y(4), out[1], 1e-4f)
        assertEquals(c.x(4), out[0], 1e-4f)
        // Up first, then down and past where it started.
        c.flight(3, c.riseShare(3) / 2, out)
        assertTrue(out[1] < c.y(3))
        c.flight(3, 0.95f, out)
        assertTrue(out[1] > c.y(3))
    }

    @Test fun gravity_isTheOneThatMakesTheFlightLastTheGap() {
        val c = course()
        val g = c.gravity(2, 0.6f)
        // Rise time a / v plus fall time from the apex, with that gravity, adds up to the gap.
        val a = c.apex(2)
        val total = Math.sqrt(2.0 * a / g) + Math.sqrt(2.0 * (a + c.drop(2)) / g)
        assertEquals(0.6, total, 1e-3)
    }

    @Test fun aHit_landsTheMarbleOnTheNextPad_andLightsIt() {
        val w = MarbleWorld(7)
        repeat(3) { w.step(0.05f) }
        // Past a quarter of the flight: the hit hurries the landing onto the hit.
        repeat(4) { w.step(0.05f) }
        val before = w.pad
        w.onset(0.8f, 0.2f)
        repeat(6) { w.step(0.02f) }
        assertEquals(before + 1, w.pad)
        assertTrue((w.glow[before + 1] ?: 0f) > 0.3f)
    }

    @Test fun withNoHits_itKeepsFalling_neverStandingStill() {
        val w = MarbleWorld(7)
        repeat(100) { w.step(0.05f) }
        assertTrue(w.pad >= 8)
    }

    @Test fun theCameraFollowsTheMarbleDown() {
        val w = MarbleWorld(7)
        repeat(100) { w.step(0.05f) }
        assertTrue(w.camY > 3f)
        assertTrue(Math.abs(w.camY - w.y) < 1.5f)
    }

    @Test fun glowAndRingsAndNotes_dieAway() {
        val w = MarbleWorld(7)
        repeat(20) { w.step(0.05f) }
        w.onset(0.9f, 0.5f)
        repeat(8) { w.step(0.02f) }
        assertTrue(w.glow.isNotEmpty())
        repeat(100) { w.step(0.05f) }
        assertTrue(w.rings.size <= 4 && w.notes.size <= 4)
    }

    @Test fun aLanding_squashesTheMarble_thenItRecovers() {
        val w = MarbleWorld(7)
        repeat(60) { w.step(0.05f) }
        var peak = 0f
        repeat(60) { w.step(0.02f); peak = maxOf(peak, w.squash) }
        assertTrue(peak > 0.5f)
        assertTrue(w.squash < peak)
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
        val w = MarbleWorld.preview(3)
        assertTrue(w.pad > 0)
    }

    @Test fun aLivelierSong_movesTheDustFaster() {
        val calm = MarbleWorld(1).also { it.mood = 0f }
        val driving = MarbleWorld(1).also { it.mood = 1f }
        repeat(10) { calm.step(0.05f); driving.step(0.05f) }
        assertTrue(driving.dust[0][1] < calm.dust[0][1] || driving.dust[0][1] > 0.9f)
    }
}

class WordTrackTest {
    private val song = listOf(
        Lyric(1_000, "one two three four"),
        Lyric(3_000, "five six"),
        Lyric(9_000, "seven"),
    )

    @Test fun theMarbleLandsOnEachWord_atTheWordsStart() {
        val track = WordTrack.of(song)
        val starts = wordStarts(listOf("one", "two", "three", "four"), 1_000, 3_000)
        assertEquals(0, track.pose(starts[1] - 1).pad)
        assertEquals(1, track.pose(starts[1]).pad)
        assertEquals(0f, track.pose(starts[1]).u, 0.01f)
    }

    @Test fun theFlightLastsExactlyAsLongAsTheGapBetweenTheWords() {
        val track = WordTrack.of(song)
        val s = wordStarts(listOf("one", "two", "three", "four"), 1_000, 3_000)
        val pose = track.pose((s[0] + s[1]) / 2)
        assertEquals((s[1] - s[0]) / 1000f, pose.seconds, 1e-3f)
        assertEquals(0.5f, pose.u, 0.05f)
        assertTrue(!pose.gliding)
    }

    @Test fun aLongRest_isRolledAcrossAsARunOfSmallRailPads_notOneGiantFall() {
        val track = WordTrack.of(song)
        val s = wordStarts(listOf("five", "six"), 3_000, 9_000)
        val during = track.pose(s[1] + 2_000)
        assertTrue(during.gliding)
        assertTrue(during.seconds < 0.6f)
        assertTrue(track.isRest(during.pad) || track.isRest(during.pad + 1))
        // And it lands on "seven" on time.
        assertTrue(track.pose(9_000).pad > during.pad)
        assertTrue(!track.isRest(track.pose(9_000).pad))
    }

    @Test fun beforeTheFirstWord_andAfterTheLast_itRests() {
        val track = WordTrack.of(song)
        assertEquals(0, track.pose(0).pad)
        assertEquals(0f, track.pose(0).u, 0f)
        assertEquals(track.pose(60_000).pad, track.pads - 1)
    }

    @Test fun paused_itSitsOnAPad_notMidAir() {
        val track = WordTrack.of(song)
        val s = wordStarts(listOf("one", "two", "three", "four"), 1_000, 3_000)
        assertEquals(0f, track.pose((s[0] + s[1]) / 2, playing = false).u, 0f)
    }

    @Test fun seeking_needsNoReplay_theSamePositionGivesTheSamePose() {
        val track = WordTrack.of(song)
        val a = track.pose(5_000)
        track.pose(1_000); track.pose(90_000)
        val b = track.pose(5_000)
        assertEquals(a.pad, b.pad)
        assertEquals(a.u, b.u, 0f)
    }

    @Test fun noWords_noTrack() {
        assertTrue(WordTrack.of(listOf(Lyric(0, ""), Lyric(5_000, " "))).isEmpty())
    }

    @Test fun aWordsRun_isWorldDriven_theWorldFollowsThePose() {
        val track = WordTrack.of(song)
        val w = MarbleWorld(7, track)
        val s = wordStarts(listOf("one", "two", "three", "four"), 1_000, 3_000)
        w.drive(track.pose(s[1] - 5))
        w.step(0.02f)
        assertEquals(0, w.pad)
        w.drive(track.pose(s[1] + 1))
        w.step(0.02f)
        assertEquals(1, w.pad)
        // Landing on a word lights its pad and lets a note go.
        assertTrue((w.glow[1] ?: 0f) > 0.3f)
        assertEquals(1, w.notes.size)
    }
}
