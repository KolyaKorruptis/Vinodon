package io.github.kolyakorruptis.vinodon.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

class LevellerTest {

    private fun sine(rate: Int, seconds: Double, dbfs: Double, channels: Int = 2): ShortArray {
        val amp = 10.0.pow(dbfs / 20.0)
        val frames = (rate * seconds).toInt()
        return ShortArray(frames * channels) { i ->
            (amp * sin(2 * PI * 440.0 * (i / channels) / rate) * 32767).roundToInt().toShort()
        }
    }

    /** Runs the input through in uneven chunks, like the audio pipeline does. */
    private fun run(l: Leveller, input: ShortArray, channels: Int = 2): ShortArray {
        val out = ArrayList<Short>()
        var pos = 0
        var chunk = 1000
        while (pos < input.size) {
            val end = minOf(input.size, pos + chunk * channels)
            out += l.process(input.copyOfRange(pos, end)).toList()
            pos = end
            chunk = if (chunk == 1000) 337 else 1000
        }
        out += l.flush().toList()
        return out.toShortArray()
    }

    @Test fun keepsLength() {
        val input = sine(48000, 2.0, -20.0)
        assertEquals(input.size, run(Leveller(48000, 2, 2f), input).size)
    }

    @Test fun quietAudioIsAmplifiedExactlyAndInTime() {
        val input = sine(48000, 1.0, -30.0)
        val out = run(Leveller(48000, 2, 2f), input)
        for (i in input.indices step 97) assertEquals(input[i] * 2.0, out[i].toDouble(), 2.0)
    }

    @Test fun loudAudioStaysUnderCeiling() {
        val input = sine(48000, 2.0, -6.0)  // +12 dB gain would reach +6 dBFS
        val out = run(Leveller(48000, 2, 4f), input)
        val peak = out.maxOf { abs(it.toInt()) } / 32767f
        assertTrue("peak $peak", peak <= Leveller.CEILING + 0.001f)
        assertTrue("peak $peak", peak > 0.8f)
    }

    @Test fun suddenPeakIsCaught() {
        // Silence, then a full-scale burst: the look-ahead must turn down before it.
        val input = ShortArray(48000 * 2) + ShortArray(4800 * 2) { 32000 } + ShortArray(4800 * 2)
        val out = run(Leveller(48000, 2, 3f), input)
        assertTrue(out.all { abs(it.toInt()) / 32767f <= Leveller.CEILING + 0.001f })
    }
}
