package io.github.kolyakorruptis.vinodon.mastodon

import org.junit.Assert.assertEquals
import org.junit.Test

class OpenPostTest {
    private val post = "https://example.social/@me/123"

    @Test
    fun publicPostsOpenDirectly() = assertEquals(post, browserUrl(post, needsLogin = false))

    @Test
    fun otherPostsOpenInTheWebApp() =
        assertEquals("https://example.social/statuses/123", browserUrl(post, needsLogin = true))

    @Test
    fun unknownLinksStayAsTheyAre() {
        val other = "https://example.social/notice/AbC123"
        assertEquals(other, browserUrl(other, needsLogin = true))
    }
}
