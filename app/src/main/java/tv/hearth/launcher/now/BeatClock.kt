package tv.hearth.launcher.now

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** Where the beats are: one falls at [at], and they come every [period] seconds. [sure] is 0 to 1. Times are the caller's clock. */
internal class BeatGrid(val at: Double, val period: Double, val sure: Float)

/**
 * Follows the beat of a song from how strongly sound is starting at each moment (the onset envelope), one value
 * every [STEP] seconds, using only what has been heard so far.
 *
 * The tempo comes from how well the envelope matches itself at each of the next eight beats, so that whole bars decide:
 * a dotted rhythm matches at some of them, only the beat at all. The place of the beat comes from laying the last seconds over one
 * another, a beat at a time, with the low notes (the kick) counting double: where they pile up is the beat. Both are
 * slow to change their mind, as a listener is: a busy off-beat has to win clearly, and for a while, to move the beat.
 */
internal class BeatClock {
    private val strengths = FloatArray(SIZE)
    private val weights = FloatArray(SIZE)
    private var count = 0
    private var mean = 0f
    private var lowMean = 0f
    private var now = 0.0

    /** Steps between beats, and how often in a row the sound has asked for quite another tempo. */
    private var lag = 50f
    private var odd = 0
    private val belief = FloatArray(LAGS) { 1f / LAGS }
    private var match = 0f

    /** The step the next beat falls on, or negative before there is one; and for how many beats another place has looked better. */
    private var beat = -1.0
    private var rival = 0
    private var callAt = WARM_UP
    private var quietFor = 0

    /** The beats last called, or null while there is no steady pulse. */
    @Volatile var grid: BeatGrid? = null
        private set

    private fun strength(back: Int) = strengths[(count - back).mod(SIZE)]

    /** The next value of the envelope, and of its [low] part alone, heard at [time]. */
    fun push(envelope: Float, low: Float, time: Double) {
        now = time
        val rate = max(0.01f, 1f / (count + 1))
        mean += (envelope - mean) * rate
        lowMean += (low - lowMean) * rate
        val v = (max(0f, envelope - mean) / (mean + 1e-4f)).coerceAtMost(6f)
        quietFor = if (envelope > 1e-3f) 0 else quietFor + 1
        strengths[count.mod(SIZE)] = v
        weights[count.mod(SIZE)] = v + (max(0f, low - lowMean) / (lowMean + 1e-3f)).coerceAtMost(6f)
        count++
        if (count >= WARM_UP && count % 25 == 0) keepTempo()
        if (count >= callAt) call()
        if (quietFor > LOSE_AFTER) grid = null
    }

    /** Takes a new reading of the tempo: small changes are eased in, a different tempo only once it has insisted. */
    private fun keepTempo() {
        val was = lag
        tempo()
        if (count == WARM_UP) return
        val change = abs(lag - was) / was
        if (change < 0.04f) {
            lag = was + (lag - was) * (if (change < 0.006f) 0.3f else 0.15f)
            odd = 0
        } else if (++odd < INSIST) lag = was else odd = 0
    }

