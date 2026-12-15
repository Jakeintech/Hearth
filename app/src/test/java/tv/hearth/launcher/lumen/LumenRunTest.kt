package tv.hearth.launcher.lumen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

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
            for (i in p.indices) for (j in i + 2..minOf(i + 39, p.lastIndex)) for (a in p[i].rough) for (b in p[j].rough)
                assertTrue("seed $seed: ${p[i].piece.name} $i and ${p[j].piece.name} $j", abs(a.z - b.z) > 0.2f || hypot(a.x - b.x, a.y - b.y) > 0.24f)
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

    @Test fun theMusic_choosesThePieces() {
        fun drop(ask: Run.Ask): Float {
            var sum = 0f
            for (seed in 1..8) { val r = Run(seed); var n = 0; while (r.placed.size < 30 && n++ < 200) r.lay(ask); sum += -r.placed.last().at.z / r.placed.sumOf { it.piece.length.toDouble() }.toFloat() }
            return sum / 8
        }
        val quiet = drop(Run.Ask(0.2f, calm = true, big = false, period = 0.5f))
        val chorus = drop(Run.Ask(0.9f, calm = false, big = true, period = 0.5f))
        assertTrue("quiet falls $quiet a metre, a chorus $chorus", chorus > 1.25f * quiet)
    }

    @Test fun jumpsHappen_andLand() {
        val jumps = (1..8).sumOf { seed -> run(seed).placed.count { it.piece.name == "jump_transfer" } }
        assertTrue("$jumps jumps", jumps > 4)
    }

    @Test fun theSameSong_getsTheSameRun() {
        assertEquals(run(9, 50).placed.map { it.piece.name }, run(9, 50).placed.map { it.piece.name })
    }

    @Test fun aBody_isDrawnWithSoundTriangles() {
        for (n in Kit.names) {
            val b = Body(Kit.piece(n))
            val corners = b.corners.size / Body.FLOATS
            assertTrue(b.faces.all { (it.toInt() and 0xFFFF) < corners } && corners < 5000)
            assertTrue(b.corners.all { it.isFinite() })
        }
    }
}
