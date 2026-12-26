package io.github.kolyakorruptis.vinodon.media

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

/** Length of the fade at both ends of the music. */
const val FADE_MS = 150L

/** The part of a song that plays with a video: from [startMs] on, for [lengthMs] of the video's [videoMs]. */
data class MusicClip(val file: File, val startMs: Long, val lengthMs: Long, val videoMs: Long)

/** The volume (0 to 1) at [positionMs] of music that plays for [lengthMs], fading in and out. */
fun fadeVolume(positionMs: Double, lengthMs: Long): Float {
    val fade = minOf(FADE_MS.toDouble(), lengthMs / 2.0)
    if (fade <= 0) return 0f
    return (minOf(positionMs, lengthMs - positionMs) / fade).coerceIn(0.0, 1.0).toFloat()
}

/**
 * Cuts [clip] out of its song into a WAV file as long as the video, at an even volume and with
 * fades. The preview plays the same file that is shared and posted, so all sound alike. The last
 * few cuts stay in the cache until the next start of the app.
 */
suspend fun cutMusic(context: Context, clip: MusicClip): File = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "music").apply { mkdirs() }
    val name = listOf(clip.file.path, clip.file.lastModified(), clip.startMs, clip.lengthMs, clip.videoMs).hashCode()
    val cut = File(dir, "$name.wav")
    if (cut.exists()) {
        cut.setLastModified(System.currentTimeMillis())
        return@withContext cut
    }

    val part = File.createTempFile("cut", ".part", dir)
    try {
        val gain = AudioAnalysis.levellingGain(clip.file, clip.startMs, clip.lengthMs)
        var writer: CutWriter? = null
        BufferedOutputStream(part.outputStream()).use { out ->
            // Decoders drop the first moments after a jump, so begin a bit early.
            val from = maxOf(0, clip.startMs - PREROLL_MS)
            decodeAudio(clip.file, from, clip.startMs + clip.lengthMs - from) { samples, sampleRate, channels, timeUs ->
                ensureActive()
                val w = writer ?: CutWriter(out, clip, sampleRate, channels, gain).also { writer = it }
                w.add(samples, timeUs)
            }
            writer?.finish() ?: throw IOException("The song has no sound")
        }
        if (!part.renameTo(cut)) throw IOException("Couldn't save the cut")
    } finally {
        part.delete()
    }
    dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEEP)?.forEach { it.delete() }
    cut
}

private const val PREROLL_MS = 1000L
private const val KEEP = 3

/** Writes the WAV file for [clip] from decoded samples, which may start early or have gaps. */
internal class CutWriter(
    private val out: OutputStream,
    private val clip: MusicClip,
    private val sampleRate: Int,
    private val inputChannels: Int,
    gain: Float,
) {
    private val channels = minOf(inputChannels, 2)
    private val leveller = Leveller(sampleRate, channels, gain)
    private val musicFrames = clip.lengthMs * sampleRate / 1000
    private val totalFrames = maxOf(musicFrames, clip.videoMs * sampleRate / 1000)

    /** Where the next decoded frame belongs, counted from the start of the clip; null before the first. */
    private var position: Long? = null
    private var accepted = 0L
    private var written = 0L

    init {
        val dataSize = (totalFrames * channels * 2).toInt()
        out.write(
            ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                .put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVEfmt ".toByteArray()).putInt(16)
                .putShort(1).putShort(channels.toShort()).putInt(sampleRate).putInt(sampleRate * channels * 2)
                .putShort((channels * 2).toShort()).putShort(16)
                .put("data".toByteArray()).putInt(dataSize)
                .array()
        )
    }

    fun add(samples: FloatArray, timeUs: Long) {
        val byTime = (timeUs - clip.startMs * 1000) * sampleRate / 1_000_000
        // Timestamps are slightly rounded: count frames, and follow the timestamps only over real gaps.
        val start = position?.takeIf { abs(it - byTime) < sampleRate / 50 } ?: byTime
        val frames = samples.size / inputChannels
        position = start + frames

        if (start > accepted) silence(minOf(start, musicFrames) - accepted)
        val first = (accepted - start).coerceIn(0, frames.toLong()).toInt()
        val last = (musicFrames - start).coerceIn(first.toLong(), frames.toLong()).toInt()
        if (last == first) return
        accept(ShortArray((last - first) * channels) { i ->
            val s = samples[(first + i / channels) * inputChannels + i % channels]
            (s * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        })
    }

    fun finish() {
        silence(musicFrames - accepted)
        write(leveller.flush())
        while (written < totalFrames) {
            write(ShortArray((minOf(totalFrames - written, 4096L) * channels).toInt()))
        }
    }

    private fun silence(frames: Long) {
        var left = frames
        while (left > 0) {
            val n = minOf(left, 4096L)
            accept(ShortArray((n * channels).toInt()))
            left -= n
        }
    }

    private fun accept(samples: ShortArray) {
        accepted += samples.size / channels
        write(leveller.process(samples))
    }

    private fun write(samples: ShortArray) {
        val bytes = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in samples.indices) {
            val volume = fadeVolume((written + i / channels) * 1000.0 / sampleRate, clip.lengthMs)
            bytes.putShort((samples[i] * volume).roundToInt().toShort())
        }
        out.write(bytes.array())
        written += samples.size / channels
    }
}
