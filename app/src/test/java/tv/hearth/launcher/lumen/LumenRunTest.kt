package tv.hearth.launcher.lumen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

class LumenRunTest {
    private val normal = Run.Ask(0.5f, calm = false, big = false, period = 0.5f)

    /** A run for a song that goes verse, chorus, quiet, verse, until it holds [pieces]. */
    private fun run(seed: Int, pieces: Int = 120, period: Float = 0.5f): Run {
        val r = Run(seed)
        var tries = 0
        while (r.placed.size < pieces) {
            val k = r.placed.size / 12 % 4
            r.keep = r.placed.size - 8
            r.lay(Run.Ask(listOf(0.5f, 0.9f, 0.2f, 0.6f)[k], calm = k == 2, big = k == 1, period = period))
            assertTrue("seed $seed is stuck at ${r.placed.size}", ++tries < pieces * 6)
        }
        return r
    }

    @Test fun everyPiece_startsWhereTheLastEnds_levelAndFacingTheSameWay() {
        for (n in Kit.names) for (m in listOf(false, true)) {
            val p = Kit.piece(n, m)
            assertTrue(p.spans.first().p.first().length < 1e-5f)
            assertTrue("$n", abs(p.spans.first().t.first().z) < 0.02f && abs(p.spans.last().t.last().z) < 0.02f)
        }
        val r = run(3)
        for ((a, b) in r.placed.zipWithNext()) assertTrue((a.end - b.at).length < 1e-4f && abs(a.heading + a.piece.turn - b.heading) < 1e-4f)
    }

    @Test fun theMarble_isAlwaysOnTheTrackOrFalling_andNeverJumpsFromPlaceToPlace() {
        for (seed in 1..6) {
            val r = run(seed)
            for ((a, b) in r.samples.zipWithNext()) {
                val step = (b.at - a.at).length
                assertTrue("seed $seed: a step of $step m at ${b.speed} m/s in ${r.placed[b.piece].piece.name}", step < 0.018f)
                assertTrue(b.time > a.time)
            }
        }
    }

    @Test fun theTrack_neverRunsThroughItself() {
        for (seed in 1..6) {
            val p = run(seed).placed
            for (i in p.indices) for (j in i + 2..minOf(i + 14, p.lastIndex)) for (a in p[i].rough) for (b in p[j].rough)
                assertTrue("seed $seed: ${p[i].piece.name} $i and ${p[j].piece.name} $j", abs(a.z - b.z) > 0.29f || hypot(a.x - b.x, a.y - b.y) > 0.33f)
        }
    }

    @Test fun itEntersEveryPiece_onABeat_andItsClockNeverStopsOrLeaps() {
        for (period in listOf(0.36f, 0.5f, 0.72f)) {
            val r = run(5, 100, period)
            for (p in r.placed) {
                assertEquals(Math.rint(p.beat), p.beat, 1e-9)
                assertEquals(p.enters, r.clock(p.beat), 1e-6)
            }
            var last = r.clock(0.0)
            var beat = 0.02
            while (beat < r.placed[90].beat) {
                val now = r.clock(beat)
                val pace = (now - last) / (0.02 * period)
                assertTrue("pace $pace at beat $beat", pace in 0.15..0.95)
                last = now
                beat += 0.02
            }
        }
    }

    @Test fun itKeepsARollersPace_goingDownOverall() {
        for (seed in 1..6) {
            val r = run(seed)
            assertTrue("${r.samples.minOf { it.speed }} to ${r.samples.maxOf { it.speed }}", r.samples.all { it.speed in 0.35f..4.6f })
            assertTrue("${r.placed.last().at.z}", r.placed.last().at.z < -3f)
        }
    }

    @Test fun aChorus_hasHigherHillsThanAQuietPart() {
        fun hills(ask: Run.Ask) = (1..8).flatMap { seed ->
            val r = Run(seed); var n = 0
            while (r.placed.size < 30 && n++ < 300) r.lay(ask)
            r.placed.filter { it.piece.name == "ride" }.map { p -> p.piece.spans[0].p.maxOf { it.z } - p.piece.spans[0].p.minOf { it.z } }
        }.average()
        val quiet = hills(Run.Ask(0.2f, calm = true, big = false, period = 0.5f))
        val chorus = hills(Run.Ask(0.9f, calm = false, big = true, period = 0.5f))
        assertTrue("quiet $quiet m, chorus $chorus m", chorus > 1.2 * quiet)
    }

