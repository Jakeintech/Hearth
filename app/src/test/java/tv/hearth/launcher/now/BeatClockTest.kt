package tv.hearth.launcher.now

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

class BeatClockTest {
    private val step = BeatClock.STEP

    /** Feeds a clock the envelope of hits at [hits], each a sharp rise that dies in about 30 ms, and calls [each] after every step. */
    private fun feed(c: BeatClock, hits: List<Pair<Double, Float>>, until: Double, from: Double = 0.0, each: (Double) -> Unit = {}) {
        var n = Math.round(from / step)
        while (n * step < until) {
            val t = n * step
            var v = 0.002f
            for ((at, strength) in hits) if (t >= at && t - at < 0.2) v += strength * exp(-((t - at) / 0.03).toFloat())
            c.push(v, v, t)
            each(t)
            n++
        }
    }

    private fun pulse(period: Double, until: Double, from: Double = 0.0, strength: Float = 0.3f, jitter: (Int) -> Double = { 0.0 }) =
        generateSequence(0) { it + 1 }.map { from + it * period + jitter(it) to strength }.takeWhile { it.first < until }.toList()

    /** How far [t] is from a multiple of [period]. */
    private fun off(t: Double, period: Double, from: Double = 0.0) = abs((t - from) / period - Math.rint((t - from) / period)) * period

    @Test fun aSteadyPulse_isFound_andItsBeatsAreCalledOnIt() {
        val c = BeatClock()
        var worst = 0.0
        feed(c, pulse(0.5, 20.0), 20.0) { t -> if (t > 10) worst = maxOf(worst, off(c.grid!!.at, 0.5)) }
        assertEquals(0.5, c.grid!!.period, 0.005)
        assertTrue("worst $worst", worst < 0.025)
    }

    @Test fun beatsAreCalled_beforeTheyFall() {
        val c = BeatClock()
        var early = 0
        var seen = 0
        var last = 0.0
        feed(c, pulse(0.5, 20.0), 20.0) { t ->
            val at = c.grid?.at ?: return@feed
            if (t > 10 && at != last) { seen++; if (at > t + 0.1) early++; last = at }
        }
        assertTrue("$early of $seen", seen > 15 && early >= seen - 1)
    }

    @Test fun hiHatsAtDoubleTime_doNotDoubleTheBeat() {
        val c = BeatClock()
        feed(c, pulse(0.5, 20.0) + pulse(0.25, 20.0, strength = 0.12f), 20.0)
        assertEquals(0.5, c.grid!!.period, 0.01)
    }

    @Test fun aLittleJitter_keepsTheBeatSteady() {
        val c = BeatClock()
        var worst = 0.0
        feed(c, pulse(0.46, 24.0) { if (it % 2 == 0) 0.015 else -0.015 }, 24.0) { t -> if (t > 12) worst = maxOf(worst, off(c.grid!!.at, 0.46)) }
        assertEquals(0.46, c.grid!!.period, 0.01)
        assertTrue("worst $worst", worst < 0.04)
    }

    @Test fun silence_losesTheBeat() {
        val c = BeatClock()
        feed(c, pulse(0.5, 12.0), 12.0)
        assertNotNull(c.grid)
        for (n in 1200 until 1500) c.push(0f, 0f, n * step)
        assertNull(c.grid)
    }

    @Test fun aHeldNote_hasNoBeat() {
        val c = BeatClock()
        for (n in 0 until 1500) c.push(0.05f + 0.0005f * sin(n * 1.7f), 0.05f, n * step)
        assertNull(c.grid)
    }

    @Test fun aTempoChange_isFollowed() {
        val c = BeatClock()
        feed(c, pulse(0.6, 14.0) + pulse(0.4, 36.0, from = 14.0), 36.0)
        assertEquals(0.4, c.grid!!.period, 0.01)
    }

