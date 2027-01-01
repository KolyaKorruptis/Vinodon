package io.github.kolyakorruptis.vinodon.ui

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

/**
 * Throws the sound away, as fast as it would have played. The player takes its time from the sound
 * output, and a real one only starts once it has about a quarter of a second of sound. With shorter
 * snippets the player doesn't deliver that much in advance, so it would wait forever.
 */
internal class SilentAudioSink(context: Context) : ForwardingAudioSink(DefaultAudioSink.Builder(context).build()) {
    private var bytesPerSecond = 0L
    private var startUs = AudioSink.CURRENT_POSITION_NOT_SET
    private var bytes = 0L
    private var playedUs = 0L
    private var lastUs = 0L
    private var isPlaying = false
    private var isAtEnd = false

    private val writtenUs get() = if (bytesPerSecond == 0L) 0 else bytes * 1_000_000 / bytesPerSecond

    private fun proceed() {
        val nowUs = SystemClock.elapsedRealtimeNanos() / 1000
        if (isPlaying) playedUs = minOf(playedUs + nowUs - lastUs, writtenUs)
        lastUs = nowUs
    }

    override fun configure(config: AudioSink.AudioSinkConfig) {
        val format = config.format
        bytesPerSecond = Util.getPcmFrameSize(format.pcmEncoding, format.channelCount).toLong() * format.sampleRate
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        proceed()
        if (startUs == AudioSink.CURRENT_POSITION_NOT_SET) startUs = presentationTimeUs
        if (writtenUs - playedUs > BUFFER_US) return false
        bytes += buffer.remaining()
        buffer.position(buffer.limit())
        return true
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        proceed()
        return if (startUs == AudioSink.CURRENT_POSITION_NOT_SET) startUs else startUs + playedUs
    }

    override fun play() {
        proceed()
        isPlaying = true
    }

    override fun pause() {
        proceed()
        isPlaying = false
    }

    override fun playToEndOfStream() {
        isAtEnd = true
    }

    override fun hasPendingData(): Boolean {
        proceed()
        return playedUs < writtenUs
    }

    override fun isEnded() = isAtEnd && !hasPendingData()

    override fun getAudioTrackBufferSizeUs() = BUFFER_US

    override fun flush() {
        startUs = AudioSink.CURRENT_POSITION_NOT_SET
        bytes = 0
        playedUs = 0
        isAtEnd = false
    }

    override fun reset() {
        flush()
        isPlaying = false
        super.reset()
    }
}

private const val BUFFER_US = 250_000L
