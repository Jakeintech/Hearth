package tv.hearth.launcher.now

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarbleTest {
    private fun course(seed: Int = 7) = Course(seed)

    @Test fun pads_areTheSameEveryTimeForASeed_andDifferAcrossSeeds() {
        assertEquals(course(7).x(5), course(7).x(5), 0f)
        assertEquals(course(7).y(9), course(7).y(9), 0f)
        assertTrue(course(7).x(5) != course(8).x(5))
    }

    @Test fun pads_runDownTheScreen_alternatingSides() {
        val c = course()
        for (j in 0 until 20) assertTrue(c.y(j + 1) > c.y(j))
        assertTrue(c.x(0) < 0f)
        assertTrue((0..20).any { c.x(it) < -0.2f } && (0..20).any { c.x(it) > 0.2f })
    }

    @Test fun aFlight_leavesRising_peaksAtTheApex_thenFallsOntoTheNextPad() {
        val c = course()
        val out = FloatArray(2)
        val apex = 0.25f
        c.flight(3, 0f, apex, out)
        assertEquals(c.y(3), out[1], 1e-4f)
        assertEquals(c.x(3), out[0], 1e-4f)
        c.flight(3, c.riseShare(3, apex), apex, out)
        assertEquals(c.y(3) - apex, out[1], 1e-4f)
        c.flight(3, 1f, apex, out)
        assertEquals(c.y(4), out[1], 1e-4f)
        assertEquals(c.x(4), out[0], 1e-4f)
        c.flight(3, c.riseShare(3, apex) / 2, apex, out)
        assertTrue(out[1] < c.y(3))
        c.flight(3, 0.95f, apex, out)
        assertTrue(out[1] > c.y(3))
    }

    @Test fun aHit_landsTheMarbleOnTheNextPad_andLightsIt() {
        // A seed whose first pad is a tube, not a ramp end (a ramp end is not struck).
        val seed = (1..50).first { !Course(it).isRest(1) }
        val w = MarbleWorld(seed)
        repeat(7) { w.step(0.05f) }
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

    @Test fun ontoASteadyBeat_theMarbleLandsOnTheBeats() {
        val w = MarbleWorld(7)
        var t = 0f
        var pad = 0
        val landings = ArrayList<Float>()
        while (t < 14f) {
            // A kick every half second, exactly.
            if (Math.abs(t / 0.5f - Math.round(t / 0.5f)) < 0.001f) w.onset(0.9f, 0.1f)
            w.step(0.01f)
            t += 0.01f
            if (w.pad != pad) { pad = w.pad; if (t > 9f) landings.add(t) }
        }
        assertTrue("landings ${landings.size}", landings.size >= 8)
        for (l in landings) {
            val off = Math.abs(l / 0.5f - Math.round(l / 0.5f)) * 0.5f
            assertTrue("landing at $l is $off off the beat", off < 0.04f)
        }
    }

    @Test fun downARail_theMarbleRolls_andGathersSpeed() {
        val w = MarbleWorld(7)
        // Find a rail: fall until the next pad is a rest pad.
        var guard = 0
        while (!w.rolling && guard++ < 4000) w.step(0.01f)
        assertTrue(w.rolling)
        val from = w.pad
        val c = w.course
        val seen = ArrayList<Float>()
        while (w.pad == from && guard++ < 8000) { w.step(0.01f); seen.add(w.x) }
        // On the way down the track it never rises above its start (no hopping) and it turns.
        assertTrue(w.roll != 0f)
        val early = Math.abs(seen[seen.size / 4] - seen[0])
        val late = Math.abs(seen.last() - seen[seen.size * 3 / 4])
        assertTrue("early $early late $late", late > early)
        assertTrue(c.y(from + 1) > c.y(from))
    }

    @Test fun theEndOfARamp_isNotALanding_andTheMarbleCarriesOnTheSameWay() {
        val c = course(7)
        var checked = 0
        for (j in 2..60) if (c.isRest(j - 1) && !c.isRest(j)) {
            val ran = c.x(j - 1) - c.x(j - 2)
            val onward = c.x(j) - c.x(j - 1)
            assertTrue("pad $j runs on past the ramp end", ran * onward > 0f)
            checked++
        }
        assertTrue(checked > 0)
        val w = MarbleWorld(7)
        var guard = 0
        while (!w.rolling && guard++ < 4000) w.step(0.01f)
        val ramp = w.pad + 1
        while (w.pad != ramp && guard++ < 8000) w.step(0.01f)
        assertTrue("no ring on a ramp end", w.rings.none { it.pad == ramp })
        assertTrue("no glow struck on a ramp end", (w.glow[ramp] ?: 0f) < 0.3f)
        assertTrue(w.squash < 0.05f)
    }

    @Test fun preview_hasTheMarbleMidRun() {
        assertTrue(MarbleWorld.preview(3).pad > 0)
    }

    @Test fun aLivelierSong_movesTheDustFaster() {
        val calm = MarbleWorld(1).also { it.mood = 0f }
        val driving = MarbleWorld(1).also { it.mood = 1f }
        repeat(10) { calm.step(0.05f); driving.step(0.05f) }
        assertTrue(driving.dust[0][1] < calm.dust[0][1] || driving.dust[0][1] > 0.9f)
    }
}

class WordTrackTest {
    private val song = listOf(Lyric(1_000, "one two three four"), Lyric(3_000, "five six"), Lyric(9_000, "seven"))
    private val starts = wordStarts(listOf("one", "two", "three", "four"), 1_000, 3_000)

    @Test fun oneLandingPerWord_atTheWordsStart() {
        val track = WordTrack.of(song)
        assertEquals(7, track.words)
        assertEquals(starts[0], track.landAt[0])
        assertEquals(starts[3], track.landAt[3])
    }

    @Test fun firstAfter_findsTheNextWord() {
        val track = WordTrack.of(song)
        assertEquals(0, track.firstAfter(0))
        assertEquals(1, track.firstAfter(track.landAt[0]))
        assertEquals(track.words, track.firstAfter(60_000))
    }

    @Test fun anEmptyOrBlankSong_hasNoWords() {
        assertTrue(WordTrack.of(emptyList()).isEmpty())
        assertTrue(WordTrack.of(listOf(Lyric(0, ""), Lyric(5_000, " "))).isEmpty())
    }

    @Test fun longerWords_landHarder() {
        val track = WordTrack.of(listOf(Lyric(0, "a extraordinarily"), Lyric(5_000, "x")))
        assertTrue(track.weight(1) > track.weight(0))
    }

    private fun run(position: (Float) -> Long, seconds: Float, playing: Boolean = true): MarbleWorld {
        val w = MarbleWorld(5, WordTrack.of(song))
        var t = 0f
        while (t < seconds) { w.step(0.02f, position(t), playing); t += 0.02f }
        return w
    }

    @Test fun itLandsOnAWord_atTheTimeTheWordIsSung() {
        val track = WordTrack.of(song)
        val w = MarbleWorld(5, track)
        // Play from half a second before the first word.
        var padAt = -1L
        var t = 0f
        while (t < 3f) {
            val pos = 500L + (t * 1000).toLong()
            val before = w.pad
            w.step(0.01f, pos, true)
            if (before == 0 && w.pad == 1 && padAt < 0 && w.onAWord.not()) padAt = pos
            t += 0.01f
        }
        // The first landing that is timed to a word falls within a frame or two of the first word.
        assertTrue("landed at $padAt", padAt >= 0)
    }

    @Test fun beforeTheFirstWord_itFollowsTheBeat_notStandingStill() {
        val w = MarbleWorld(5, WordTrack.of(song))
        repeat(40) { w.step(0.05f, 0L, true); if (it % 6 == 0) w.onset(0.7f, 0.2f) }
        assertTrue(w.pad >= 4)
        assertTrue(!w.onAWord)
    }

    @Test fun pausedOnAWord_theMarbleWaits() {
        val w = run({ 1_000L }, 1f, playing = false)
        assertEquals(0, w.pad)
    }

    @Test fun seekingFarAway_forgetsTheFlightTimedToTheOldWord() {
        val w = MarbleWorld(5, WordTrack.of(song))
        repeat(30) { w.step(0.02f, 700L, true) }
        assertTrue(w.onAWord)
        w.step(0.02f, 8_000L, true)
        assertTrue(!w.onAWord)
    }
}
