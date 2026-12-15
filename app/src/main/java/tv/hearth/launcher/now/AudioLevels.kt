package tv.hearth.launcher.now

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * What the TV is playing right now, as bands of loudness from bass to treble and a beat, for the bars
 * and waves to follow. It listens to the sound going out of the TV, not the microphone, and keeps
 * nothing: the numbers are the only thing it makes, and they are gone a moment later.
 *
 * Android only allows this with the microphone permission (it files it under that name), so it is
 * off until `scripts/install.sh --audio-reactive` grants it. Without it, [live] is false and the
 * visuals fall back to a drawn rhythm.
 */
class AudioLevels(private val context: Context, private val bands: Int = BANDS) {
    /** Loudness per band, 0 to 1, bass first. */
    val level = FloatArray(bands)

    /** 1 on a kick, falling away quickly: the beat. */
    @Volatile var beat = 0f
        private set

    /** How loud it is overall, 0 to 1: quiet passages sit near 0. */
    @Volatile var loudness = 0f
        private set

    @Volatile var live = false
        private set

    /** Counts up once per hit; read [lastOnset] when it changes. */
    @Volatile var onsets = 0
        private set

    @Volatile var lastOnset: Onset? = null
        private set

    private val detector = OnsetDetector()

    private var visualizer: Visualizer? = null
    private var frames = 0
    private var peak = PEAK_FLOOR
    private var bassAverage = 0f
    private var lastBeat = 0L

    fun allowed(): Boolean = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun start() {
        if (visualizer != null || !allowed()) return
        visualizer = runCatching {
            Visualizer(0).apply {
                enabled = false
                captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
                val rate = Visualizer.getMaxCaptureRate()
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, samplingRate: Int) = Unit
                    override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                        if (fft != null) analyse(fft, samplingRate)
                    }
                }, rate, false, true)
                enabled = true
            }
        }.getOrNull()
        live = visualizer != null
    }

    fun stop() {
        runCatching { visualizer?.enabled = false; visualizer?.release() }
        visualizer = null
        live = false
        level.fill(0f)
        beat = 0f
        loudness = 0f
    }

    private fun analyse(fft: ByteArray, samplingRateMilliHz: Int) {
        val magnitudes = fftMagnitudes(fft)
        val next = bandsOf(magnitudes, samplingRateMilliHz / 1000f, bands)
        // Scale to the loudest recently (slowly forgotten, never below a floor), so a quiet song stays
        // low and a loud one does not pin. Each band shows how far below that peak it sits: 40 dB of range.
        peak = max(next.max(), peak * 0.9985f).coerceAtLeast(PEAK_FLOOR)
        var sum = 0f
        for (i in 0 until bands) {
            // Music falls off towards the treble; a tilt lifts it so the whole spectrum shows.
            val v = ((20f * log10(next[i] / peak + 1e-6f)) + RANGE_DB + TILT_DB * i / bands) / RANGE_DB
            val level = v.coerceIn(0f, 1f)
            // Raw: the drawing side smooths it between captures, so it can react at once.
            this.level[i] = level
            sum += level
        }
        loudness = (sum / bands).coerceIn(0f, 1f)
        detector.feed(level, android.os.SystemClock.uptimeMillis())?.let {
            lastOnset = it
            onsets++
        }
        // A kick: the bass jumps well above its own recent average, and is a fair part of the peak.
        val lowBands = max(1, bands / 8)
        var bass = 0f
        for (i in 0 until lowBands) bass += next[i]
        bass /= lowBands
        val now = android.os.SystemClock.uptimeMillis()
        if (bass > bassAverage * 1.45f && bass > peak * 0.25f && now - lastBeat > 230) {
            beat = 1f
            lastBeat = now
        } else {
            beat *= 0.8f
        }
        bassAverage = bassAverage * 0.9f + bass * 0.1f
        // Developer aid: `adb shell setprop log.tag.HearthAudio DEBUG` prints what is heard, once a second.
        if (++frames % 20 == 0 && android.util.Log.isLoggable("HearthAudio", android.util.Log.DEBUG)) {
            android.util.Log.d("HearthAudio", "rate=${samplingRateMilliHz / 1000}Hz peak=$peak loudness=$loudness beat=$beat low=${this.level.take(6)} mid=${this.level.slice(20..25)} high=${this.level.takeLast(6)}")
        }
    }

    companion object {
        const val BANDS = 48
        private const val RANGE_DB = 40f
        private const val TILT_DB = 14f
        private const val PEAK_FLOOR = 12f
    }
}

/** A note-like hit in the sound: how hard it was, and where in the spectrum (0 bass, 1 treble) it landed. */
class Onset(val strength: Float, val band: Float)

/**
 * Finds hits: moments when many bands rise together faster than they have lately. It sums how much each band
 * has gone up since the last capture (spectral flux), and calls it a hit when that is well above its own
 * recent average and not too soon after the last one.
 */
class OnsetDetector(private val minGapMillis: Long = 110L) {
    private var previous: FloatArray? = null
    private val history = ArrayDeque<Float>()
    private var lastAt = Long.MIN_VALUE / 2

    fun feed(levels: FloatArray, nowMillis: Long): Onset? {
        val before = previous
        previous = levels.copyOf()
        if (before == null) return null
        var flux = 0f
        var weighted = 0f
        for (i in levels.indices) {
            val rise = levels[i] - before[i]
            if (rise > 0f) {
                flux += rise
                weighted += rise * i
            }
        }
        val mean = if (history.isEmpty()) 0f else history.average().toFloat()
        val deviation = if (history.size < 2) 0f else kotlin.math.sqrt(history.map { (it - mean) * (it - mean) }.average().toFloat())
        history.addLast(flux)
        if (history.size > 24) history.removeFirst()
        val bar = max(mean + 1.4f * deviation, 1.2f)
        if (flux < bar || nowMillis - lastAt < minGapMillis) return null
        lastAt = nowMillis
        return Onset(((flux - mean) / (flux + 1f)).coerceIn(0.2f, 1f), (weighted / flux / (levels.size - 1)).coerceIn(0f, 1f))
    }
}

