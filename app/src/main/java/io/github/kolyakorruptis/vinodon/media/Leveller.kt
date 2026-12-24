package io.github.kolyakorruptis.vinodon.media

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Applies a constant [gain] and keeps peaks under [ceiling] with a look-ahead limiter, so
 * levelling a quiet recording up doesn't clip its loud moments.
 *
 * Every frame waits in a short delay line (5 ms). When it leaves, the gain envelope has already
 * been moving towards the lowest gain any frame in the line needs, so it is down before a peak
 * arrives instead of clipping it. Output is delayed by the look-ahead; [flush] returns the tail,
 * so the total length is unchanged. Works on interleaved 16-bit PCM.
 */
class Leveller(sampleRate: Int, private val channels: Int, private val gain: Float, private val ceiling: Float = CEILING) {

    private val lookahead = max(1, sampleRate * 5 / 1000)
    private val attack = 1f - exp(-4.0 / lookahead).toFloat()
    private val release = 1f - exp(-1.0 / (sampleRate * 0.1)).toFloat()

    // Delay line: gained samples and the gain each frame needs on its own.
    private val delay = FloatArray(lookahead * channels)
    private val need = FloatArray(lookahead)
    private var oldest = 0L      // absolute index of the oldest frame in the line
    private var next = 0L        // absolute index of the next frame to enter

    // Monotonic deque (indices with increasing need) for the sliding-window minimum, O(1) per frame.
    private val dqIndex = LongArray(lookahead + 1)
    private val dqNeed = FloatArray(lookahead + 1)
    private var dqHead = 0
    private var dqSize = 0

    private var envelope = 1f

    fun process(input: ShortArray, frames: Int = input.size / channels): ShortArray {
        val out = ShortArray(frames * channels)
        var written = 0
        for (f in 0 until frames) {
            // A full line: the oldest frame leaves before the new one takes its slot.
            if (next - oldest == lookahead.toLong()) {
                written = emitOldest(out, written, newNeed = frameNeed(input, f))
            }
            enter(input, f)
        }
        return if (written == out.size) out else out.copyOf(written)
    }

    /** The frames still in the delay line; call once at the end of the stream. */
    fun flush(): ShortArray {
        val out = ShortArray(((next - oldest) * channels).toInt())
        var written = 0
        while (oldest < next) written = emitOldest(out, written, newNeed = 1f)
        return out
    }

    private fun frameNeed(input: ShortArray, f: Int): Float {
        var peak = 0f
        for (c in 0 until channels) peak = max(peak, abs(input[f * channels + c] / 32768f * gain))
        return if (peak > ceiling) ceiling / peak else 1f
    }

    private fun enter(input: ShortArray, f: Int) {
        val slot = (next % lookahead).toInt()
        var peak = 0f
        for (c in 0 until channels) {
            val x = input[f * channels + c] / 32768f * gain
            delay[slot * channels + c] = x
            peak = max(peak, abs(x))
        }
        val n = if (peak > ceiling) ceiling / peak else 1f
        need[slot] = n
        // Drop entries that can never be the minimum again.
        while (dqSize > 0 && dqNeed[(dqHead + dqSize - 1) % dqIndex.size] >= n) dqSize--
        val tail = (dqHead + dqSize) % dqIndex.size
        dqIndex[tail] = next
        dqNeed[tail] = n
        dqSize++
        next++
    }

    private fun emitOldest(out: ShortArray, start: Int, newNeed: Float): Int {
        // Window = every frame still in the line, plus the one about to enter.
        while (dqSize > 0 && dqIndex[dqHead] < oldest) {
            dqHead = (dqHead + 1) % dqIndex.size
            dqSize--
        }
        val windowMin = if (dqSize > 0) min(dqNeed[dqHead], newNeed) else newNeed
        envelope += (windowMin - envelope) * (if (windowMin < envelope) attack else release)

        val slot = (oldest % lookahead).toInt()
        // Never let the leaving frame itself exceed the ceiling, even if the envelope lags.
        val g = min(envelope, need[slot])
        var w = start
        for (c in 0 until channels) out[w++] = toShort(delay[slot * channels + c] * g)
        oldest++
        return w
    }

    private fun toShort(x: Float): Short = (x.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort()

    companion object {
        /** -1 dBFS. */
        const val CEILING = 0.891f
    }
}