    /** Finds where in the beat the sound piles up, and calls the next beat there. */
    private fun call() {
        val bins = lag.toInt()
        val pile = FloatArray(bins)
        for (back in 0 until min(count, HISTORY)) {
            // This many steps ago is this far into a beat that would start now.
            val into = lag - 1e-3f - (back - 1e-3f).mod(lag)
            pile[min(bins - 1, into.toInt().coerceAtLeast(0))] += weights[(count - 1 - back).mod(SIZE)] * exp(-back / FADE)
        }
        val smooth = FloatArray(bins) { i ->
            var sum = 0f
            for (k in -6..6) sum += pile[(i + k).mod(bins)] * exp(-0.5f * (k / 2.2f) * (k / 2.2f))
            sum
        }
        /** The top of the hill at bin [i], between bins. */
        fun top(i: Int): Double {
            val a = smooth[(i - 1).mod(bins)]
            val c = smooth[(i + 1).mod(bins)]
            val bend = a - 2 * smooth[i] + c
            return i + 0.5 + (if (bend < 0f) (0.5f * (a - c) / bend).coerceIn(-0.5f, 0.5f) else 0f)
        }
        fun wrap(d: Double) = (d + lag / 2).mod(lag.toDouble()) - lag / 2
        val best = smooth.indices.maxBy { smooth[it] }
        var place = top(best)
        if (beat >= 0) {
            val held = (beat - count).mod(lag.toDouble())
            val reach = (0.14f * lag).toInt()
            val near = (-reach..reach).map { (held.toInt() + it).mod(bins) }.maxBy { smooth[it] }
            val elsewhere = abs(wrap(place - held)) > 0.14f * lag
            rival = if (elsewhere && smooth[best] > 1.2f * smooth[near]) rival + 1 else max(0, rival - 1)
            if (rival >= 4) rival = 0 else place = held + 0.5 * wrap(top(near) - held)
        }
        place = place.mod(lag.toDouble())
        // Never call a beat that is all but here: the marble is already on its way to it.
        beat = count + place + (if (place > 0.25 * lag) 0f else lag)
        callAt = max(count + lag.toInt() / 2, (beat - 0.3 * lag).toInt() + 1)
        grid = if (match < UNSURE || quietFor > LOSE_AFTER) null
        else BeatGrid(now + (beat - count - LATE) * STEP, lag.toDouble() * STEP, ((match - UNSURE) / 0.4f).coerceIn(0f, 1f))
    }

    private val matches = FloatArray(LAGS)
    private val next = FloatArray(LAGS)
    private val self = FloatArray((LAST_LAG + 1) * 8 + 4)

    private fun tempo() {
        val n = min(count, HISTORY)
        var average = 0f
        for (i in 1..n) average += strength(i)
        average /= n
        // Hardly any starts at all, only the wavering of a held sound: there is nothing to keep time to.
        if (average < FLAT) { match = 0f; return }
        average = 0f
        for (i in 1..n) average += weights[(count - i).mod(SIZE)]
        average /= n
        val x = FloatArray(n) { weights[(count - n + it).mod(SIZE)] - average }
        fun alike(q: Int): Float {
            if (q >= n) return 0f
            var sum = 0f
            for (i in 0 until n - q) sum += x[i] * x[i + q]
            return sum / max(n - q, 150)
        }
        val whole = alike(0)
        if (whole < 1e-6f) return
        self.fill(-1f)
        fun like(q: Int): Float {
            if (self[q] < 0f) self[q] = max(0f, alike(q) / whole)
            return self[q]
        }
        var total = 0f
        matches.fill(0f)
        for (m in 1..MULTIPLES) {
            if (n < m * 45 + 150) break
            total += 1f
            val r = if (m < 4) 1 else 2
            for (i in 0 until LAGS) {
                var best = 0f
                for (q in (FIRST_LAG + i) * m - r..(FIRST_LAG + i) * m + r) best = max(best, like(q))
                matches[i] += best
            }
        }
        if (total <= 0f) return
        var sum = 0f
        for (i in 0 until LAGS) {
            matches[i] /= total
            // Believed before, or a neighbour of it, or (rarely) a new tempo altogether.
            var held = LEAK
            for (j in max(0, i - 3)..min(LAGS - 1, i + 3)) held += belief[j] * exp(-0.5f * ((i - j) / 0.8f) * ((i - j) / 0.8f)) * 0.5f
            val octave = ln((FIRST_LAG + i) * STEP.toFloat() / 0.5f) / ln(2f) / 0.6f
            next[i] = held * exp(10f * matches[i] - 0.5f * octave * octave)
            sum += next[i]
        }
        var at = 0
        for (i in 0 until LAGS) {
            belief[i] = next[i] / sum
            if (belief[i] > belief[at]) at = i
        }
        match = matches[at]
        // Sharpen it on the longer repeats, where a small error in the beat has added up.
        var fine = (FIRST_LAG + at).toFloat()
        for (m in intArrayOf(2, 4, 8)) {
            val around = Math.round(fine * m)
            if (around + 4 >= n - 150 || around + 4 >= self.size) break
            var best = around
            for (q in around - 2..around + 2) if (like(q) > like(best)) best = q
            if (like(best) < 0.1f) continue
            val a = like(best - 1)
            val b = like(best)
            val c = like(best + 1)
            val bend = a - 2 * b + c
            fine = (best + (if (bend < 0f) (0.5f * (a - c) / bend).coerceIn(-0.5f, 0.5f) else 0f)) / m
        }
        lag = fine.coerceIn(FIRST_LAG.toFloat(), LAST_LAG.toFloat())
    }

