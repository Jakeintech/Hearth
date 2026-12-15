package tv.hearth.launcher.now

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2

class MarbleTest {
    private fun course(seed: Int = 7, stops: Int = 60, feel: Feel = Feel(), period: Float = 0.5f) =
        Course(seed).also { c -> repeat(stops) { c.lay(feel, period) } }

    /** Runs a world to a steady beat of [period], calling [each] after every frame with the time. */
    private fun play(seed: Int, period: Double, seconds: Double, feel: (Double) -> Feel = { Feel() }, words: WordTrack? = null, frame: Float = 0.033f, each: (MarbleWorld, Double, Int) -> Unit) {
        val w = MarbleWorld(seed, words)
        var t = 0.0
        while (t < seconds) {
            val landed = w.step(t, frame, BeatGrid(0.13, period, 1f), feel(t), (t * 1000).toLong())
            each(w, t, landed)
            t += frame
        }
    }

    @Test fun tubes_areTheSameEveryTimeForASeed_andDifferAcrossSeeds() {
        fun shape(seed: Int) = course(seed).stops.map { it.x to it.y }
        assertEquals(shape(7), shape(7))
        assertTrue(shape(7) != shape(8))
    }

    @Test fun tubes_runDownTheWall_inRows_driftingLeft() {
        val s = course().stops
        for (j in 1..s.lastIndex) assertTrue(s[j].y > s[j - 1].y)
        assertTrue(s.zipWithNext().any { (a, b) -> b.x > a.x } && s.zipWithNext().any { (a, b) -> b.x < a.x })
        assertTrue(s.last().x < s.first().x - 2f)
        // Never changing sides on every beat: at least two in a row one way.
        val ways = s.zipWithNext { a, b -> if (b.x >= a.x) 1 else -1 }
        assertTrue(ways.windowed(3).none { (a, b, c) -> a == c && a != b && b == 1 })
    }

    @Test fun tubes_neverCrossOneAnother() {
        for (seed in 1..12) for (part in Part.entries) for (period in floatArrayOf(0.34f, 0.5f, 0.78f)) {
            val s = course(seed, 60, Feel(0.5f, part), period).stops
            for (i in s.indices) for (j in i + 1..minOf(i + 9, s.lastIndex)) {
                val dx = s[j].x - s[i].x
                val dy = s[j].y - s[i].y
                val across = abs(dx * 0.643f + dy * 0.766f)
                val along = abs(dx * 0.766f - dy * 0.643f)
                assertTrue("seed $seed $part $period: $i and $j, across $across along $along", across > 0.07f || along > 0.24f)
            }
        }
    }

    @Test fun aWire_joinsTheTubeAboveToTheTubeBelow_andNeverRunsUphill() {
        for (part in Part.entries) {
            val c = course(feel = Feel(0.5f, part))
            val rides = c.stops.indices.mapNotNull { j -> c.ride(j)?.let { j to it } }
            assertTrue(rides.isNotEmpty())
            for ((j, r) in rides) {
                assertEquals(c.stops[j - 1].touchX, r.x(0f), 1e-4f)
                assertEquals(c.stops[j - 1].touchY, r.y(0f), 1e-4f)
                assertEquals(c.stops[j].touchX, r.x(1f), 1e-4f)
                assertEquals(c.stops[j].touchY, r.y(1f), 1e-4f)
                for (k in 1..50) assertTrue(r.y(k / 50f) >= r.y((k - 1) / 50f))
            }
        }
    }

    @Test fun wires_followTheSong() {
        fun slope(f: Feel, period: Float) = Course.wire(f, period).let { (run, drop) -> Math.toDegrees(atan2(drop, run).toDouble()) }
        fun size(f: Feel, period: Float) = Course.wire(f, period).let { (run, drop) -> Math.hypot(run.toDouble(), drop.toDouble()) }
        val normal = Feel(0.5f, Part.Normal)
        // Quick songs: short and steep. Slow ones: long and gentle.
        assertTrue(slope(normal, 0.375f) > slope(normal, 0.5f) && slope(normal, 0.5f) > slope(normal, 0.8f))
        assertTrue(size(normal, 0.375f) < size(normal, 0.8f))
        // A quiet passage is the gentlest, a chorus the biggest.
        assertTrue(slope(Feel(0.2f, Part.Quiet), 0.5f) < 12)
        assertTrue(size(Feel(0.9f, Part.Chorus), 0.5f) > 1.2 * size(normal, 0.5f))
    }

    @Test fun aChorus_opensWithAWire() {
        val c = course(stops = 8)
        val before = c.stops.size
        c.lay(Feel(0.9f, Part.Chorus), 0.5f)
        assertTrue(c.stops[before].ride)
    }

