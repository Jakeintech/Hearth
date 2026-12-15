package tv.hearth.launcher.now

import kotlin.math.max
import kotlin.math.min

/** A clap or a snare as it was heard: when, in seconds of uptime, and how hard, 0 to 1. */
internal class Clap(val at: Double, val strength: Float)

/**
 * Picks claps and snares out of the sound: a sudden burst across the whole upper half of the spectrum, well above what has been usual there. Hi-hats tick
 * along in the same place but are weaker, so what counts is measured against the hardest bursts of the last seconds.
 */
internal class ClapFinder {
    private var usual = 0f
    private var hardest = 0f
    private var last = -1.0

    /** Takes the rise in the upper half of the spectrum ([Ear.high]) for a capture at [at]; gives a clap if this is one. */
    fun push(high: Float, at: Double, dt: Float): Clap? {
        usual += (high - usual) * min(1f, dt / 0.6f)
        hardest = max(high, hardest * (1 - min(0.5f, dt / 6f)))
        if (high < max(0.10f, 2.6f * usual) || high < 0.62f * hardest || at - last < 0.17) return null
        last = at
        return Clap(at, (high / max(hardest, 0.3f)).coerceIn(0f, 1f))
    }
}
