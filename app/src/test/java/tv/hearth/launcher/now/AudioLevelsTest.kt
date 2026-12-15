package tv.hearth.launcher.now

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioLevelsTest {
    /** Visualizer's FFT bytes for a pure tone in bin [bin] of [bins]. */
    private fun tone(bin: Int, bins: Int = 256, strength: Int = 100): ByteArray {
        val fft = ByteArray(bins * 2)
        fft[2 * bin] = strength.toByte()
        return fft
    }

    @Test fun fftMagnitudes_readRealAndImaginaryPairs() {
        val fft = ByteArray(8)
        fft[2] = 3; fft[3] = 4
        assertEquals(5f, fftMagnitudes(fft)[1], 0.001f)
    }

    @Test fun bandsOf_aBassTone_lightsTheLowBandsAndNotTheHighOnes() {
        // 44.1 kHz over 256 bins is about 86 Hz a bin: bin 2 is a bass note.
        val bands = bandsOf(fftMagnitudes(tone(2)), 44_100f, 48)
        assertTrue("low ${bands.take(20)}", bands.take(20).max() > 1f)
        assertEquals(0f, bands.takeLast(20).max(), 0.001f)
    }

    @Test fun bandsOf_aTrebleTone_lightsTheHighBandsNotTheLowOnes() {
        val bands = bandsOf(fftMagnitudes(tone(120)), 44_100f, 48)
        assertTrue(bands.takeLast(16).max() > 1f)
        assertEquals(0f, bands.take(24).max(), 0.001f)
    }

    @Test fun bandsOf_lowBandsTakeOneBinEach_soTheyDoNotRepeat() {
        // Four bass notes in four neighbouring bins must show up in four different bands.
        val fft = ByteArray(1024)
        for (bin in 1..4) fft[2 * bin] = (20 * bin).toByte()
        val bands = bandsOf(fftMagnitudes(fft), 48_000f, 48)
        assertEquals(4, bands.take(8).filter { it > 0f }.distinct().size)
    }

    @Test fun bandsOf_silence_isFlat() {
        assertEquals(0f, bandsOf(fftMagnitudes(ByteArray(512)), 44_100f, 48).max(), 0.0001f)
    }

    @Test fun pulseAt_peaksOnTheBeatAndFallsBetween() {
        assertEquals(1f, pulseAt(0f, 120f), 0.001f)
        assertTrue(pulseAt(0.25f, 120f) < 0.35f)
        assertEquals(1f, pulseAt(0.5f, 120f), 0.01f)
    }

    @Test fun drawnPulse_hasNoSpectrumAndNoBeat() {
        assertNull(Pulse.Drawn.band(0.5f))
        assertEquals(0f, Pulse.Drawn.beat(), 0f)
        assertEquals(0.8f, Pulse.Drawn.energy(), 0f)
    }
}