    @Test fun aRide_takesTheMarbleDownTheWire_andGathersSpeed() {
        val c = course()
        val r = c.ride(c.stops.indexOfFirst { it.ride })!!
        val half = r.at(0.5f)
        val first = Math.hypot((r.x(half) - r.x(0f)).toDouble(), (r.y(half) - r.y(0f)).toDouble())
        val second = Math.hypot((r.x(1f) - r.x(half)).toDouble(), (r.y(1f) - r.y(half)).toDouble())
        assertEquals(first, second, 0.1 * first)
        var last = 0f
        var early = 0f
        var late = 0f
        play(3, 0.5, 30.0) { w, _, landed ->
            if (w.rolling && landed == 0) { if (w.u < 0.4f) early = maxOf(early, abs(w.x - last)) else if (w.u > 0.6f) late = maxOf(late, abs(w.x - last)) }
            last = w.x
        }
        assertTrue("early $early late $late", late > early)
    }

    @Test fun ontoASteadyBeat_everyLandingIsOnTheBeat() {
        for (period in doubleArrayOf(0.36, 0.5, 0.7)) {
            val off = ArrayList<Double>()
            play(7, period, 30.0, frame = 0.02f) { _, t, landed -> if (landed > 0 && t > 4) off.add(abs((t - 0.13) / period - Math.rint((t - 0.13) / period)) * period) }
            assertTrue("${off.size} landings", off.size > 15)
            assertTrue("worst ${off.max()} at $period", off.max() < 0.04)
        }
    }

    @Test fun ridesStartAndEnd_onBeats() {
        val s = course().stops
        for (j in 1..s.lastIndex) if (s[j].ride) {
            assertEquals(Math.rint(s[j].beat), s[j].beat, 1e-9)
            assertEquals(Math.rint(s[j - 1].beat), s[j - 1].beat, 1e-9)
        }
    }

    @Test fun theMarble_landsOnTopOfEachTube_andBouncesBetween() {
        var rose = false
        var pad = 0
        play(7, 0.5, 20.0, frame = 0.01f) { w, _, landed ->
            if (landed > 0) {
                val s = w.course.stops[w.pad]
                assertTrue(abs(w.x - s.touchX) < 0.02f && abs(w.y - s.touchY) < 0.03f)
                pad = w.pad
            } else if (!w.rolling && w.y < w.course.stops[pad].touchY - 0.02f) rose = true
        }
        assertTrue(rose)
    }

    @Test fun nothingEverPassesBehindTheTitle() {
        val parts = listOf(Feel(), Feel(0.9f, Part.Chorus), Feel(0.2f, Part.Quiet), Feel(0.7f))
        for (seed in 1..20) for (period in doubleArrayOf(0.34, 0.42, 0.5, 0.62, 0.78)) {
            play(seed, period, 90.0, { parts[(it / 14).toInt() % 4] }) { w, t, _ ->
                for (j in maxOf(0, w.pad - 14)..minOf(w.course.stops.lastIndex, w.pad + 10)) {
                    val s = w.course.stops[j]
                    val hidden = w.screenX(s.x - TUBE_HALF_W) < 0.355f * WIDE && w.screenX(s.x + TUBE_HALF_W) > 0f &&
                        w.screenY(s.y - TUBE_HALF_H) < 0.34f && w.screenY(s.y + TUBE_HALF_H) > MarbleWorld.TITLE_TOP
                    assertTrue("seed $seed period $period at $t: tube $j at ${w.screenX(s.x) / WIDE}, ${w.screenY(s.y)}", !hidden)
                }
                assertTrue(w.screenX(w.x) > 0.355f * WIDE || w.screenY(w.y) > 0.345f)
            }
        }
    }

    @Test fun theMarble_staysWellInsideTheScreen_withTheCourseAheadInView() {
        val parts = listOf(Feel(), Feel(0.9f, Part.Chorus), Feel(0.2f, Part.Quiet), Feel(0.7f))
        var frames = 0
        var enough = 0
        for (seed in 1..10) for (period in doubleArrayOf(0.36, 0.5, 0.7)) play(seed, period, 60.0, { parts[(it / 14).toInt() % 4] }) { w, t, _ ->
            val x = w.screenX(w.x) / WIDE
            val y = w.screenY(w.y)
            // The camera needs a moment to settle at the start.
            if (t > 3) assertTrue("seed $seed period $period at $t: $x, $y", x in 0.25f..0.95f && y in 0.15f..0.75f)
            frames++
            val ahead = (w.pad + 1..w.course.stops.lastIndex).count { w.screenY(w.course.stops[it].y) < 1f && w.screenX(w.course.stops[it].x) in 0f..WIDE }
            if (ahead >= 5) enough++
        }
        assertTrue("5 tubes ahead in ${100 * enough / frames}% of frames", enough > 0.85 * frames)
    }

    @Test fun theCamera_isSmooth() {
        var last = 0f to 0f
        var worst = 0f
        play(5, 0.5, 60.0, frame = 0.033f) { w, t, _ ->
            if (t > 1) worst = maxOf(worst, maxOf(abs(w.camX - last.first), abs(w.camY - last.second)) / 0.033f)
            last = w.camX to w.camY
        }
        assertTrue("fastest $worst screens a second", worst < 0.6f)
    }

