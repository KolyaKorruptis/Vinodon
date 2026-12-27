package io.github.kolyakorruptis.vinodon.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.log10
import kotlin.math.sqrt

class HissTest {
    @Test
    fun replacesTheSoundFromTheStart() {
        val samples = ShortArray(48000 * 2) { 5000 }
        val hiss = Hiss(48000, 2, 500_000)
        // In uneven pieces, like the audio pipeline does.
        val out = samples.toList().chunked(1234).flatMap { piece -> piece.toShortArray().also(hiss::process).toList() }.toShortArray()

        assertArrayEquals(samples.copyOf(48000), out.copyOf(48000))
        val noise = out.drop(48000 + 1000)
        assertEquals(0.0, noise.average(), 200.0)
        assertEquals(-40.0, 20 * log10(sqrt(noise.sumOf { it * it.toDouble() } / noise.size) / 32768), 1.0)
    }
}