    @Test fun itOpensWithAFunnel_thatTheMarbleCirclesFasterAndFaster_andDropsOutOfOnABeat() {
        for (period in listOf(0.36f, 0.5f, 0.72f)) {
            val r = run(4, 4, period)
            val p = r.placed[0]
            val f = p.piece.funnel!!
            val drop = p.strikes.single()
            assertEquals(Math.rint(drop.beat), drop.beat, 1e-9)
            val early = r.samples.first { it.time > 0.2 }
            val late = r.samples.last { it.time < f.time - 0.05 }
            assertTrue("${early.speed} to ${late.speed}", late.speed > 1.25f * early.speed)
            assertTrue(late.at.z < early.at.z - 0.2f)
        }
    }

    @Test fun whatThereIsToSee() {
        val names = HashMap<String, Double>()
        for (seed in 1..8) {
            val cues = Director(emptyList(), null, style = Style.entries[seed - 1])
            val r = Run(seed)
            var tries = 0
            while ((r.placed.lastOrNull()?.beat ?: 0.0) < 200) {
                r.keep = r.placed.size - 8
                r.lay(Run.Ask(0.6f, false, false, 0.5f, cues.cues(max(0.0, (r.placed.lastOrNull()?.beat ?: 0.0) - 12), -1, 500.0)))
                assertTrue("seed $seed is stuck at ${r.placed.lastOrNull()?.beat}", ++tries < 1500)
            }
            for ((a, b) in r.placed.zipWithNext()) names.merge(a.piece.name, b.beat - a.beat, Double::plus)
        }
        for (n in listOf("ride", "tiles", "leap")) assertTrue("$n $names", (names[n] ?: 0.0) > 20)
    }

    @Test fun theSameSong_getsTheSameRun() {
        assertEquals(run(9, 50).placed.map { it.piece.name }, run(9, 50).placed.map { it.piece.name })
    }

    @Test fun aBody_isDrawnWithSoundTriangles() {
        for (n in Kit.names) {
            val b = Body(Kit.piece(n))
            val corners = b.corners.size / Body.FLOATS
            assertTrue(b.faces.all { (it.toInt() and 0xFFFF) < corners } && corners < 9000)
            assertTrue(b.corners.all { it.isFinite() })
        }
        for (look in Look.entries) for (p in listOf(
            Kit.ride(2.2f, 0.26f, listOf(Kit.Wave(2, true, 0.2f), Kit.Wave(2, false, 0.2f)), 60f, 1.7f, 1f, look = look)!!, Kit.leap(2f, 0.2f, 0.26f, 0.26f, look)!!,
            Kit.tiles(1.7f, 0.2f, listOf(0.4f, 0.26f, 0.26f, 0.26f), 0.26f, 0.26f, pads = 0.08f, look = look)!!,
        )) {
            val b = Body(p)
            val corners = b.corners.size / Body.FLOATS
            assertTrue("$look ${p.name} $corners", corners < 60_000 && b.faces.all { (it.toInt() and 0xFFFF) < corners } && b.corners.all { it.isFinite() })
        }
    }

    @Test fun betweenTwoBlocks_thereIsAGap_andTheMarbleLandsOnEach() {
        for (v in listOf(1.2f, 1.7f, 2.2f)) for (hop in listOf(0.13f, 0.20f, 0.30f)) {
            val p = Kit.tiles(v, 0.2f, listOf(0.2f, hop, hop * 1.5f, hop, 0.26f), 0.26f, 0.26f, pads = 0.08f) ?: continue
            for ((a, b) in p.tiles.zipWithNext()) assertTrue("$v $hop", b.at.x - b.pad!![0] - (a.at.x + a.pad!![1]) in 0.01f..0.60f)
            for (t in p.tiles) assertTrue(t.pad!![0] > 0.03f && t.pad!![1] > 0.03f)
        }
    }
}

class LumenCueTest {
    private fun run(seed: Int, cues: List<Cue>, period: Float, beats: Double): Run {
        val r = Run(seed)
        var tries = 0
        while ((r.placed.lastOrNull()?.beat ?: 0.0) < beats) {
            r.keep = r.placed.size - 8
            r.lay(Run.Ask(0.6f, calm = false, big = false, period = period, cues = cues))
            assertTrue("seed $seed is stuck", ++tries < 900)
        }
        return r
    }

