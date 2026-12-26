package io.github.kolyakorruptis.vinodon

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CacheCleanupTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun clearsOnlyLeftovers() {
        val now = 1_800_000_000_000L
        val hour = 60 * 60 * 1000L
        fun file(path: String, time: Long) = File(temp.root, path).apply {
            parentFile!!.mkdirs()
            writeText("x")
            setLastModified(time)
        }
        file("music/old.wav", now - hour)
        file("music/new.wav", now + hour)
        file("song-1", now - hour)
        file("song-2", now + hour)
        file("shared/old.mp4", now - 25 * hour)
        file("shared/recent.mp4", now - hour)
        file("upload.mp4", now - 48 * hour)

        cleanCache(temp.root, now)

        val left = temp.root.walk().filter { it.isFile }.map { it.relativeTo(temp.root).path }.toSet()
        assertEquals(setOf("music/new.wav", "song-2", "shared/recent.mp4", "upload.mp4"), left)
    }
}
