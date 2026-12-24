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
     * more on the whole video at upload. Blocking.
     */
    fun levellingGain(video: File): Float {
        val meter = decodeInto(video) ?: return 1f
        // Snippets under 400 ms have no gated block; measure them ungated.
        val lufs = meter.integratedLufs() ?: meter.ungatedLufs() ?: return 1f
        val db = (TARGET_LUFS - lufs).coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB)
        return 10.0.pow(db / 20.0).toFloat()
    }

    /** Decodes the first audio track completely into a [LoudnessMeter]; null without audio. */
    private fun decodeInto(video: File): LoudnessMeter? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(video.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            try {
                decoder.configure(format, null, null, 0)
                decoder.start()
                return decode(extractor, decoder, format)
            } finally {
                decoder.release()
            }
        } finally {
            extractor.release()
        }
    }

    private fun decode(extractor: MediaExtractor, decoder: MediaCodec, inputFormat: MediaFormat): LoudnessMeter {
        var sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var isFloat = false
        var meter = LoudnessMeter(sampleRate, channels)
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        while (true) {
            if (!inputDone) {
                val inIndex = decoder.dequeueInputBuffer(10_000)
                if (inIndex >= 0) {
                    val buffer = decoder.getInputBuffer(inIndex)!!
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) {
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
                    meter = LoudnessMeter(sampleRate, channels)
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
                    meter.add(samples)
                    decoder.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return meter
                }
            }
        }
    }
}