    @Test fun theBar_decidesTheBeat_notTheQuickestPattern() {
        // Dotted notes over a 2 second bar (3 + 3 + 2 eighths), with the bar's first note the strongest.
        val c = BeatClock()
        val hits = (0 until 12).flatMap { b -> listOf(b * 2.0 to 0.4f, b * 2.0 + 0.75 to 0.25f, b * 2.0 + 1.5 to 0.25f, b * 2.0 + 0.5 to 0.2f, b * 2.0 + 1.0 to 0.3f) }
        feed(c, hits, 24.0)
        assertEquals(0.5, c.grid!!.period, 0.01)
    }

    @Test fun aBusyOffBeat_doesNotTakeTheBeatFromTheKick() {
        val c = BeatClock()
        var worst = 0.0
        var n = 0
        // A kick on the beat throughout; from 12 s on a brighter, louder stab between the beats as well.
        while (n * step < 30) {
            val t = n * step
            val kick = exp(-((t % 0.5) / 0.03).toFloat()) * 0.2f
            val stab = if (t > 12) exp(-(((t + 0.25) % 0.5) / 0.03).toFloat()) * 0.24f else 0f
            c.push(0.002f + kick + stab, 0.002f + 2 * kick, t)
            if (t > 10) worst = maxOf(worst, off(c.grid!!.at, 0.5))
            n++
        }
        assertTrue("worst $worst", worst < 0.04)
    }

    @Test fun theHand_runsIntoLineWithTheGrid_withoutJumpingOrGoingBack() {
        val hand = BeatHand()
        var t = 0.0
        var last = 0.0
        // The beats fall 0.2 s off from where the hand thinks they are.
        while (t < 4) {
            t += 0.02
            hand.step(t, 0.02, BeatGrid(0.2, 0.5, 1f))
            assertTrue(hand.beat > last)
            assertTrue("a step of ${hand.beat - last}", hand.beat - last < 0.02 / 0.5 * 2)
            last = hand.beat
        }
        val off = (t - 0.2) / 0.5 - hand.beat
        assertEquals(0.0, off - Math.rint(off), 0.02)
    }

    @Test fun theHand_runsOn_whenTheBeatIsLost() {
        val hand = BeatHand()
        repeat(100) { hand.step(it * 0.02, 0.02, BeatGrid(0.0, 0.4, 1f)) }
        val before = hand.beat
        repeat(50) { hand.step(2 + it * 0.02, 0.02, null, idle = 0.4) }
        assertEquals(2.5, hand.beat - before, 0.1)
    }

    @Test fun theEar_hearsAStrike_andNotASteadyTone() {
        val ear = Ear()
        fun tone(level: Float, k: Int) = ByteArray(Ear.SAMPLES) { (128 + 127 * level * sin((it + k * 437) * 0.06f)).toInt().toByte() }
        val steady = (0 until 20).map { ear.hear(tone(0.4f, it), 1f) }.drop(8).max()
        val strike = (20 until 24).map { ear.hear(tone(1f, it), 1f) }.max()
        assertTrue("steady $steady strike $strike", strike > 4 * steady)
    }

    @Test fun theFft_findsATone() {
        val re = FloatArray(256) { sin(2 * Math.PI * 10 * it / 256).toFloat() }
        val im = FloatArray(256)
        fft(re, im)
        val size = (0 until 128).map { kotlin.math.hypot(re[it], im[it]) }
        assertEquals(10, size.indices.maxBy { size[it] })
        assertEquals(128f, size[10], 0.01f)
        assertEquals(0f, size[40], 0.01f)
    }

    private fun parts(levels: List<Pair<Float, Int>>): List<Part> {
        val f = PartFinder()
        return levels.map { (full, seconds) -> repeat(seconds * 100) { f.push(full, 0.01f) }; f.feel.part }
    }

    @Test fun aFullerPassage_isAChorus_andABareOneIsQuiet() {
        assertEquals(listOf(Part.Chorus, Part.Quiet), parts(listOf(1.5f to 25, 2.3f to 12, 1.5f to 20, 0.7f to 12)).let { listOf(it[1], it[3]) })
    }

    @Test fun aSongThatHardlyChanges_hasNoChorus() {
        assertTrue(parts(listOf(1.5f to 20, 1.55f to 10, 1.45f to 10, 1.52f to 10)).all { it == Part.Normal })
    }
}
