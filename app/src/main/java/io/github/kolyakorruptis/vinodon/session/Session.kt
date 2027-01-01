package io.github.kolyakorruptis.vinodon.session

import android.media.MediaMetadataRetriever
import android.util.Log
import io.github.kolyakorruptis.vinodon.filter.Filter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class Snippet(val file: File, val recordedMs: Long) {
    val speed: Int = Filter.speedOf(file)

    /** How long it is in the video. */
    val durationMs: Long get() = recordedMs / speed
    val filters: List<Filter> get() = Filter.of(file)
    val startMs: Long? get() = Filter.startOf(file)
}

/**
 * The unfinished recording: one MP4 per press of the record button, in [dir].
 *
 * The folder is the whole state. File names are creation timestamps, so sorting by name gives
 * the recording order; they also name the snippet's filters, where
 * those were in their movement, and its speed. Each MP4 carries its own duration and
 * rotation. A file the app was killed in the middle of writing has no readable duration and is
 * dropped on the next start.
 */
class Session(private val dir: File) {

    private val _snippets = MutableStateFlow(load())
    val snippets: StateFlow<List<Snippet>> = _snippets.asStateFlow()

    /** Length of the video so far. */
    val totalMs: Long get() = _snippets.value.sumOf { it.durationMs }

    fun newSnippetFile(filters: List<Filter>, speed: Int): File {
        dir.mkdirs()
        return File(dir, Filter.snippetName(System.currentTimeMillis(), filters, speed))
    }

    /**
     * Adds a finished recording, or deletes it if it holds no usable video. [startMs] is when its
     * first frame was taken (elapsedRealtime), if known.
     */
    fun add(file: File, startMs: Long?) {
        val duration = readDurationMs(file)
        if (duration <= 0) {
            file.delete()
            return
        }
        val named = startMs?.let { File(dir, Filter.withStart(file.name, it)) }?.takeIf { file.renameTo(it) } ?: file
        _snippets.value = _snippets.value + Snippet(named, duration)
    }

    fun undo() {
        val last = _snippets.value.lastOrNull() ?: return
        last.file.delete()
        _snippets.value = _snippets.value.dropLast(1)
    }

    /** Deletes the given snippets (once they are safely stitched into a video). */
    fun remove(files: List<File>) {
        files.forEach { it.delete() }
        _snippets.value = _snippets.value.filterNot { it.file in files }
    }

    private fun load(): List<Snippet> {
        val files = dir.listFiles { f -> f.name.endsWith(".mp4") }?.sortedBy { it.name } ?: return emptyList()
        return files.mapNotNull { file ->
            val duration = readDurationMs(file)
            if (duration > 0) {
                Snippet(file, duration)
            } else {
                Log.i(TAG, "Dropping unreadable snippet ${file.name}")
                file.delete()
                null
            }
        }
    }

    private fun readDurationMs(file: File): Long {
        if (!file.exists() || file.length() == 0L) return 0
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        } catch (e: RuntimeException) {
            0
        } finally {
            retriever.release()
        }
    }

    private companion object {
        const val TAG = "Session"
    }
}
