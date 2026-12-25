package io.github.kolyakorruptis.vinodon.upload

import android.content.Context
import io.github.kolyakorruptis.vinodon.library.VideoItem
import io.github.kolyakorruptis.vinodon.media.AudioAnalysis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * The version of a video that other apps get: without a sound track when it is muted, otherwise
 * at an even volume like in a post. Copies stay in the cache for a day, because the other app may
 * read them well after the share sheet has closed.
 */
object ShareCopy {
    private const val KEEP_MS = 24 * 60 * 60 * 1000L

    suspend fun create(context: Context, item: VideoItem): File {
        val copy = file(context, item, item.muted)
        val ready = withContext(Dispatchers.IO) {
            val dir = folder(context)
            dir.mkdirs()
            val oldest = System.currentTimeMillis() - KEEP_MS
            dir.listFiles()?.filter { it != copy && it.lastModified() < oldest }?.forEach { it.delete() }
            // Counts as new again, so it isn't cleared while the other app reads it.
            copy.exists() && copy.setLastModified(System.currentTimeMillis())
        }
        if (ready) return copy

        val part = File(copy.path + ".part")
        try {
            val gain = if (item.muted) 1f else withContext(Dispatchers.IO) { AudioAnalysis.levellingGain(item.video) }
            renderUpload(context, item.video, part, item.muted, gain, videoBitrate = null) {}
            if (!part.renameTo(copy)) throw IOException("Couldn't save ${copy.name}")
        } finally {
            part.delete()
        }
        return copy
    }

    /** Removes the copies of a video that is being deleted. */
    fun delete(context: Context, item: VideoItem) {
        file(context, item, muted = true).delete()
        file(context, item, muted = false).delete()
    }

    private fun folder(context: Context) = File(context.cacheDir, "shared")

    private fun file(context: Context, item: VideoItem, muted: Boolean) =
        File(folder(context), "Vinodon-${item.id}${if (muted) "-muted" else ""}.mp4")
}
