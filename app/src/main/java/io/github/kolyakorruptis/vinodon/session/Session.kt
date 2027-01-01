package io.github.kolyakorruptis.vinodon.session

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Log
import io.github.kolyakorruptis.vinodon.Config
import io.github.kolyakorruptis.vinodon.filter.Filter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

class Snippet(val file: File, val recordedMs: Long) {
    /** Taken with a tap: a single picture instead of a video. */
    val isPicture: Boolean = file.extension == "jpg"
    val speed: Double = Filter.speedOf(file)

    /** How long it is in the video. */
    val durationMs: Long get() = (recordedMs / speed).toLong()
    val filters: List<Filter> get() = Filter.of(file)
    val startMs: Long? get() = Filter.startOf(file)
}

/**
 * The unfinished recording: one MP4 per press of the record button and one JPEG per tap, in [dir].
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

    fun newSnippetFile(filters: List<Filter>, speed: Double): File {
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
        show(Snippet(named, duration))
    }

    /** Like [add], but keeps only the recording's first picture. */
    suspend fun addPicture(file: File, startMs: Long?) {
        val name = if (startMs == null) file.name else Filter.withStart(file.name, startMs)
        val picture = File(dir, Filter.pictureName(name))
        val saved = withContext(Dispatchers.IO) { savePicture(file, picture).also { file.delete() } }
        if (saved) show(Snippet(picture, Config.PICTURE_MS))
    }

    /** The upright first frame of [video], as a JPEG. */
    private fun savePicture(video: File, picture: File): Boolean {
        val part = File(picture.path + ".part")
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(video.absolutePath)
            val frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return false
            part.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            frame.recycle()
            part.renameTo(picture)
        } catch (e: Exception) {
            Log.w(TAG, "No picture in ${video.name}", e)
            false
        } finally {
            retriever.release()
            part.delete()
        }
    }

    private fun show(snippet: Snippet) {
        _snippets.value = (_snippets.value + snippet).sortedBy { it.file.name }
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
        dir.listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
        val files = dir.listFiles { f -> f.extension == "mp4" || f.extension == "jpg" }?.sortedBy { it.name } ?: return emptyList()
        return files.mapNotNull { file ->
            if (file.extension == "jpg") return@mapNotNull Snippet(file, Config.PICTURE_MS)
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
