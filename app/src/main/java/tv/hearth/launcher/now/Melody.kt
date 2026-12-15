package tv.hearth.launcher.now

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A note as it is heard: its number (60 is middle C), how strong it is, and how clearly it stands out, both 0 to 1. */
internal class Tune(val midi: Int, val strength: Float, val sure: Float)

/**
 * Hears the leading note of the music. The captures are too short to tell low notes apart, but they overlap, so they are laid
 * end to end into a longer stretch first. In that, the note is the one whose overtones together are the strongest.
 */
internal class Melody(private val rate: Float = 48_000f) {
    private val long = FloatArray(LONG)
    private val last = FloatArray(Ear.SAMPLES)
    private val now = FloatArray(Ear.SAMPLES)
    private var since = 0f
    private var loudest = 1e-3f
    private val window = FloatArray(LONG) { (0.5 - 0.5 * Math.cos(2 * Math.PI * it / (LONG - 1))).toFloat() }

    @Volatile var tune: Tune? = null
        private set

    fun hear(wave: ByteArray, gain: Float, dt: Float) {
        for (i in now.indices) now[i] = ((wave[i].toInt() and 0xFF) - 128) / 128f * gain
        append(step(dt))
        now.copyInto(last)
        since += dt
        if (since >= 0.045f) { since = 0f; tune = find() }
    }

    /** How many samples are new: where this capture lies over the last one. Android's mixer works in blocks of 48. */
    private fun step(dt: Float): Int {
        val guess = (dt * rate / BLOCK).roundToInt() * BLOCK
        if (guess >= Ear.SAMPLES - 2 * BLOCK) return Ear.SAMPLES
        var best = guess.coerceIn(BLOCK, Ear.SAMPLES)
        var least = Float.MAX_VALUE
        for (s in guess - 4 * BLOCK..guess + 4 * BLOCK step BLOCK) {
            if (s < 0 || s > Ear.SAMPLES - 2 * BLOCK) continue
            var off = 0f
            var n = 0
            var i = 0
            while (i + s < Ear.SAMPLES) { off += abs(last[i + s] - now[i]); n++; i += 5 }
            if (off / n < least) { least = off / n; best = s }
        }
        return best
    }

    private fun append(n: Int) {
        if (n <= 0) return
        long.copyInto(long, 0, n, LONG)
        now.copyInto(long, LONG - n, Ear.SAMPLES - n, Ear.SAMPLES)
    }

    private fun find(): Tune? {
        val re = FloatArray(LONG) { long[it] * window[it] }
        val im = FloatArray(LONG)
        fft(re, im)
        val size = FloatArray(LONG / 2) { sqrt(re[it] * re[it] + im[it] * im[it]) }
        fun at(hz: Float): Float {
            val x = hz * LONG / rate
            val k = x.toInt()
            return if (k + 1 >= size.size) 0f else max(size[k], size[k + 1])
        }
        var best = 0
        var most = 0f
        var sum = 0f
        for (m in LOW..HIGH) {
            val hz = (440 * Math.pow(2.0, (m - 69) / 12.0)).toFloat()
            var s = 0f
            var weight = 1f
            for (h in 1..5) { s += weight * sqrt(at(hz * h)); weight *= 0.72f }
            // A note an octave too low borrows every other overtone; it lacks the ones between.
            s -= 0.35f * sqrt(at(hz * 1.5f)) + 0.25f * sqrt(at(hz * 0.5f))
            sum += max(s, 0f)
            if (s > most) { most = s; best = m }
        }
        loudest = max(most, loudest * 0.9995f)
        if (most < 0.12f * loudest) return null
        val mean = sum / (HIGH - LOW + 1)
        return Tune(best, min(1f, most / loudest), ((most / (mean + 1e-6f) - 1.5f) / 2f).coerceIn(0f, 1f))
    }

    companion object {
        private const val LONG = 4096
        private const val BLOCK = 48
        const val LOW = 48
        const val HIGH = 84
    }
}