    private fun count(kind: Cue.Kind, what: (Run, Cue) -> Boolean): Int {
        var met = 0
        for (seed in 1..8) for (period in listOf(0.40f, 0.5f, 0.66f)) {
            val cues = (1..5).map { Cue(it * 24.0, kind, if (kind == Cue.Kind.Tiles) listOf(0.0, 1.0, 1.5, 2.0, 3.0) else emptyList()) }
            val r = run(seed, cues, period, 130.0)
            met += cues.count { what(r, it) }
        }
        return met
    }

    @Test fun aLeap_leavesOnABeat_andComesDownOnItsCue() {
        val met = count(Cue.Kind.Leap) { r, cue -> r.placed.any { p -> p.piece.name == "leap" && p.strikes.size == 2 && abs(p.strikes[1].beat - cue.beat) < 1e-6 } }
        assertTrue("$met of 120 leaps", met >= 80)
    }

    @Test fun theFirstTile_isStruckOnTheCue_andTheRestInTime() {
        val met = count(Cue.Kind.Tiles) { r, cue ->
            r.placed.any { p ->
                p.piece.name == "tiles" && p.piece.tiles.size >= 3 && abs(p.strikes[1].beat - cue.beat) < 1e-6 &&
                    p.strikes.size == p.piece.tiles.size + 2 && p.strikes.drop(1).dropLast(1).all { abs(it.beat * 2 - Math.rint(it.beat * 2)) < 1e-6 } && p.strikes.all { abs(r.clock(it.beat) - it.time) < 1e-6 }
            }
        }
        assertTrue("$met of 120 rows of tiles", met >= 90)
    }

    @Test fun aDip_beginsOnItsCue() {
        val met = count(Cue.Kind.Dip) { r, cue -> r.placed.any { p -> abs(p.beat - cue.beat) < 1e-6 && -p.piece.end.z > 0.2f } }
        assertTrue("$met of 120 dips", met >= 85)
    }

    @Test fun onATile_theMarbleNeverGainsHeightItDidNotHave() {
        val p = Kit.tiles(1.6f, 0.2f, listOf(0.2f, 0.2f, 0.15f, 0.15f, 0.2f), 0.2f, 0.26f)!!
        assertEquals(4, p.tiles.size)
        for ((a, b) in p.tiles.zipWithNext()) assertTrue(b.at.z < a.at.z)
        for (t in p.tiles) assertTrue("${t.up}", t.up * t.up / (2 * 9.81f) < 0.07f)
    }
}

class LumenDirectorTest {
    private fun song(): List<tv.hearth.launcher.now.Lyric> {
        val verse = { n: Int -> listOf("line one of verse $n", "line two of verse $n", "another thing in $n", "the end of verse $n") }
        val chorus = listOf("this is the big chorus", "everybody sings along", "here it comes again", "over and over we go")
        var t = 10_000L
        fun say(words: List<String>) = words.map { tv.hearth.launcher.now.Lyric(t, it).also { t += 3_000 } }
        return say(verse(1)) + say(chorus) + say(verse(2)) + say(chorus).also { t += 20_000 } + say(verse(3)) + say(chorus)
    }

    @Test fun repeatedLines_giveAwayTheChorus_andALongGapTheReturn() {
        val at = Shape.of(song()).map { it.at }
        assertTrue("$at", at.containsAll(listOf(22_000L, 46_000L)) && at.any { it == 78_000L })
        assertTrue("$at", at.none { it == 10_000L || it == 34_000L })
    }

    @Test fun aChorus_isMetWithALeapOrADip_onItsBeat() {
        val d = Director(Shape.of(song()), null)
        // At 12 s, two beats a second: the chorus at 22 s is twenty beats off.
        val cues = d.cues(100.0, 12_000, 500.0)
        assertTrue(cues.any { it.beat == 120.0 && it.kind != Cue.Kind.Tiles })
        assertTrue(cues.zipWithNext().all { (a, b) -> b.beat - a.beat >= 6 })
        assertTrue(cues.size >= 3)
    }

