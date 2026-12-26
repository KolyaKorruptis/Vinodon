package io.github.kolyakorruptis.vinodon.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class CutWriterTest {
    private val rate = 1000 // One frame per millisecond keeps the numbers readable.

    /** Feeds a song whose sample value is its time in ms (/ 32767), in chunks of 26 from [fromMs] on. */
    private fun cut(clip: MusicClip, fromMs: Int, toMs: Int, channels: Int = 2, missing: IntRange = IntRange.EMPTY): ShortArray {
        val out = ByteArrayOutputStream()
        val writer = CutWriter(out, clip, rate, channels, 1f)
        for (t in fromMs until toMs step 26) {
            if (t in missing) continue
            writer.add(FloatArray(26 * channels) { (t + it / channels) / 32767f }, t * 1000L + 300)
        }
        writer.finish()
        val bytes = out.toByteArray()
        assertEquals(bytes.size - 44, ByteBuffer.wrap(bytes, 40, 4).order(ByteOrder.LITTLE_ENDIAN).int)
        return ShortArray((bytes.size - 44) / 2).also {
            ByteBuffer.wrap(bytes, 44, bytes.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it)
        }
    }

    @Test
    fun startsExactlyAtTheChosenPoint() {
        val s = cut(MusicClip(File("x"), 5000, 2000, 2000), fromMs = 4000, toMs = 8000)
        assertEquals(2000 * 2, s.size)
        assertEquals(0, s[0].toInt())
        assertEquals(6000.0, s[1000 * 2].toDouble(), 1.0)
        assertEquals(6999.0 / FADE_MS, s[1999 * 2].toDouble(), 1.0) // One step before silence.
    }

    @Test
    fun shortSongIsFollowedBySilence() {
        val s = cut(MusicClip(File("x"), 0, 1000, 3000), fromMs = 0, toMs = 1000)
        assertEquals(3000 * 2, s.size)
        assertEquals(500.0, s[500 * 2].toDouble(), 1.0)
        assertTrue(s.drop(1000 * 2).all { it.toInt() == 0 })
    }

    @Test
    fun gapsKeepTheTiming() {
        val s = cut(MusicClip(File("x"), 1000, 2000, 2000), fromMs = 0, toMs = 4000, missing = 1000..1500)
        assertEquals(0, s[300 * 2].toInt())
        assertEquals(2000.0, s[1000 * 2].toDouble(), 1.0)
    }

    @Test
    fun surroundKeepsTheFirstTwoChannels() {
        val s = cut(MusicClip(File("x"), 0, 1000, 1000), fromMs = 0, toMs = 1200, channels = 6)
        assertEquals(1000 * 2, s.size)
        assertEquals(500.0, s[500 * 2].toDouble(), 1.0)
    }
}
