package io.github.kolyakorruptis.vinodon.stitch

import org.junit.Assert.assertEquals
import org.junit.Test

class StaticEndTest {
    private fun frames(count: Int, start: Long = 0) = List(count) { start + it * 33_333L }

    private fun covered(times: List<Long>) =
        staticAfterUs(times.first(), times)!!.let { after -> times.count { it - times.first() >= after } }

    @Test
    fun lastsAQuarterOfASecond() {
        assertEquals(7, covered(frames(60)))
        assertEquals(7, covered(frames(60, start = 20_000)))
    }

    @Test
    fun takesAtMostAQuarterOfAShortSnippet() = assertEquals(5, covered(frames(20)))

    @Test
    fun theOrderOfTheFramesDoesNotMatter() =
        assertEquals(staticAfterUs(0, frames(60)), staticAfterUs(0, frames(60).reversed()))

    @Test
    fun veryShortSnippetsHaveNone() {
        assertEquals(null, staticAfterUs(0, frames(10)))
        assertEquals(null, staticAfterUs(0, emptyList()))
    }
}
