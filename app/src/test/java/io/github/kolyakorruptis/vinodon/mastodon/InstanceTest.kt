package io.github.kolyakorruptis.vinodon.mastodon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstanceTest {
    @Test fun plainHost() = assertEquals("mastodon.social", normalizeInstance("mastodon.social"))
    @Test fun trimsAndLowercases() = assertEquals("mastodon.social", normalizeInstance("  Mastodon.Social "))
    @Test fun url() = assertEquals("chaos.social", normalizeInstance("https://chaos.social/"))
    @Test fun urlWithPath() = assertEquals("chaos.social", normalizeInstance("https://chaos.social/@someone"))
    @Test fun handle() = assertEquals("chaos.social", normalizeInstance("@someone@chaos.social"))
    @Test fun handleWithoutAt() = assertEquals("chaos.social", normalizeInstance("someone@chaos.social"))
    @Test fun port() = assertEquals("localhost.test:3000", normalizeInstance("localhost.test:3000"))
    @Test fun empty() = assertNull(normalizeInstance("  "))
    @Test fun noDot() = assertNull(normalizeInstance("mastodon"))
    @Test fun usernameOnly() = assertNull(normalizeInstance("@someone"))
    @Test fun spaces() = assertNull(normalizeInstance("mastodon social"))
}