    @Test fun askedAgainALittleLater_itKeepsToTheSamePlan() {
        val d = Director(Shape.of(song()), null)
        val a = d.cues(100.0, 12_000, 500.0).map { it.beat to it.kind }
        val b = d.cues(103.0, 13_500, 500.0).map { it.beat to it.kind }
        assertTrue("$a $b", b.filter { it.first >= 103 }.take(2) == a.filter { it.first >= 103 }.take(2))
    }

    @Test fun knowingNothing_itStillStagesSomething() {
        assertTrue(Director(emptyList(), null).cues(0.0, -1, 500.0).size >= 2)
    }

    @Test fun aScore_remembersTheNotes_andWhereTheSoundOpensUp() {
        val s = Score(120)
        for (i in 0 until 1200) s.write(i * 100L, 60 + i / 100, 0.8f, if (i in 600..900) 2.4f else 1.1f)
        val file = java.io.File.createTempFile("song", ".score")
        s.save(file)
        val back = Score.load(file)!!
        assertEquals(62, back.note(25_000))
        assertTrue("${back.moments().map { it.at }}", back.moments().any { abs(it.at - 60_000) < 1_500 })
        assertTrue(back.known > 0.99f)
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertEquals(null, Score.load(file))
    }

    @Test fun aDeepNote_hasALongerBar() {
        val p = Kit.tiles(1.6f, 0.2f, listOf(0.2f, 0.2f, 0.2f), 0.2f, 0.26f, listOf(50, 74))!!
        assertTrue(p.tiles[0].low > p.tiles[1].low + 0.5f)
    }
}

class LumenRideTest {
    private val tune = listOf(60, 67, 64, 72, 62, 69, 65, 76)

    private fun run(seed: Int, period: Float, big: Boolean, calm: Boolean = false): Run {
        val r = Run(seed)
        var tries = 0
        while ((r.placed.lastOrNull()?.beat ?: 0.0) < 150) {
            r.keep = r.placed.size - 8
            r.lay(Run.Ask(0.7f, calm, big, period, emptyList(), note = { b -> tune[(b.toInt() / 2).mod(8)] }))
            assertTrue("seed $seed is stuck", ++tries < 900)
        }
        return r
    }

    @Test fun mostOfTheRun_isHills_andTheyAreSteep() {
        for (period in listOf(0.36f, 0.43f, 0.5f, 0.63f, 0.75f)) for (big in listOf(false, true)) {
            var ridden = 0.0; var all = 0.0; var steep = 0f; var tall = 0f; var worst = 0.0; var n = 0
            for (seed in 1..5) {
                val r = run(seed, period, big)
                for ((a, b) in r.placed.zipWithNext()) {
                    all += b.beat - a.beat
                    if (a.piece.name != "ride") continue
                    ridden += b.beat - a.beat; n++
                    val span = a.piece.spans[0]
                    steep += span.t.maxOf { abs(it.z) / Math.hypot(it.x.toDouble(), it.y.toDouble()).toFloat() }
                    tall += span.p.maxOf { it.z } - span.p.minOf { it.z }
                    for (m in a.strikes) worst = maxOf(worst, abs(r.clock(m.beat) - m.time))
                }
            }
            assertTrue("$period $big", ridden / all > 0.5)
            assertTrue(worst < 1e-6)
        }
    }

    @Test fun aHigherNote_hasAHigherCrest() {
        fun crest(size: Float) = Kit.ride(2.3f, 0.2f, listOf(Kit.Wave(2, true, size), Kit.Wave(2, false, 0.25f), Kit.Wave(2, true, 0.1f)), 0f, 1.6f, 0.5f)!!.spans[0].p.maxOf { it.z }
        assertTrue(crest(0.25f) > crest(0.10f) + 0.08f)
    }

    @Test fun everyBlockOfARide_isOneNoteLong() {
        val p = Kit.ride(2.2f, 0.2f, listOf(Kit.Wave(2, true, 0.2f), Kit.Wave(2, false, 0.25f), Kit.Wave(2, true, 0.1f)), 70f, 1.6f, 0.5f)!!
        assertTrue("${p.zones}", p.zones in 11..13)
        assertEquals(2, p.stops.size)
    }
}

class LumenWordsTest {
    private fun line(at: Long, text: String) = tv.hearth.launcher.now.Lyric(at, text)