    companion object {
        /** Seconds between one value and the next. */
        const val STEP = 0.01

        private const val FIRST_LAG = 33
        private const val LAST_LAG = 79
        private const val LAGS = LAST_LAG - FIRST_LAG + 1
        private const val SIZE = 1400
        private const val HISTORY = 1100
        private const val WARM_UP = 400
        private const val LOSE_AFTER = 150
        private const val FADE = 250f
        private const val INSIST = 10
        private const val LEAK = 1e-5f

        /** Below this the song does not repeat itself enough to call a beat. */
        private const val UNSURE = 0.10f

        /** The least an envelope must jump about, on average and against its own mean. */
        private const val FLAT = 0.08f

        /** How many beats on the sound is compared with itself. All of them, not only 2, 4 and 8: a dotted rhythm fits those too. */
        private const val MULTIPLES = 8

        /** How much later than the strike itself the envelope peaks, in steps. */
        private const val LATE = 1.3
    }
}

/**
 * The place in the song counted in beats, always moving forward: a smooth hand that follows a [BeatGrid]. When the
 * grid shifts, the hand runs a little fast or slow until it agrees again instead of jumping. With no grid it runs on
 * at the last tempo.
 */
internal class BeatHand(start: Double = 0.0) {
    var beat = start
        private set

    /** Seconds per beat. */
    var period = 0.5
        private set

    fun step(now: Double, dt: Double, grid: BeatGrid?, idle: Double = 0.5) {
        if (dt <= 0.0) return
        period += ((grid?.period ?: idle) - period) * (1 - exp(-dt / 0.4))
        var go = dt / period
        if (grid != null) {
            val off = (now - grid.at) / grid.period - (beat + go)
            val error = off - Math.rint(off)
            go += (error * (1 - exp(-dt / 0.18))).coerceIn(-0.6 * go, 0.9 * go)
        }
        beat += go
    }
}

/**
 * Turns the raw sound into the onset envelope [BeatClock] follows, and into how full the music is. One call per
 * capture of [SAMPLES] samples, newest last.
 */
internal class Ear {
    private val re = FloatArray(SAMPLES)
    private val im = FloatArray(SAMPLES)
    private val window = FloatArray(SAMPLES) { (0.5 - 0.5 * Math.cos(2 * Math.PI * it / (SAMPLES - 1))).toFloat() }
    private val history = Array(4) { FloatArray(BANDS) }
    private var heard = 0

    /** How much is sounding across the spectrum: higher in a full chorus than in a bare verse. */
    var fullness = 0f
        private set

    /** The envelope of the lowest notes alone, for the last capture: the kick and the bass. */
    var low = 0f
        private set

    /** The envelope of the upper half of the spectrum alone: claps, snares and cymbals. */
    var high = 0f
        private set

