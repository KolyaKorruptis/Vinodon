package io.github.kolyakorruptis.vinodon.library

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import io.github.kolyakorruptis.vinodon.media.MusicClip
import io.github.kolyakorruptis.vinodon.media.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File

/** What a video is played, shared and posted with. video.mp4 itself always keeps its own sound. */
enum class Sound { MUTED, ORIGINAL, MUSIC }

/** The song chosen for a video, starting at [startMs]; its file is in the video's folder. */
data class Music(val title: String, val durationMs: Long, val startMs: Long)

/**
 * A finished, stitched video: a folder holding video.mp4, thumb.jpg, sound.json once the sound was
 * chosen, the music file if there is one, and post.json once posted.
 */
data class VideoItem(
    val dir: File,
    val durationMs: Long,
    val postUrl: String? = null,
    /** The post isn't public, so its web page only shows when logged in. */
    val postNeedsLogin: Boolean = false,
    val sound: Sound = Sound.MUTED,
    /** Kept while another sound is chosen, so it can be switched back on. */
    val music: Music? = null,
) {
    val id: String get() = dir.name
    val video: File get() = File(dir, VIDEO)
    val thumbnail: File get() = File(dir, THUMB)
    val musicFile: File get() = File(dir, MUSIC)
    val song: Song? get() = music?.let { Song(musicFile, it.title, it.durationMs) }
    /** The part of the song that plays with the video. */
    val musicClip: MusicClip?
        get() = music?.let { MusicClip(musicFile, it.startMs, minOf(durationMs, it.durationMs - it.startMs), durationMs) }
    /** Folder names are creation timestamps. */
    val createdAt: Long get() = id.toLongOrNull() ?: dir.lastModified()

    companion object {
        const val VIDEO = "video.mp4"
        const val THUMB = "thumb.jpg"
        const val POST = "post.json"
        const val SOUND = "sound.json"
        const val MUSIC = "music"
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

    /** Remembers where the video was posted (the latest post if posted more than once). */
    fun markPosted(item: VideoItem, url: String, needsLogin: Boolean) {
        File(item.dir, VideoItem.POST).writeText(
            JSONObject().put("url", url).put("needsLogin", needsLogin).put("postedAt", System.currentTimeMillis()).toString()
        )
        update(item.id) { it.copy(postUrl = url, postNeedsLogin = needsLogin) }
    }

    fun setSound(item: VideoItem, sound: Sound) = saveSound(item, sound, item.music)

    /** Moves [song] to the video, unless it is there already, and switches to it; false if that fails. */
    fun setMusic(item: VideoItem, song: Song, startMs: Long): Boolean {
        if (song.file != item.musicFile && !song.file.renameTo(item.musicFile)) return false
        saveSound(item, Sound.MUSIC, Music(song.title, song.durationMs, startMs))
        return true
    }

    private fun saveSound(item: VideoItem, sound: Sound, music: Music?) {
        val json = JSONObject().put("sound", sound.name)
        if (music != null) {
            json.put("music", JSONObject()
                .put("title", music.title).put("durationMs", music.durationMs).put("startMs", music.startMs))
        }
        File(item.dir, VideoItem.SOUND).writeText(json.toString())
        update(item.id) { it.copy(sound = sound, music = music) }
    }

    /** Changes the current entry, which may be newer than the one a caller holds. */
    private fun update(id: String, change: (VideoItem) -> VideoItem) {
        _videos.value = _videos.value.map { if (it.id == id) change(it) else it }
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
            if (ms <= 0) return null
            val post = readJson(File(dir, VideoItem.POST))
            val sound = readJson(File(dir, VideoItem.SOUND))
            val music = sound?.optJSONObject("music")
                ?.takeIf { File(dir, VideoItem.MUSIC).exists() }
                ?.let { Music(it.optString("title"), it.optLong("durationMs"), it.optLong("startMs")) }
            VideoItem(
                dir, ms, post?.optString("url")?.ifEmpty { null }, post?.optBoolean("needsLogin") == true,
                sound = Sound.entries.find { it.name == sound?.optString("sound") && (it != Sound.MUSIC || music != null) }
                    ?: Sound.MUTED,
                music = music,
            )
        } catch (e: RuntimeException) {
            null
        } finally {
            retriever.release()
        }
    }

    private fun readJson(file: File): JSONObject? = try {
        file.takeIf { it.exists() }?.let { JSONObject(it.readText()) }
    } catch (e: Exception) {
        null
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
