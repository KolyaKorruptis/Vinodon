package io.github.kolyakorruptis.vinodon.mastodon

import org.junit.Assert.assertEquals
import org.junit.Test

class OpenPostTest {
    private val post = "https://example.social/@me/123"

    @Test
    fun publicPostsOpenDirectly() = assertEquals(post, browserUrl(post, needsLogin = false))

    @Test
    fun otherPostsAskForTheLoginFirst() = assertEquals(
        "https://example.social/authorize_interaction?uri=https%3A%2F%2Fexample.social%2F%40me%2F123",
        browserUrl(post, needsLogin = true),
    )
}