    /** The envelope for this capture; [gain] undoes the levelling Android applies to each one. */
    fun hear(wave: ByteArray, gain: Float): Float {
        for (i in 0 until SAMPLES) {
            re[i] = ((wave[i].toInt() and 0xFF) - 128) / 128f * gain * window[i]
            im[i] = 0f
        }
        fft(re, im)
        val bands = history[heard % 4]
        val before = history[(heard + 1) % 4]
        var rise = 0f
        var deep = 0f
        var sharp = 0f
        var full = 0f
        for (b in 0 until BANDS) {
            var sum = 0f
            for (k in EDGES[b] until EDGES[b + 1]) sum += kotlin.math.sqrt(re[k] * re[k] + im[k] * im[k])
            val v = ln(1f + 20f * sum / (EDGES[b + 1] - EDGES[b]))
            rise += max(0f, v - before[b]) * (if (b < 5) 1.6f else 1f)
            if (b < 3) deep += max(0f, v - before[b]) / 3
            if (b >= SHARP) sharp += max(0f, v - before[b]) / (BANDS - SHARP)
            full += v
            bands[b] = v
        }
        fullness = full / BANDS
        heard++
        low = if (heard < 5) 0f else deep
        high = if (heard < 5) 0f else sharp
        return if (heard < 5) 0f else rise / (BANDS + 3f)
    }

    companion object {
        const val SAMPLES = 1024

        /** Bands spaced as hearing is, from the first bin (about 47 Hz) to about 16 kHz, none narrower than a bin. */
        internal val EDGES: IntArray = (0..24).map { Math.round(Math.pow(340.0, it / 24.0)).toInt() }.distinct().toIntArray()
        private val BANDS = EDGES.size - 1

        /** The first band above about 1.5 kHz. */
        private val SHARP = EDGES.indexOfFirst { it >= 32 }
    }
}

/** In-place FFT; the length must be a power of two. */
internal fun fft(re: FloatArray, im: FloatArray) {
    val n = re.size
    var j = 0
    for (i in 1 until n) {
        var bit = n shr 1
        while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
        j = j or bit
        if (i < j) {
            val r = re[i]; re[i] = re[j]; re[j] = r
            val m = im[i]; im[i] = im[j]; im[j] = m
        }
    }
    var size = 2
    while (size <= n) {
        val turn = -2.0 * Math.PI / size
        val half = size / 2
        for (k in 0 until half) {
            val c = Math.cos(turn * k).toFloat()
            val s = Math.sin(turn * k).toFloat()
            var i = k
            while (i < n) {
                val r = re[i + half] * c - im[i + half] * s
                val m = re[i + half] * s + im[i + half] * c
                re[i + half] = re[i] - r
                im[i + half] = im[i] - m
                re[i] += r
                im[i] += m
                i += size
            }
        }
        size *= 2
    }
}

/** The part of the song the marble run is built for. */
internal enum class Part { Quiet, Normal, Chorus }

/** How the music feels now: [energy] 0 to 1 against the rest of the song so far, and the [part] that makes it. */
internal class Feel(val energy: Float = 0.5f, val part: Part = Part.Normal)

/**
 * Tells a chorus from a verse and a quiet passage by how full the sound is against the last minute of the same song.
 * It waits until it has heard enough, and does not flicker: leaving a part takes more than entering it did.
 */
internal class PartFinder {
    private val recent = ArrayDeque<Float>()
    private var smooth = -1f
    private var since = 0f
    private var part = Part.Normal

    @Volatile var feel = Feel()
        private set

    fun push(fullness: Float, dt: Float) {
        smooth = if (smooth < 0f) fullness else smooth + (fullness - smooth) * (1 - exp(-dt / 1.5f))
        since += dt
        if (since < 0.25f) return
        since = 0f
        recent.addLast(smooth)
        if (recent.size > 240) recent.removeFirst()
        if (recent.size < 32) return
        val sorted = recent.sorted()
        val low = sorted[sorted.size / 10]
        val high = sorted[sorted.size * 9 / 10]
        val middle = (low + high) / 2
        // A song that hardly changes is all one part: do not stretch its small wobbles into choruses.
        val spread = max(high - low, 0.45f)
        val energy = (0.5f + (smooth - middle) / spread).coerceIn(0f, 1f)
        part = when {
            energy > 0.82f || part == Part.Chorus && energy > 0.6f -> Part.Chorus
            energy < 0.18f || part == Part.Quiet && energy < 0.38f -> Part.Quiet
            else -> Part.Normal
        }
        feel = Feel(energy, part)
    }
}
