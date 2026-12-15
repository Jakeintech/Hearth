package tv.hearth.launcher.now

import org.junit.Assert.assertTrue
import org.junit.Test

class ClapFinderTest {
    /** Four seconds at 120 beats a minute: hats on every half beat, a snare on two and four, as the rise heard every 10 ms. */
    private fun heard(snare: Float): List<Double> {
        val f = ClapFinder()
        val out = ArrayList<Double>()
        for (i in 0 until 800) {
            val at = i * 0.01
            val inBeat = i % 25
            val beat = i / 50 % 2
            val high = when { inBeat < 3 && i % 50 < 3 && beat == 1 -> snare; inBeat < 2 -> 0.25f; else -> 0.02f }
            f.push(high, at, 0.01f)?.let { out.add(it.at) }
        }
        return out
    }

    @Test fun itFindsTheSnare_andNotTheHats() {
        val found = heard(1.0f).filter { it > 2 }
        assertTrue("$found", found.size in 5..6 && found.all { val b = it % 1.0; b in 0.49..0.54 })
    }
}
