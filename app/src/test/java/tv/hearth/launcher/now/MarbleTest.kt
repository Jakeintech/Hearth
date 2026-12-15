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

    @Test fun eachHit_letsGoANote_pickedByWhereItLanded_andItFadesAway() {
        val w = MarbleWorld(1)
        w.onset(0.6f, 0.1f)
        assertEquals(2, w.notes.last().kind)
        w.onset(0.6f, 0.5f)
        assertEquals(0, w.notes.last().kind)
        w.onset(0.6f, 0.9f)
        assertEquals(1, w.notes.last().kind)
        repeat(150) { w.step(0.02f) }
        assertTrue(w.notes.isEmpty())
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
        val before = track.pose(starts[1] - 1, true)
        val at = track.pose(starts[1], true)
        assertEquals(0, before.landed)
        assertEquals(1, at.landed)
        assertEquals(1f, at.along - 1f + 1f, 0.01f)
    }

    @Test fun aHopLeavesOneWordEarlier_soTheFlightLastsAsLongAsTheWordBefore() {
        val track = WordTrack.of(song)
        val s = wordStarts(listOf("one", "two", "three", "four"), 1_000, 3_000)
        val mid = track.pose((s[0] + s[1]) / 2, true, 0.6f)
        assertTrue(mid.height > 0.05f)
        assertTrue(mid.along > 0f && mid.along < 1f)
        assertTrue(!mid.gliding)
    }

    @Test fun aLongRest_isRolledAcrossAsARunOfSmallPads_notOneGiantLeap() {
        val track = WordTrack.of(song)
        // After "six" the next word is some seconds away: the marble is gliding, low.
        val s = wordStarts(listOf("five", "six"), 3_000, 9_000)
        val during = track.pose(s[1] + 2_000, true, 0.6f)
        assertTrue(during.gliding)
        assertTrue(during.height < 0.15f)
        val landedAtSeven = track.pose(9_000, true)
        assertTrue(landedAtSeven.landed > during.landed)
    }

    @Test fun beforeTheFirstWord_andAfterTheLast_itRests() {
        val track = WordTrack.of(song)
        assertEquals(0f, track.pose(0, true).along, 0f)
        assertTrue(track.pose(60_000, true).height < 0.05f)
    }

    @Test fun paused_itSitsOnAPad_notMidAir() {
        val track = WordTrack.of(song)
        val s = wordStarts(listOf("one", "two", "three", "four"), 1_000, 3_000)
        assertTrue(track.pose((s[0] + s[1]) / 2, false).height < 0.05f)
    }

    @Test fun longerFlightsLeapHigher() {
        assertTrue(WordTrack.heightFor(700, 5) > WordTrack.heightFor(200, 5))
        assertTrue(WordTrack.heightFor(100, 3) < 0.3f)
    }

    @Test fun noWords_noTrack() {
        assertTrue(WordTrack.of(listOf(Lyric(0, ""), Lyric(5_000, " "))).isEmpty())
    }

    @Test fun padsAcrossARest_areRails_andTheOnesOnWordsAreNot() {
        val track = WordTrack.of(song)
        val s = wordStarts(listOf("five", "six"), 3_000, 9_000)
        val during = track.pose(s[1] + 2_000, true)
        assertTrue(track.isRest(during.landed) || track.isRest(during.landed + 1))
        assertTrue(!track.isRest(0))
        assertTrue(!track.isRest(track.pose(1_000, true).landed))
    }
}
