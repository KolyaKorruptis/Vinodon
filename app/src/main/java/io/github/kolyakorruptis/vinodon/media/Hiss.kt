package io.github.kolyakorruptis.vinodon.media

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Replaces the sound with the hiss of an empty TV channel, from [startUs] to the end: noise as it
 * comes out of an old TV's small speaker, without highs and deep lows. Interleaved 16-bit samples.
 */
class Hiss(private val sampleRate: Int, private val channels: Int, startUs: Long) {
    private val start = startUs * sampleRate / 1_000_000
    private val random = Random(1995)
    private var frame = 0L
    private val highs = share(1000f)
    private val lows = share(200f)
    private var once = 0f
    private var twice = 0f
    private var thrice = 0f
    private var deep = 0f

    /** How far a simple low-pass filter with this cutoff moves towards its input per sample. */
    private fun share(hertz: Float) = 1 - exp(-2 * PI.toFloat() * hertz / sampleRate)

    fun process(samples: ShortArray) {
        for (i in 0 until samples.size / channels) {
            val since = frame++ - start
            if (since < 0) continue
            once += highs * ((random.nextFloat() * 2 - 1) * LEVEL - once)
            twice += highs * (once - twice)
            thrice += highs * (twice - thrice)
            deep += lows * (thrice - deep)
            val noise = thrice - deep
            // A few milliseconds of crossfade, so that it doesn't click.
            val hiss = minOf(1f, since / (0.003f * sampleRate))
            for (c in i * channels until (i + 1) * channels) {
                samples[c] = (samples[c] * (1 - hiss) + noise * 32767 * hiss).roundToInt().toShort()
            }
        }
    }

    private companion object {
        const val LEVEL = 0.14f // about -40 dBFS after the filters: a faint rush behind the levelled snippets
    }
}

/** Runs [Hiss] in Media3's audio pipeline. Needs 16-bit PCM (put ToInt16PcmAudioProcessor first). */
class HissAudioProcessor(private val startUs: Long) : BaseAudioProcessor() {

    private var hiss: Hiss? = null

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val format = inputAudioFormat
        val h = hiss ?: Hiss(format.sampleRate, format.channelCount, startUs).also { hiss = it }
        val samples = ShortArray(inputBuffer.remaining() / 2)
        if (samples.isEmpty()) return
        inputBuffer.order(ByteOrder.nativeOrder()).asShortBuffer().get(samples)
        inputBuffer.position(inputBuffer.limit())
        h.process(samples)
        val out = replaceOutputBuffer(samples.size * 2)
        for (s in samples) out.putShort(s)
        out.flip()
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        hiss = null
    }

    override fun onReset() {
        hiss = null
    }
}
