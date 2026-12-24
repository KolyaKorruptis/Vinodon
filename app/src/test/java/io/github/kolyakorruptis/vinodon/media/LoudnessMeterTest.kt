package io.github.kolyakorruptis.vinodon.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** Reference values from EBU Tech 3341 (sine tests: a stereo 1 kHz sine at X dBFS reads X LUFS). */
class LoudnessMeterTest {

    private fun sine(rate: Int, seconds: Double, dbfs: Double, channels: Int = 2, freq: Double = 1000.0): FloatArray {
        val amp = 10.0.pow(dbfs / 20.0)
        val frames = (rate * seconds).toInt()
        return FloatArray(frames * channels) { i -> (amp * sin(2 * PI * freq * (i / channels) / rate)).toFloat() }
    }

    private fun measure(rate: Int, samples: FloatArray, channels: Int = 2): Double? =
        LoudnessMeter(rate, channels).apply { add(samples) }.integratedLufs()

    @Test fun sineMinus23At48k() = assertEquals(-23.0, measure(48000, sine(48000, 20.0, -23.0))!!, 0.1)
    @Test fun sineMinus33At48k() = assertEquals(-33.0, measure(48000, sine(48000, 20.0, -33.0))!!, 0.1)
    @Test fun sineMinus23At44k() = assertEquals(-23.0, measure(44100, sine(44100, 20.0, -23.0))!!, 0.1)

    /** EBU Tech 3341 test 3: -36 / -23 / -36 dBFS for 10 / 60 / 10 s reads -23 LUFS (the gate ignores the quiet parts). */
    @Test fun relativeGate() {
        val samples = sine(48000, 10.0, -36.0) + sine(48000, 60.0, -23.0) + sine(48000, 10.0, -36.0)
        assertEquals(-23.0, measure(48000, samples)!!, 0.1)
    }

    /** EBU Tech 3341 test 5: -26 / -20 / -26 dBFS for 20 / 20.1 / 20 s reads -23 LUFS. */
    @Test fun relativeGateMixed() {
        val samples = sine(48000, 20.0, -26.0) + sine(48000, 20.1, -20.0) + sine(48000, 20.0, -26.0)
        assertEquals(-23.0, measure(48000, samples)!!, 0.1)
    }

    @Test fun silenceIsNull() = assertNull(measure(48000, FloatArray(48000 * 2 * 5)))

    @Test fun samplePeak() {
        val meter = LoudnessMeter(48000, 2).apply { add(sine(48000, 1.0, -6.0)) }
        assertEquals(10.0.pow(-6.0 / 20.0), meter.samplePeak.toDouble(), 0.001)
    }

    /** A 0.3 s snippet has no gated block, but the ungated value still reads the level. */
    @Test fun shortSnippetUngated() {
        val meter = LoudnessMeter(48000, 2).apply { add(sine(48000, 0.3, -23.0)) }
        assertNull(meter.integratedLufs())
        assertEquals(-23.0, meter.ungatedLufs()!!, 0.3)
    }
}
