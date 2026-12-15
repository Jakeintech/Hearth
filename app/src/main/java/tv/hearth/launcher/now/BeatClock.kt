package tv.hearth.launcher.now

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max

/**
 * Finds the pulse of a song from the hits it hears, so the marble can land on the beat and not on whatever hit
 * came along. It keeps the last few seconds of hits, folds the gaps between them into one octave
 * ([MIN_PERIOD]..[MAX_PERIOD] seconds, so hi-hats and half-time kicks agree), takes the commonest gap as the beat
 * period, and keeps a phase that each strong hit near a predicted beat nudges into line.
 *
 * Times are in seconds on any one clock; the caller passes the same clock to everything.
 */
internal class BeatClock {
    private val times = ArrayList<Float>()
    private val weights = ArrayList<Float>()

    /** The beat period in seconds, or 0 while there is not yet enough to say. */
    var period = 0f
        private set

    private var anchor = 0f
    private var lastHit = -100f

    /** True while a steady pulse has been heard in the last few seconds. */
    fun locked(now: Float) = period > 0f && now - lastHit < LOSE_AFTER

    /** A hit in the sound at [time]; [band] is 0 for the lows (kick, bass) and 1 for the highs. */
    fun hit(time: Float, strength: Float, band: Float) {
        val weight = strength * (1.3f - 0.7f * band.coerceIn(0f, 1f))
        times.add(time)
        weights.add(weight)
        while (times.isNotEmpty() && (time - times[0] > WINDOW || times.size > 64)) {
            times.removeAt(0)
            weights.removeAt(0)
        }
        lastHit = time
        val found = estimate()
        if (found > 0f) {
            if (period == 0f || abs(found - period) > 0.18f * period) {
                // A new tempo, or the first: start from this hit.
                if (period == 0f || abs(found - period) > 0.3f * period) anchor = time
                period = if (period == 0f) found else period + (found - period) * 0.5f
            } else {
                period += (found - period) * 0.2f
            }
        }
        if (period > 0f && weight > 0.25f) {
            val error = wrap(time - anchor)
            // Only hits near a predicted beat pull on the phase, and the stronger the hit the harder it pulls.
            if (abs(error) < 0.3f * period) anchor += error * (0.15f + 0.3f * weight.coerceAtMost(1f))
        }
    }

    /** The first predicted beat at or after [time]. Only meaningful while [locked]. */
    fun next(time: Float): Float {
        if (period <= 0f) return time
        return anchor + ceil((time - anchor) / period) * period
    }

    /** [x] folded into -period/2..period/2. */
    private fun wrap(x: Float): Float {
        val k = floor(x / period + 0.5f)
        return x - k * period
    }

    /** The commonest gap between hits, folded into one octave, or 0 when the hits do not agree. */
    private fun estimate(): Float {
        if (times.size < 5) return 0f
        val bins = FloatArray(BINS)
        var total = 0f
        for (i in times.indices) for (j in i + 1 until times.size) {
            var d = times[j] - times[i]
            if (d < 0.1f || d > 2.4f) continue
            while (d < MIN_PERIOD) d *= 2f
            while (d > MAX_PERIOD) d /= 2f
            val w = weights[i] * weights[j]
            val at = (d - MIN_PERIOD) / (MAX_PERIOD - MIN_PERIOD) * (BINS - 1)
            // A small bell around the gap, so near gaps vote together.
            for (b in max(0, at.toInt() - 3)..minOf(BINS - 1, at.toInt() + 3)) bins[b] += w * exp(-((b - at) * (b - at)) / 2f)
            total += w
        }
        if (total <= 0f) return 0f
        var best = 0
        for (b in 1 until BINS) if (bins[b] > bins[best]) best = b
        // The peak must hold a fair share of all the votes, or the hits are not steady enough to call a beat.
        if (bins[best] < 0.22f * total) return 0f
        return MIN_PERIOD + best.toFloat() / (BINS - 1) * (MAX_PERIOD - MIN_PERIOD)
    }

    companion object {
        const val MIN_PERIOD = 0.32f
        const val MAX_PERIOD = 0.64f
        private const val BINS = 65
        private const val WINDOW = 8f
        private const val LOSE_AFTER = 2.5f
    }
}
