package io.github.kolyakorruptis.vinodon.media

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Runs [Leveller] in Media3's audio pipeline. Needs 16-bit PCM (put ToInt16PcmAudioProcessor first). */
class LevellingAudioProcessor(private val gain: Float) : BaseAudioProcessor() {

    private var leveller: Leveller? = null

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw UnhandledAudioFormatException(inputAudioFormat)
        // NOT_SET = inactive: nothing to do at unity gain.
        return if (gain == 1f) AudioFormat.NOT_SET else inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val format = inputAudioFormat
        val l = leveller ?: Leveller(format.sampleRate, format.channelCount, gain).also { leveller = it }
        val samples = ShortArray(inputBuffer.remaining() / 2)
        inputBuffer.order(ByteOrder.nativeOrder()).asShortBuffer().get(samples)
        inputBuffer.position(inputBuffer.limit())
        write(l.process(samples))
    }

    override fun onQueueEndOfStream() {
        leveller?.flush()?.let(::write)
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        leveller = null
    }

    override fun onReset() {
        leveller = null
    }

    private fun write(samples: ShortArray) {
        if (samples.isEmpty()) return
        val out = replaceOutputBuffer(samples.size * 2)
        for (s in samples) out.putShort(s)
        out.flip()
    }
}