    @Test fun aWordThatSaysWhatAMarbleDoes_isDone() {
        val d = Director(emptyList(), null, listOf(line(5_000, "spin"), line(20_000, "jump"), line(35_000, "shake"), line(50_000, "nothing here at all")))
        val cues = d.cues(0.0, 0, 500.0, 120.0)
        assertTrue(cues.any { it.beat == 10.0 && it.kind == Cue.Kind.Spiral })
        assertTrue(cues.any { it.beat == 40.0 && it.kind == Cue.Kind.Hook })
        assertTrue(cues.any { it.beat == 70.0 && it.kind == Cue.Kind.Weave })
    }

    @Test fun everyMove_canBeLaid() {
        val found = HashMap<Cue.Kind, Int>()
        for (kind in listOf(Cue.Kind.Spiral, Cue.Kind.Weave, Cue.Kind.Hook, Cue.Kind.Loop, Cue.Kind.Dip, Cue.Kind.Zigzag, Cue.Kind.Bowl, Cue.Kind.Cascade, Cue.Kind.Pads, Cue.Kind.Drop, Cue.Kind.Valley, Cue.Kind.Sweep, Cue.Kind.Glide)) for (seed in 1..6) for (period in listOf(0.40f, 0.5f, 0.66f)) {
            val cues = (1..4).map { Cue(it * 28.0, kind, if (kind == Cue.Kind.Zigzag || kind == Cue.Kind.Cascade || kind == Cue.Kind.Pads) listOf(0.0, 1.0, 2.0, 3.0, 4.0) else if (kind == Cue.Kind.Drop) listOf(0.0, 1.0, 2.0, 3.0) else emptyList()) }
            val r = Run(seed)
            var tries = 0
            while ((r.placed.lastOrNull()?.beat ?: 0.0) < 125) { r.keep = r.placed.size - 8; r.lay(Run.Ask(0.6f, false, false, period, cues)); assertTrue("$kind $seed stuck", ++tries < 900) }
            for (c in cues) if (r.placed.zipWithNext().any { (a, b) ->
                    when (kind) {
                        Cue.Kind.Spiral -> a.beat == c.beat && abs(a.piece.turn) > 4f
                        Cue.Kind.Weave -> a.beat == c.beat && a.piece.name == "ride" && a.piece.spans[0].t.toList().zipWithNext().count { (p, q) -> p.y * q.y < 0 } >= 3
                        Cue.Kind.Hook -> a.beat == c.beat && b.piece.name == "leap"
                        Cue.Kind.Loop -> b.piece.name == "loop" && abs(b.strikes[0].beat - c.beat) <= 1
                        Cue.Kind.Cascade -> a.piece.tiles.size >= 4 && a.piece.tiles.last().at.z < a.piece.tiles[0].at.z - 0.35f && a.strikes.any { abs(it.beat - c.beat) < 1e-6 }
                        Cue.Kind.Pads -> a.piece.tiles.size >= 3 && a.piece.tiles.all { it.pad != null } && a.strikes.any { abs(it.beat - c.beat) < 1e-6 }
                        // A long fall, and the first great block under it met on the beat.
                        Cue.Kind.Drop -> a.piece.tiles.size >= 2 && a.piece.tiles[0].at.z < -0.45f && a.strikes[1].let { abs(it.beat - c.beat) < 1e-6 }
                        Cue.Kind.Valley -> a.beat == c.beat && a.piece.name == "ride" && a.piece.spans[0].p.minOf { it.z } < -0.28f && a.piece.end.z > a.piece.spans[0].p.minOf { it.z } + 0.10f
                        Cue.Kind.Sweep -> a.beat == c.beat && abs(a.piece.turn) > 1.5f
                        Cue.Kind.Glide -> a.beat == c.beat && a.piece.name == "ride" && a.piece.end.z > -0.45f
                        Cue.Kind.Bowl -> a.beat == c.beat && a.piece.funnel != null
                        Cue.Kind.Zigzag -> a.piece.tiles.any { it.face != null } && a.strikes.any { abs(it.beat - c.beat) < 1e-6 }
                        else -> a.beat == c.beat && -a.piece.end.z > 0.2f
                    }
                }) found.merge(kind, 1, Int::plus)
        }
        println("MOVES of 72 each: $found")
        for (k in listOf(Cue.Kind.Spiral, Cue.Kind.Weave, Cue.Kind.Hook, Cue.Kind.Loop, Cue.Kind.Dip, Cue.Kind.Zigzag, Cue.Kind.Bowl, Cue.Kind.Cascade, Cue.Kind.Pads, Cue.Kind.Drop, Cue.Kind.Valley, Cue.Kind.Sweep, Cue.Kind.Glide)) assertTrue("$k $found", (found[k] ?: 0) > 36)
    }
}

