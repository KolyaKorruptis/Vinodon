package io.github.kolyakorruptis.vinodon.mastodon

import org.junit.Assert.assertEquals
import org.junit.Test

class ProcessingFailedTest {
    @Test
    fun keepsTheServersWordingAsDetail() {
        val e = processingFailed("example.social", 422, "Error processing thumbnail for uploaded media")
        assertEquals("The server couldn't process this video.", e.message)
        assertEquals(
            "example.social answered: \"Error processing thumbnail for uploaded media\" (HTTP 422)",
            e.detail,
        )
    }

    @Test
    fun worksWithoutAServerMessage() {
        assertEquals("example.social answered: HTTP 422", processingFailed("example.social", 422, "").detail)
        assertEquals("example.social answered: HTTP 422", processingFailed("example.social", 422, null).detail)
    }
}
