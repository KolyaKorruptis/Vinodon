package io.github.kolyakorruptis.vinodon

import java.io.File

/** Shared copies stay this long, because the other app may still be reading them. */
const val SHARED_COPY_KEEP_MS = 24 * 60 * 60 * 1000L

/**
 * Clears what earlier runs of the app left in [cacheDir]: music cuts, songs that were picked but
 * not used, and shared copies older than a day. Files newer than [startedAt] belong to this run.
 */
fun cleanCache(cacheDir: File, startedAt: Long) {
    fun clear(files: Array<File>?, before: Long) = files?.filter { it.lastModified() < before }?.forEach { it.delete() }
    clear(File(cacheDir, "music").listFiles(), startedAt)
    clear(cacheDir.listFiles { f -> f.isFile && f.name.startsWith("song-") }, startedAt)
    clear(File(cacheDir, "shared").listFiles(), startedAt - SHARED_COPY_KEEP_MS)
}
