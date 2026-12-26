package io.github.kolyakorruptis.vinodon.media

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder
import kotlin.math.pow

object AudioAnalysis {

    /** Loudness target for uploads: -16 LUFS, the usual level for streaming on phones (AES TD1004). */
    const val TARGET_LUFS = -16.0

    /** Don't lift very quiet recordings by more than this; that would mostly raise noise. */
    private const val MAX_GAIN_DB = 20.0

    /**
     * The gain that brings [video]'s sound to [TARGET_LUFS]; 1 if it has no (or silent) sound.
     * Used per snippet before stitching, so loudness doesn't jump between snippets, and once
     * more on the whole video when it leaves the app. For music, [startMs] and [lengthMs] limit
     * it to the part that is used. Blocking.
     */
    fun levellingGain(video: File, startMs: Long = 0, lengthMs: Long? = null): Float {
        var measuring: LoudnessMeter? = null
        decodeAudio(video, startMs, lengthMs) { samples, sampleRate, channels, _ ->
            val m = measuring ?: LoudnessMeter(sampleRate, channels).also { measuring = it }
            m.add(samples)
        }
        val meter = measuring ?: return 1f
        // Snippets under 400 ms have no gated block; measure them ungated.
        val lufs = meter.integratedLufs() ?: meter.ungatedLufs() ?: return 1f
        val db = (TARGET_LUFS - lufs).coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB)
        return 10.0.pow(db / 20.0).toFloat()
    }
}

/**
 * Decodes the first audio track of [file], or [lengthMs] of it from [startMs] on, and passes the
 * samples on with their sample rate, channel count and time in µs. Does nothing without audio. Blocking.
 */
fun decodeAudio(
    file: File,
    startMs: Long = 0,
    lengthMs: Long? = null,
    onSamples: (samples: FloatArray, sampleRate: Int, channels: Int, timeUs: Long) -> Unit,
) {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.absolutePath)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return
        extractor.selectTrack(track)
        if (startMs > 0) extractor.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val format = extractor.getTrackFormat(track)
        val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        try {
            decoder.configure(format, null, null, 0)
            decoder.start()
            decode(extractor, decoder, format, lengthMs?.let { (startMs + it) * 1000 } ?: Long.MAX_VALUE, onSamples)
        } finally {
            decoder.release()
        }
    } finally {
        extractor.release()
    }
}

private fun decode(
    extractor: MediaExtractor,
    decoder: MediaCodec,
    inputFormat: MediaFormat,
    endUs: Long,
    onSamples: (FloatArray, Int, Int, Long) -> Unit,
) {
    var sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
    var channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
    var isFloat = false
    val info = MediaCodec.BufferInfo()
    var inputDone = false
    while (true) {
        if (!inputDone) {
            val inIndex = decoder.dequeueInputBuffer(10_000)
            if (inIndex >= 0) {
                val buffer = decoder.getInputBuffer(inIndex)!!
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0 || extractor.sampleTime >= endUs) {
                    decoder.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    decoder.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                    extractor.advance()
                }
            }
        }
        val outIndex = decoder.dequeueOutputBuffer(info, 10_000)
        when {
            outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                val f = decoder.outputFormat
                sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                isFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                    f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            }
            outIndex >= 0 -> {
                val buffer = decoder.getOutputBuffer(outIndex)!!.order(ByteOrder.nativeOrder())
                buffer.position(info.offset)
                buffer.limit(info.offset + info.size)
                val samples = if (isFloat) {
                    FloatArray(info.size / 4).also { buffer.asFloatBuffer().get(it) }
                } else {
                    val shorts = ShortArray(info.size / 2).also { buffer.asShortBuffer().get(it) }
                    FloatArray(shorts.size) { shorts[it] / 32768f }
                }
                if (samples.isNotEmpty()) onSamples(samples, sampleRate, channels, info.presentationTimeUs)
                decoder.releaseOutputBuffer(outIndex, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        }
    }
}