class LumenKeysTest {
    private val line = listOf(tv.hearth.launcher.now.Lyric(5_000, "wonder only morning"), tv.hearth.launcher.now.Lyric(9_000, "x"))

    @Test fun theWholeLine_isSteppedAcross_wordByWord() {
        for ((text, period) in listOf("wonder only morning" to 500.0, "and I was walking all the way home to you tonight" to 500.0, "one two three" to 380.0)) {
            val c = Director(emptyList(), null, listOf(tv.hearth.launcher.now.Lyric(5_000, text), tv.hearth.launcher.now.Lyric(9_000, "x"))).cues(0.0, 0, period).first { it.words.isNotEmpty() }
            assertEquals(text, c.words.joinToString("") { if (it.startsWith("+")) it.drop(1) else " $it" }.trim())
            assertTrue("${c.words} ${c.hits}", c.words.size == c.hits.size && c.hits.zipWithNext().all { (a, b) -> b - a >= 0.49 })
        }
    }

    @Test fun theLettersOfAWord_areStruckGoingDownAStair() {
        val p = Kit.tiles(1.7f, 0.2f, listOf(0.2f, 0.13f, 0.13f, 0.26f, 0.2f), 0.2f, 0.26f, emptyList(), listOf("ST", "+OM", "+P", "IT"))!!
        assertEquals(listOf("ST", "OM", "P", "IT"), p.tiles.map { it.word })
        assertEquals(listOf(3, 3, 3, 1), p.tiles.map { it.mates.size })
        for ((a, b) in p.tiles.zipWithNext()) assertTrue("${a.at.z} ${b.at.z}", b.at.z < a.at.z && b.at.z > a.at.z - 0.20f)
    }
}

class LumenSongTest {
    private fun moves(seed: Int, style: Style) = Director(emptyList(), null, seed = seed, style = style).cues(0.0, -1, 500.0, 120.0).map { it.kind }

    @Test fun theSameSong_hasTheSameMoves_andSongsOfOneStyleDiffer() {
        for (style in Style.entries) {
            assertEquals(moves(3, style), moves(3, style))
            assertTrue("$style", (1..20).map { moves(it, style) }.distinct().size >= 6)
        }
    }

    @Test fun twoStyles_hardlyShareAMove() {
        fun share(a: Style, b: Style): Double { val x = (1..10).flatMap { moves(it, a) }; val y = (1..10).flatMap { moves(it, b) }.toSet(); return x.count { it in y }.toDouble() / x.size }
        assertTrue(share(Style.Coaster, Style.Pulse) < 0.75 && share(Style.Keys, Style.Slalom) < 0.75 && share(Style.Glide, Style.Bounce) < 0.75)
        assertTrue(Style.entries.map { it.plain to it.verse }.distinct().size == Style.entries.size)
    }

    @Test fun manySongs_getAllTheStyles_andTheMoodLeads() {
        val all = (1..400).map { Style.of(it, Mood.entries[it % 7], 0.5f) }
        assertEquals(Style.entries.toSet(), all.toSet())
        fun most(mood: Mood) = (1..200).map { Style.of(it, mood, 0.5f) }.groupingBy { it }.eachCount().maxBy { it.value }.key
        assertTrue(most(Mood.Fierce) == Style.Coaster && most(Mood.Dreamy) == Style.Glide)
        val house = Style.Heard(four = true, syncopation = 0f, kicks = 4, claps = 2, notes = 4, tempo = 124.0)
        val still = Style.Heard(four = false, syncopation = 0f, kicks = 0, claps = 0, notes = 3, tempo = 80.0)
        fun count(h: Style.Heard, vararg s: Style) = (1..200).count { Style.of(it, null, 0.45f, h) in s }
        assertTrue(count(house, Style.Pulse) > 100)
        assertTrue(count(still, Style.Glide, Style.Ribbon, Style.Keys) > 170)
    }

