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

    private var visualizer: Visualizer? = null
    private var peak = 1.2f
    private var bassAverage = 0f
    private var bassWas = 0f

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
        // Scale to the loudest recently, so a quiet song still moves and a loud one does not pin.
        val top = next.max()
        peak = max(top, peak * 0.997f).coerceAtLeast(1.2f)
        var sum = 0f
        for (i in 0 until bands) {
            val v = (next[i] / peak).coerceIn(0f, 1f)
            // Quick to rise, slower to fall.
            level[i] = if (v > level[i]) level[i] + (v - level[i]) * 0.75f else level[i] + (v - level[i]) * 0.28f
            sum += level[i]
        }
        loudness = (sum / bands).coerceIn(0f, 1f)
        val bass = (0 until max(1, bands / 8)).sumOf { next[it].toDouble() }.toFloat() / max(1, bands / 8)
        // A kick: the bass jumps above its own recent average.
        if (bass > bassAverage * 1.35f && bass > bassWas && bass > peak * 0.35f) beat = 1f else beat *= 0.82f
        bassAverage = bassAverage * 0.9f + bass * 0.1f
        bassWas = bass
    }

    companion object {
        const val BANDS = 48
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
 * Folds the bins into [count] bands spaced like hearing is (low ones narrow, high ones wide), from 40 Hz
 * to 12 kHz, taking the strongest bin in each, on a log scale so a quiet band still shows.
 */
internal fun bandsOf(magnitudes: FloatArray, sampleRateHz: Float, count: Int): FloatArray {
    val binHz = sampleRateHz / 2 / magnitudes.size.coerceAtLeast(1)
    val low = 40f
    val high = minOf(12_000f, sampleRateHz / 2 - 1)
    val ratio = high / low
    return FloatArray(count) { i ->
        val from = low * Math.pow(ratio.toDouble(), i.toDouble() / count).toFloat()
        val to = low * Math.pow(ratio.toDouble(), (i + 1).toDouble() / count).toFloat()
        val a = (from / binHz).toInt().coerceIn(1, magnitudes.lastIndex)
        val b = (to / binHz).toInt().coerceIn(a, magnitudes.lastIndex)
        var strongest = 0f
        for (k in a..b) strongest = max(strongest, magnitudes[k])
        log10(1f + strongest * 4f)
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

/** What the visuals follow: the measured music when there is permission and sound, a drawn rhythm otherwise. */
class Pulse(private val levels: AudioLevels?, private val fallback: () -> Float) {
    val live: Boolean get() = levels?.live == true

    /** How lively it is now, 0.15 to 1: falls in quiet passages. */
    fun energy(): Float = if (live) (levels!!.loudness * 2.4f).coerceIn(0.15f, 1f) else fallback()

    /** 1 on a kick, then falling away; 0 when nothing is measured. */
    fun beat(): Float = if (live) levels!!.beat else 0f

    /** Loudness at [fraction] across the spectrum (0 is bass), or null when nothing is measured. */
    fun band(fraction: Float): Float? {
        val l = levels?.takeIf { it.live } ?: return null
        val x = fraction.coerceIn(0f, 1f) * (l.level.size - 1)
        val i = x.toInt().coerceAtMost(l.level.size - 2)
        val f = x - i
        return l.level[i] * (1 - f) + l.level[i + 1] * f
    }

    companion object {
        val Drawn = Pulse(null) { 0.8f }
    }
}
