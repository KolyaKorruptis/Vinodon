package io.github.kolyakorruptis.vinodon.library

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** A finished, stitched video: a folder holding video.mp4 and thumb.jpg. */
class VideoItem(val dir: File, val durationMs: Long) {
    val id: String get() = dir.name
    val video: File get() = File(dir, VIDEO)
    val thumbnail: File get() = File(dir, THUMB)
    /** Folder names are creation timestamps. */
    val createdAt: Long get() = id.toLongOrNull() ?: dir.lastModified()

    companion object {
        const val VIDEO = "video.mp4"
        const val THUMB = "thumb.jpg"
    }
}

/** All finished videos, newest first. A folder without video.mp4 is an aborted stitch. */
class VideoLibrary(private val root: File) {

    private val _videos = MutableStateFlow(load())
    val videos: StateFlow<List<VideoItem>> = _videos.asStateFlow()

    fun find(id: String): VideoItem? = _videos.value.firstOrNull { it.id == id }

    /** A fresh folder for a new video; [add] it once the video is written. */
    fun newFolder(): File = File(root, System.currentTimeMillis().toString()).also { it.mkdirs() }

    fun add(dir: File): VideoItem? {
        val item = read(dir) ?: return null
        writeThumbnail(item)
        _videos.value = (listOf(item) + _videos.value).sortedByDescending { it.createdAt }
        return item
    }

    fun delete(item: VideoItem) {
        item.dir.deleteRecursively()
        _videos.value = _videos.value.filterNot { it.id == item.id }
    }

    private fun load(): List<VideoItem> {
        val dirs = root.listFiles { f -> f.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            read(dir) ?: run { dir.deleteRecursively(); null }
        }.sortedByDescending { it.createdAt }
    }

    private fun read(dir: File): VideoItem? {
        val video = File(dir, VideoItem.VIDEO)
        if (!video.exists()) return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(video.absolutePath)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            if (ms > 0) VideoItem(dir, ms) else null
        } catch (e: RuntimeException) {
            null
        } finally {
            retriever.release()
        }
    }

    private fun writeThumbnail(item: VideoItem) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(item.video.absolutePath)
            val atUs = minOf(1_000_000L, item.durationMs * 500L) // 1 s in, or the middle of short videos
            val frame = retriever.getScaledFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, THUMB_SIZE, THUMB_SIZE)
                ?: return
            item.thumbnail.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            frame.recycle()
        } catch (e: RuntimeException) {
            // No thumbnail; the grid shows a placeholder.
        } finally {
            retriever.release()
        }
    }

    private companion object {
        const val THUMB_SIZE = 360
    }
}
