package io.github.kolyakorruptis.vinodon.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.sqrt

/** A music file in the app's own storage. */
data class Song(val file: File, val title: String, val durationMs: Long)

/** Copies the picked music file into the cache, so it stays usable when the original is moved or deleted. */
suspend fun importSong(context: Context, uri: Uri): Song = withContext(Dispatchers.IO) {
    val file = File(context.cacheDir, "song-${System.currentTimeMillis()}")
    try {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Can't open $uri")
        input.use { from -> file.outputStream().use { from.copyTo(it) } }
        val durationMs = audioDurationMs(file) ?: throw IOException("No usable sound in this file")
        Song(file, readTitle(file) ?: fileName(context, uri) ?: "Music", durationMs)
    } catch (e: Exception) {
        file.delete()
        throw e
    }
}

private fun audioDurationMs(file: File): Long? {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.absolutePath)
        val format = (0 until extractor.trackCount).map(extractor::getTrackFormat)
            .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
        if (!format.containsKey(MediaFormat.KEY_DURATION)) return null
        return (format.getLong(MediaFormat.KEY_DURATION) / 1000).takeIf { it > 0 }
    } finally {
        extractor.release()
    }
}

/** "Artist – Title" from the file's tags, or just the title; null without one. */
private fun readTitle(file: File): String? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(file.absolutePath)
        val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()
        val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim()
        if (title.isNullOrEmpty()) null else if (artist.isNullOrEmpty()) title else "$artist – $title"
    } catch (e: RuntimeException) {
        null
    } finally {
        retriever.release()
    }
}

private fun fileName(context: Context, uri: Uri): String? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0)?.substringBeforeLast('.')?.ifEmpty { null } else null
    }

/**
 * How loud the song is over time, as [bars] values from 0 to 1. Decoding takes a few seconds, so
 * [onUpdate] gets what is known so far now and then, and the full result at the end.
 */
suspend fun loadWaveform(song: Song, bars: Int, onUpdate: (List<Float>) -> Unit) = withContext(Dispatchers.IO) {
    val energy = DoubleArray(bars)
    val counts = LongArray(bars)
    var sent = System.currentTimeMillis()

    fun publish() {
        val levels = energy.indices.map { if (counts[it] == 0L) 0.0 else sqrt(energy[it] / counts[it]) }
        val max = levels.max()
        onUpdate(levels.map { if (max > 0) (it / max).toFloat() else 0f })
    }

    decodeAudio(song.file) { samples, _, _, timeUs ->
        ensureActive()
        // One buffer is only a few hundredths of a second, so it counts as a whole.
        val bar = (timeUs / 1000 * bars / song.durationMs).toInt().coerceIn(0, bars - 1)
        for (s in samples) energy[bar] += s.toDouble() * s
        counts[bar] += samples.size.toLong()
        val now = System.currentTimeMillis()
        if (now - sent > 250) {
            sent = now
            publish()
        }
    }
    publish()
}