/** The size of each frequency bin from Visualizer's FFT bytes (real, imaginary pairs; the first two are DC and Nyquist). */
internal fun fftMagnitudes(fft: ByteArray): FloatArray {
    val n = fft.size / 2
    return FloatArray(n) { k ->
        if (k == 0) kotlin.math.abs(fft[0].toInt()).toFloat()
        else {
            val re = fft[2 * k].toInt().toFloat()
            val im = fft[2 * k + 1].toInt().toFloat()
            sqrt(re * re + im * im)
        }
    }
}

/**
 * Folds the bins into [count] bands spaced like hearing is: from 40 Hz to 12 kHz on a log scale, but never
 * narrower than one bin, so the lowest bands (where a bin is wide) take one bin each in turn instead of
 * repeating. Each band holds its strongest bin, as a linear magnitude.
 */
internal fun bandsOf(magnitudes: FloatArray, sampleRateHz: Float, count: Int): FloatArray {
    val binHz = sampleRateHz / 2 / magnitudes.size.coerceAtLeast(1)
    val low = 40f
    val high = minOf(12_000f, sampleRateHz / 2 - 1)
    val ratio = high / low
    val last = magnitudes.lastIndex
    var from = 1
    return FloatArray(count) { i ->
        val logEnd = (low * Math.pow(ratio.toDouble(), (i + 1).toDouble() / count).toFloat() / binHz).toInt()
        val a = from.coerceAtMost(last)
        val b = max(a, logEnd).coerceAtMost(last)
        from = b + 1
        var strongest = 0f
        for (k in a..b) strongest = max(strongest, magnitudes[k])
        strongest
    }
}

/** A drawn rhythm for when nothing can be heard: [tempoBpm] pulses a second apart, quieter when [calm]. */
internal fun pulseAt(timeSeconds: Float, tempoBpm: Float): Float {
    val phase = (timeSeconds * tempoBpm / 60f) % 1f
    return exp(-phase * 5f)
}

private fun exp(x: Float) = kotlin.math.exp(x)

/** One listener shared by everything on screen that follows the music; it runs only while something uses it. */
object Listening {
    private var levels: AudioLevels? = null
    private var users = 0

    fun levels(context: Context): AudioLevels = levels ?: AudioLevels(context.applicationContext).also { levels = it }

    fun acquire(context: Context) {
        if (users++ == 0) levels(context).start()
    }

    fun release() {
        if (users > 0 && --users == 0) levels?.stop()
    }
}

/**
 * What the visuals follow: the measured music when there is permission and sound, a drawn rhythm otherwise.
 * Captures arrive about twenty times a second; [advance] glides what is shown towards the latest one every
 * time something draws (quick up, slower down), so motion is smooth and still reacts on the beat.
 * [gain] is the viewer's intensity setting: it scales everything that moves.
 */
class Pulse(private val levels: AudioLevels?, private val fallback: () -> Float, val gain: Float = 1f) {
    private val shown = FloatArray(AudioLevels.BANDS)
    private var shownBeat = 0f
    private var shownLoud = 0f
    private var at = 0L

    val live: Boolean get() = levels?.live == true

    private fun advance() {
        val l = levels?.takeIf { it.live } ?: return
        val now = android.os.SystemClock.uptimeMillis()
        if (now == at) return
        val dt = (if (at == 0L) 33L else (now - at)).coerceIn(1L, 100L) / 1000f
        at = now
        val rise = 1f - kotlin.math.exp(-dt * 30f)
        val fall = 1f - kotlin.math.exp(-dt * 7f)
        for (i in shown.indices) shown[i] += (l.level[i] - shown[i]) * (if (l.level[i] > shown[i]) rise else fall)
        shownLoud += (l.loudness - shownLoud) * (if (l.loudness > shownLoud) rise else fall)
        shownBeat = max(l.beat, shownBeat * kotlin.math.exp(-dt * 6f))
    }

    /** How lively it is now: falls in quiet passages, rises with the intensity setting. */
    fun energy(): Float {
        if (!live) return fallback() * gain
        advance()
        return (shownLoud * 2.4f * gain).coerceIn(0.1f, 1.6f)
    }

    /** 1 on a kick, then falling away; 0 when nothing is measured. */
    fun beat(): Float {
        if (!live) return 0f
        advance()
        return shownBeat * gain
    }

    private var seenOnsets = 0

    /** The newest hit since the last call, or null. Only while the sound is measured. */
    fun takeOnset(): Onset? {
        val l = levels?.takeIf { it.live } ?: return null
        val count = l.onsets
        if (count == seenOnsets) return null
        seenOnsets = count
        return l.lastOnset
    }

    /** Loudness at [fraction] across the spectrum (0 is bass), or null when nothing is measured. */
    fun band(fraction: Float): Float? {
        if (!live) return null
        advance()
        val x = fraction.coerceIn(0f, 1f) * (shown.size - 1)
        val i = x.toInt().coerceAtMost(shown.size - 2)
        val f = x - i
        return (shown[i] * (1 - f) + shown[i + 1] * f) * gain
    }

    companion object {
        val Drawn = Pulse(null, { 0.8f })
    }
}
