package io.github.kolyakorruptis.vinodon.upload

import android.content.Context
import io.github.kolyakorruptis.vinodon.SHARED_COPY_KEEP_MS
import io.github.kolyakorruptis.vinodon.library.Sound
import io.github.kolyakorruptis.vinodon.library.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * The version of a video that other apps get: without a sound track when it is muted, otherwise
 * with its own sound or its music at an even volume, like in a post. Copies stay in the cache for a day, because the other app may
 * read them well after the share sheet has closed.
 */
object ShareCopy {
    suspend fun create(context: Context, item: VideoItem): File {
        val copy = file(context, item, item.sound)
        val ready = withContext(Dispatchers.IO) {
            val dir = folder(context)
            dir.mkdirs()
            val oldest = System.currentTimeMillis() - SHARED_COPY_KEEP_MS
            dir.listFiles()?.filter { it != copy && it.lastModified() < oldest }?.forEach { it.delete() }
            // Counts as new again, so it isn't cleared while the other app reads it.
            copy.exists() && copy.setLastModified(System.currentTimeMillis())
        }
        if (ready) return copy

        val part = File(copy.path + ".part")
        try {
            renderUpload(context, item, part, videoBitrate = null) {}
            if (!part.renameTo(copy)) throw IOException("Couldn't save ${copy.name}")
        } finally {
            part.delete()
        }
        return copy
    }

    /** Removes the copies of a video that is being deleted or gets other music. */
    fun delete(context: Context, item: VideoItem) {
        Sound.entries.forEach { file(context, item, it).delete() }
    }

    private fun folder(context: Context) = File(context.cacheDir, "shared")

    private fun file(context: Context, item: VideoItem, sound: Sound): File {
        val suffix = when (sound) {
            Sound.MUTED -> "-muted"
            Sound.ORIGINAL -> ""
            Sound.MUSIC -> "-music"
        }
        return File(folder(context), "Vinodon-${item.id}$suffix.mp4")
    }
}
