package io.github.kolyakorruptis.vinodon.media

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.tan

/**
 * Integrated loudness per ITU-R BS.1770-4 / EBU R128, for mono or stereo: K-weighting, 400 ms
 * blocks with 75 % overlap, absolute gate at -70 LUFS and relative gate 10 LU below.
 * Feed interleaved float samples (-1..1) with [add], then read [integratedLufs] and [samplePeak].
 */
class LoudnessMeter(private val sampleRate: Int, private val channels: Int) {

    private val filters = Array(channels) { KWeighting(sampleRate) }
    private val framesPer100ms = sampleRate / 10

    /** Sum of squared K-weighted samples (all channels) per 100 ms, the building block of the 400 ms blocks. */
    private val subBlocks = ArrayList<Double>()
    private var currentSum = 0.0
    private var currentFrames = 0

    var samplePeak = 0f
        private set

    fun add(interleaved: FloatArray, frames: Int = interleaved.size / channels) {
        var i = 0
        for (f in 0 until frames) {
            var frameSum = 0.0
            for (c in 0 until channels) {
                val x = interleaved[i++]
                samplePeak = max(samplePeak, abs(x))
                val y = filters[c].process(x.toDouble())
                frameSum += y * y
            }
            currentSum += frameSum
            if (++currentFrames == framesPer100ms) {
                subBlocks.add(currentSum)
                currentSum = 0.0
                currentFrames = 0
            }
        }
    }

    /** Integrated loudness in LUFS, or null if everything was below the absolute gate (silence). */
    fun integratedLufs(): Double? {
        if (subBlocks.size < 4) return null
        val blockFrames = 4.0 * framesPer100ms
        // Mean square per 400 ms block, stepping 100 ms.
        val blocks = (0..subBlocks.size - 4).map { i ->
            (subBlocks[i] + subBlocks[i + 1] + subBlocks[i + 2] + subBlocks[i + 3]) / blockFrames
        }
        val aboveAbsolute = blocks.filter { loudness(it) > ABSOLUTE_GATE }
        if (aboveAbsolute.isEmpty()) return null
        val relativeGate = loudness(aboveAbsolute.average()) - 10.0
        val gated = aboveAbsolute.filter { loudness(it) > relativeGate }
        return loudness(gated.average())
    }

    /**
     * Loudness over everything fed in, without gating. For snippets shorter than one 400 ms
     * block, where [integratedLufs] has nothing to measure. Null for silence.
     */
    fun ungatedLufs(): Double? {
        val frames = subBlocks.size.toLong() * framesPer100ms + currentFrames
        if (frames == 0L) return null
        val meanSquare = (subBlocks.sum() + currentSum) / frames
        return loudness(meanSquare).takeIf { it > ABSOLUTE_GATE }
    }

    private fun loudness(meanSquare: Double) = -0.691 + 10.0 * log10(meanSquare)

    /** The two biquads of BS.1770's K-weighting, with coefficients derived for any sample rate. */
    private class KWeighting(rate: Int) {
        private val b: DoubleArray
        private val a: DoubleArray
        private val b2: DoubleArray
        private val a2: DoubleArray
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
        private var u1 = 0.0; private var u2 = 0.0; private var z1 = 0.0; private var z2 = 0.0

        init {
            // Stage 1: high shelf (head effects).
            var f0 = 1681.974450955533
            val g = 3.999843853973347
            var q = 0.7071752369554196
            var k = tan(PI * f0 / rate)
            val vh = 10.0.pow(g / 20.0)
            val vb = vh.pow(0.4996667741545416)
            var a0 = 1.0 + k / q + k * k
            b = doubleArrayOf((vh + vb * k / q + k * k) / a0, 2.0 * (k * k - vh) / a0, (vh - vb * k / q + k * k) / a0)
            a = doubleArrayOf(2.0 * (k * k - 1.0) / a0, (1.0 - k / q + k * k) / a0)
            // Stage 2: high pass (RLB weighting).
            f0 = 38.13547087602444
            q = 0.5003270373238773
            k = tan(PI * f0 / rate)
            a0 = 1.0 + k / q + k * k
            b2 = doubleArrayOf(1.0, -2.0, 1.0)
            a2 = doubleArrayOf(2.0 * (k * k - 1.0) / a0, (1.0 - k / q + k * k) / a0)
        }

        fun process(x: Double): Double {
            val y = b[0] * x + b[1] * x1 + b[2] * x2 - a[0] * y1 - a[1] * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            val z = b2[0] * y + b2[1] * u1 + b2[2] * u2 - a2[0] * z1 - a2[1] * z2
            u2 = u1; u1 = y; z2 = z1; z1 = z
            return z
        }
    }

    private companion object {
        const val ABSOLUTE_GATE = -70.0
    }
}
