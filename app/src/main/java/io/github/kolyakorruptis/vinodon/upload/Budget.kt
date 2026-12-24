package io.github.kolyakorruptis.vinodon.upload

/**
 * The video bitrate (bit/s) that keeps an upload of [durationMs] under [sizeLimit] bytes,
 * leaving 5 % for the container and [audioBitrate] for the sound; at most [max].
 * Null if it would have to drop below [min], i.e. the video is too long for that limit.
 */
fun uploadVideoBitrate(durationMs: Long, sizeLimit: Long, audioBitrate: Int, max: Int, min: Int = 300_000): Int? {
    val seconds = durationMs.coerceAtLeast(1) / 1000.0
    val budget = sizeLimit * 0.95 * 8 / seconds - audioBitrate
    if (budget < min) return null
    return budget.coerceAtMost(max.toDouble()).toInt()
}
