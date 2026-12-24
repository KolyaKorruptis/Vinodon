package io.github.kolyakorruptis.vinodon.upload

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetTest {
    private val mastodon = 99L * 1024 * 1024

    @Test fun shortVideoGetsTheCap() =
        assertEquals(6_000_000, uploadVideoBitrate(15_000, mastodon, 128_000, 6_000_000))

    @Test fun fiveMinutesFitMastodonsLimit() {
        val rate = uploadVideoBitrate(300_000, mastodon, 128_000, 6_000_000)!!
        val bytes = (rate + 128_000) * 300.0 / 8
        assertTrue("rate $rate", rate in 2_400_000..2_700_000)
        assertTrue("bytes $bytes", bytes < mastodon)
    }

    @Test fun tooLongForASmallServer() =
        assertNull(uploadVideoBitrate(600_000, 15L * 1024 * 1024, 128_000, 6_000_000))
}
