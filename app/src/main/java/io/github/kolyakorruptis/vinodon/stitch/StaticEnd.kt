package io.github.kolyakorruptis.vinodon.stitch

import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import io.github.kolyakorruptis.vinodon.session.Snippet
import java.io.File
import java.io.IOException

/** How long the TV static at the end of a snippet lasts, like changing the channel. */
private const val STATIC_US = 250_000L

/** Shorter snippets get none: too little picture would remain, and the static could flash too often. */
private const val SHORTEST_US = 500_000L

/** When the [snippet] changes to static; null if none of its filters does that, and for single pictures. */
internal fun staticAfterUs(snippet: Snippet): Long? =
    if (snippet.isPicture || snippet.filters.none { it.endsInStatic }) null
    else staticAfterUs(snippet.file, snippet.recordedMs, snippet.speed)

/**
 * When the static begins in the video, counted from the snippet's first frame; null for none. Read from the
 * frames themselves, because the sound may be longer than the picture.
 */
internal fun staticAfterUs(file: File, recordedMs: Long, speed: Double): Long? {
    val extractor = MediaExtractor()
    return try {
        extractor.setDataSource(file.absolutePath)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
        } ?: return null
        extractor.selectTrack(track)
        val first = (extractor.sampleTime / speed).toLong()
        extractor.seekTo(maxOf(recordedMs * 1000 - (1_500_000 * speed).toLong(), 0), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val times = mutableListOf<Long>()
        while (extractor.sampleTime >= 0) {
            times += (extractor.sampleTime / speed).toLong()
            extractor.advance()
        }
        staticAfterUs(first, times)
    } catch (e: IOException) {
        Log.w("StaticEnd", "No static for ${file.name}", e)
        null
    } finally {
        extractor.release()
    }
}

/** [lastTimes] are the times of the snippet's last frames, in any order. */
internal fun staticAfterUs(first: Long, lastTimes: List<Long>): Long? {
    val times = lastTimes.sorted()
    if (times.size < 2) return null
    val end = times.last() + (times.last() - times[times.size - 2])
    if (end - first < SHORTEST_US) return null
    // Never more than a quarter of the snippet.
    val start = end - minOf(STATIC_US, (end - first) / 4)
    val i = times.indexOfFirst { it >= start - 1_000 }
    if (i < 1) return null
    // Halfway between two frames, so that rounding doesn't matter.
    return (times[i - 1] + times[i]) / 2 - first
}