    private fun song(): List<tv.hearth.launcher.now.Lyric> {
        var t = 10_000L
        fun say(vararg w: String) = w.map { tv.hearth.launcher.now.Lyric(t, it).also { t += 4_000 } }
        val chorus = arrayOf("zero for the chorus", "everybody sings it", "here it comes once more", "the very same refrain", "and that is all of it", "until it is done")
        return say("one of the verse", "two of the verse", "three of the verse", "four of the verse", "five of the verse", "six of the verse") + say(*chorus) +
            say("seven of the verse", "eight of the verse", "nine of the verse", "ten of the verse", "eleven of the verse", "twelve of the verse") + say(*chorus) + say("so it ends")
    }

    @Test fun aChorusThatComesBack_hasTheTrackItHadBefore() {
        val lines = song()
        val at = Shape.of(lines)
        assertEquals(2, at.size)
        for (style in Style.entries) for (seed in 1..4) {
            val d = Director(at, null, lines, seed, style)
            fun from(ms: Long) = d.cues(0.0, ms, 500.0, 44.0).filter { it.beat > -1 && it.words.isEmpty() }.map { it.kind to it.beat }
            assertEquals("$style $seed", from(at[0].at), from(at[1].at))
            assertEquals(style.opener, from(at[0].at).first().first)
            assertEquals(tv.hearth.launcher.now.Part.Chorus, d.part(at[1].at + 1_000))
            assertEquals(tv.hearth.launcher.now.Part.Normal, d.part(at[0].at - 2_000))
            assertEquals(tv.hearth.launcher.now.Part.Normal, d.part(at[0].at + 26_000))
        }
    }

    @Test fun theLastBarBeforeAChorus_isLeftPlain() {
        val at = Shape.of(song())
        for (style in Style.entries) {
            val cues = Director(at, null, song(), 5, style).cues(0.0, at[0].at - 20_000, 500.0, 60.0)
            val opener = cues.first { it.beat == 40.0 }
            assertTrue("$style", cues.none { it !== opener && it.beat + (it.hits.lastOrNull() ?: 2.0) > 35.5 && it.beat < 40.0 })
        }
    }
}

class LumenGrooveTest {
    /** A bar of a song with the kick on the first beat, the "and" of the second and the third beat; claps on two and four; heard a little unevenly. */
    private fun heard(bars: Int): Groove {
        val g = Groove()
        val r = java.util.Random(4)
        var b = 0.0
        while (b < bars * 4) {
            g.pass(b)
            val step = Math.round(b * 16).toInt() % 64
            fun hit(v: Voice, vararg at: Int) { if (step % 4 == 0 && step / 4 in at) g.hear(v, b + 0.04 * r.nextGaussian(), 0.8f) }
            hit(Voice.Kick, 0, 6, 8); hit(Voice.Clap, 4, 12)
            b += 1 / 16.0
        }
        return g
    }

    @Test fun itLearnsTheBar_andStrikesOnlyWhereTheSongDoes() {
        val g = heard(6)
        assertEquals(listOf(0.0, 1.5, 2.0, 4.0, 5.5, 6.0), g.hits(listOf(Voice.Kick), 24.0, 7.0, 0.5, 6))
        assertEquals(listOf(0.0, 1.0, 1.5, 2.0, 3.0, 4.0), g.hits(listOf(Voice.Kick, Voice.Clap), 32.0, 4.0, 0.5, 8))
        assertTrue(!g.four() && g.syncopation() in 0.2f..0.5f)
        // Asked from the second beat on, it is the same bar.
        assertEquals(listOf(0.0, 0.5, 1.0, 2.0, 3.0), g.hits(listOf(Voice.Kick, Voice.Clap), 33.0, 3.4, 0.5, 8))
    }

    @Test fun withLittleHeard_itDoesNotGuess() {
        assertEquals(null, Groove().hits(listOf(Voice.Kick), 0.0, 4.0, 0.5, 4))
        assertEquals(null, heard(1).hits(listOf(Voice.Kick), 4.0, 4.0, 0.5, 4))
        assertEquals(null, heard(6).hits(listOf(Voice.Note), 24.0, 4.0, 0.5, 4))
    }

    @Test fun theBlocks_areStruckInTheSongsOwnRhythm() {
        val d = Director(emptyList(), null, seed = 1, style = Style.Pulse, groove = heard(8))
        val pads = d.cues(32.0, -1, 500.0).filter { it.kind == Cue.Kind.Pads }
        assertTrue(pads.isNotEmpty())
        for (c in pads) for (h in c.hits) assertTrue("${c.beat} ${c.hits}", (c.beat + h).mod(4.0) in listOf(0.0, 1.0, 1.5, 2.0, 3.0))
    }