    @Test fun aStruckTube_lightsAtOnce_sinksUnderTheNext_andDiesAway() {
        play(7, 0.5, 20.0) { w, _, landed ->
            if (landed > 0) assertTrue(w.light(w.pad) > 0.9f)
            assertEquals(0f, w.light(w.pad + 1), 0f)
            if (w.pad > 12) {
                assertTrue(w.light(w.pad - 3) > 0.5f && w.light(w.pad - 3) < 0.8f)
                assertEquals(0f, w.light(w.pad - 12), 0f)
            }
        }
    }

    @Test fun besideWords_theRunStaysToTheRightOfThem_fromTopToBottom() {
        val parts = listOf(Feel(), Feel(0.9f, Part.Chorus), Feel(0.2f, Part.Quiet), Feel(0.7f))
        var visible = 0
        var frames = 0
        for (seed in 1..12) for (period in doubleArrayOf(0.34, 0.42, 0.5, 0.62, 0.78)) {
            val w = MarbleWorld(seed, beside = true)
            var t = 0.0
            while (t < 70) {
                w.step(t, 0.033f, BeatGrid(0.13, period, 1f), parts[(t / 14).toInt() % 4])
                for (j in maxOf(0, w.pad - 14)..w.course.stops.lastIndex) {
                    val s = w.course.stops[j]
                    assertTrue("seed $seed period $period at $t: tube $j", w.screenX(s.x - TUBE_HALF_W) > 0.36f * WIDE)
                    if (w.screenY(s.y) in 0f..1f) { visible++; assertTrue("tube $j runs off to ${w.screenX(s.x) / WIDE}", w.screenX(s.x) < 0.99f * WIDE) }
                }
                assertTrue(w.screenX(w.x) / WIDE in 0.4f..0.97f)
                frames++
                t += 0.033
            }
            for (j in 1..w.course.stops.lastIndex) assertTrue(w.course.stops[j].y > w.course.stops[j - 1].y)
            assertTrue(w.course.stops.any { it.ride })
        }
        assertTrue("${visible / frames} tubes on screen", visible / frames >= 8)
    }

    @Test fun whenNoWordsCome_theRunTakesTheWholeScreen() {
        val w = MarbleWorld(4, beside = true)
        var t = 0.0
        while (t < 8) { w.step(t, 0.033f, BeatGrid(0.0, 0.5, 1f)); t += 0.033 }
        w.beside = false
        var least = 1f
        var last = w.camX
        while (t < 40) {
            w.step(t, 0.033f, BeatGrid(0.0, 0.5, 1f))
            assertTrue("no jump: ${abs(w.camX - last)}", abs(w.camX - last) < 0.04f)
            last = w.camX
            for (s in w.course.stops) if (w.screenY(s.y) in 0.5f..1f) least = minOf(least, w.screenX(s.x) / WIDE)
            t += 0.033
        }
        assertTrue("leftmost $least", least < 0.25f)
    }

    @Test fun withNothingHeard_itKeepsGoing() {
        val w = MarbleWorld(7)
        repeat(100) { w.step(it * 0.05, 0.05f) }
        assertTrue(w.pad >= 7)
    }

    @Test fun paused_theMarbleWaits() {
        val w = MarbleWorld(7)
        repeat(40) { w.step(it * 0.05, 0.05f) }
        val at = w.x to w.y
        repeat(40) { w.step(2 + it * 0.05, 0.05f, playing = false) }
        assertEquals(at, w.x to w.y)
    }

    @Test fun preview_hasTheMarbleMidRun() {
        assertTrue(MarbleWorld.preview(3).pad > 3)
    }

    @Test fun theMarbleTurns_asItRolls_theWayItIsGoing() {
        var last = 0f
        play(7, 0.5, 20.0) { w, _, landed ->
            if (landed == 0 && w.roll != last) assertEquals(w.course.stops[w.pad + 1].x >= w.course.stops[w.pad].x, w.roll > last)
            last = w.roll
        }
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

    @Test fun quickWords_bringLandingsOnTheHalfBeat_andStillOnTheGrid() {
        // Four words a second against two beats a second.
        val quick = WordTrack.of((0 until 20).map { Lyric(it * 2_000L, "one two three four five six seven eight") })
        fun count(words: WordTrack?): Int {
            val w = MarbleWorld(5, words)
            var t = 0.0
            while (t < 30) { w.step(t, 0.02f, BeatGrid(0.0, 0.5, 1f), Feel(), (t * 1000).toLong()); t += 0.02 }
            for (s in w.course.stops) assertEquals(Math.rint(s.beat * 2), s.beat * 2, 1e-9)
            // A landing between beats is always followed by one on the beat: the run never stays half a beat out.
            for ((a, b) in w.course.stops.zipWithNext()) if (a.beat % 1.0 != 0.0) assertEquals(0.0, b.beat % 1.0, 1e-9)
            return w.pad
        }
        val plain = count(null)
        val sung = count(quick)
        assertTrue("$sung landings against $plain", sung > plain * 1.2)
    }
}