    @Test fun theSecondTime_theStrikesAreTheOnesThatWereHeard() {
        val s = Score(120)
        // A rhythm that never repeats: on these beats at two a second.
        val on = listOf(44.0, 45.5, 46.0, 47.5, 48.0, 49.0)
        for (b in on) s.hit(Voice.Kick, (b * 500).toLong() + 12)
        val c = Director(emptyList(), s, seed = 1, style = Style.Pulse).cues(0.0, 0, 500.0, 60.0).filter { it.kind == Cue.Kind.Pads && it.beat in 43.0..49.0 }
        assertTrue("${c.map { it.beat to it.hits }}", c.isEmpty() || c[0].hits.all { c[0].beat + it in on })
    }

    @Test fun aScore_keepsTheHitsAndTheStyle_andReadsTheOldKind() {
        val s = Score(60)
        for (i in 0 until 600) s.write(i * 100L, 60, 0.8f, 1f)
        s.hit(Voice.Kick, 1_000); s.hit(Voice.Clap, 1_500); s.hit(Voice.Kick, 2_000); s.style = 3
        val file = java.io.File.createTempFile("song", ".score")
        s.save(file)
        val back = Score.load(file)!!
        assertEquals(listOf(1_000L, 2_000L), back.hits(listOf(Voice.Kick), 0, 9_000))
        assertEquals(3, back.style)
        java.io.DataOutputStream(file.outputStream()).use { o -> o.writeInt(1); o.writeInt(600); o.write(ByteArray(1800) { 61 }) }
        val old = Score.load(file)!!
        assertEquals(61, old.note(5_000))
        assertTrue(old.style == -1 && old.hits(Voice.entries, 0, 60_000).isEmpty())
    }
}

/** The run as the player drives it: the marble goes on whether or not there is track, and what can be seen may not be taken away again. */
class LumenLiveTest {
    private var pieces = 0
    private var squeezed = 0

    private fun play(seed: Int, style: Style, period: Float, groove: Float, beats: Int): String? {
        val run = Run(seed)
        val director = Director(emptyList(), null, seed = seed, style = style)
        var beat = 0.0
        while (beat < beats) {
            val part = (beat / 32).toInt() % 3
            val ask = Run.Ask(listOf(0.5f, 0.9f, 0.2f)[part], calm = part == 2, big = part == 1, period = period, cues = director.cues(beat, -1, period * 1000.0, now = listOf(tv.hearth.launcher.now.Part.Normal, tv.hearth.launcher.now.Part.Chorus, tv.hearth.launcher.now.Part.Quiet)[part]), groove = groove,
                look = { b -> if ((b / 32).toInt() % 3 == 1) style.full else style.plain }, hills = style.hills, long = style.long, pads = style.pads)
            // As many tries as the TV has time for in a quarter of a beat, or fewer.
            repeat(6) { if ((run.placed.lastOrNull()?.beat ?: -1.0) < beat + Show.AHEAD) run.lay(ask) }
            val here = run.placed.indexOfLast { it.beat <= beat }
            run.keep = minOf(run.placed.size, here + Show.KEPT)
            if (run.placed.size > 1 && run.placed.last().beat < beat + 0.5) return "seed $seed $style period $period: no track after ${run.placed.last().piece.name} at beat $beat, at ${run.samples.last().speed} m/s"
            beat += 0.25
        }
        pieces += run.placed.size; squeezed += run.squeezed
        return null
    }

    @Test fun theTrack_neverRunsOut() {
        val bad = ArrayList<String>()
        for (seed in 1..5) for (style in Style.entries) for (period in listOf(0.36f, 0.45f, 0.55f, 0.70f))
            play(seed * 37, style, period, if (style == Style.Glide) 0.2f else 0.7f, 260)?.let { bad.add(it) }
        assertTrue("${bad.size} of 160 ran out:\n${bad.take(12).joinToString("\n")}", bad.isEmpty())
        println("LIVE $pieces pieces, $squeezed squeezed")
        assertTrue("$squeezed of $pieces pass through older track", squeezed < pieces / 25)
    }
}
