package io.github.kolyakorruptis.vinodon.filter

import io.github.kolyakorruptis.vinodon.Config
import io.github.kolyakorruptis.vinodon.session.Snippet
import io.github.kolyakorruptis.vinodon.stitch.picturesFrom
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class FilterTest {
    private fun reread(vararg filters: Filter) = Filter.of(File(Filter.snippetName(1798205474231, filters.toList())))

    @Test
    fun snippetsRememberTheirFiltersInOrder() {
        for (filter in Filter.entries) assertEquals(listOf(filter), reread(filter))
        assertEquals(listOf(Filter.VHS_GLITCH, Filter.MIRROR), reread(Filter.VHS_GLITCH, Filter.MIRROR))
        assertEquals(listOf(Filter.MIRROR, Filter.VHS_GLITCH), reread(Filter.MIRROR, Filter.VHS_GLITCH))
    }

    @Test
    fun snippetsWithoutFilter() = assertEquals(emptyList<Filter>(), Filter.of(File("snippet-1798205474231.mp4")))

    @Test
    fun snippetsRememberWhenTheyStarted() {
        val name = Filter.withStart(Filter.snippetName(1798205474231, listOf(Filter.TV_WALL, Filter.CUT_UP)), 1_234_567)
        assertEquals("snippet-1798205474231-tvwall-cutup-t34567.mp4", name)
        assertEquals(34_567L, Filter.startOf(File(name)))
        assertEquals(listOf(Filter.TV_WALL, Filter.CUT_UP), Filter.of(File(name)))
        // The preview's clock and the snippet's agree, also across the 10 minutes.
        assertEquals(Filter.clock(1_234_567 + 1000), Filter.clock(Filter.startOf(File(name))!! + 1000), 0f)
        assertEquals(Filter.clock(1_199_500 + 1000), Filter.clock(1_199_500 % 600_000 + 1000), 0f)
        assertEquals(null, Filter.startOf(File("snippet-1798205474231-tvwall.mp4")))
    }

    @Test
    fun snippetsRememberTheirSpeed() {
        val name = Filter.withStart(Filter.snippetName(1798205474231, listOf(Filter.PIXEL), speed = 4.0), 5_000)
        assertEquals("snippet-1798205474231-pixel-x4-t5000.mp4", name)
        assertEquals(4.0, Filter.speedOf(File(name)), 0.0)
        assertEquals(5_000L, Filter.startOf(File(name)))
        assertEquals(listOf(Filter.PIXEL), Filter.of(File(name)))
        assertEquals(1.0, Filter.speedOf(File(Filter.snippetName(1798205474231, Filter.entries))), 0.0)
        // The length that counts is the one in the video.
        assertEquals(2_000L, Snippet(File(name), 8_000).durationMs)
        assertEquals(8_000L, Snippet(File("snippet-1798205474231.mp4"), 8_000).durationMs)
    }

    @Test
    fun picturesInARowBelongTogether() {
        val name = Filter.pictureName("snippet-1798205474231-pixel-x3-t5000.mp4")
        assertEquals("snippet-1798205474231-pixel-t5000.jpg", name)
        assertEquals(1.0, Filter.speedOf(File(name)), 0.0)
        fun snippet(name: String) = Snippet(File(name), 100)
        val snippets = listOf("1-pixel-t5000.jpg", "2-pixel-t9000.jpg", "3-pixel-t500.jpg", "4-t700.jpg", "5-pixel-t800.mp4", "6-pixel-t900.jpg")
            .map { snippet("snippet-$it") }
        assertEquals(listOf(3, 2, 1, 1, 0, 1), snippets.indices.map { picturesFrom(snippets, it).size })
    }

    @Test
    fun unknownFiltersAreLeftOut() {
        assertEquals(emptyList<Filter>(), Filter.of(File("snippet-1798205474231-hologram.mp4")))
        assertEquals(listOf(Filter.PIXEL), Filter.of(File("snippet-1798205474231-hologram-pixel.mp4")))
    }

    @Test
    fun tapsKeepTheLatestTwo() {
        val one = Filter.afterTap(emptyList(), Filter.PIXEL)
        assertEquals(listOf(Filter.PIXEL), one)
        val two = Filter.afterTap(one, Filter.MIRROR)
        assertEquals(listOf(Filter.PIXEL, Filter.MIRROR), two)
        assertEquals(listOf(Filter.MIRROR, Filter.SUNBURN), Filter.afterTap(two, Filter.SUNBURN))
        assertEquals(listOf(Filter.MIRROR), Filter.afterTap(two, Filter.PIXEL))
    }

    @Test
    fun idsAreUniqueAndSafeInFileNames() {
        assertEquals(Filter.entries.size, Filter.entries.map { it.id }.toSet().size)
        for (filter in Filter.entries) assertEquals(true, Regex("[a-z0-9]+").matches(filter.id))
    }

    @Test
    fun snippetsSortByTimeWhateverTheirFilters() {
        val names = listOf(
            Filter.snippetName(1798205474231, listOf(Filter.FISH_EYE, Filter.PIXEL)),
            Filter.snippetName(1798205474232, emptyList()),
            Filter.snippetName(1798205474233, listOf(Filter.BLACK_AND_WHITE)),
        )
        assertEquals(names, names.sorted())
    }

    @Test
    fun squareIsTheMiddleOfTheFrame() {
        assertArrayEquals(floatArrayOf(0.75f, 1f), squareScale(1440, 1080), 1e-6f)
        assertArrayEquals(floatArrayOf(1f, 0.75f), squareScale(1080, 1440), 1e-6f)
    }

    @Test
    fun fastForwardGetsFasterWithEachTapAndThenOff() {
        assertEquals(listOf(2.0, 3.0, 4.0, 1.0, 2.0), generateSequence(1.0) { Config.speedAfterTap(it, Config.FAST_FORWARD) }.drop(1).take(5).toList())
        // From Fast Forward straight to Slow Motion, and off again.
        assertEquals(0.5, Config.speedAfterTap(3.0, listOf(0.5)), 0.0)
        assertEquals(1.0, Config.speedAfterTap(0.5, listOf(0.5)), 0.0)
    }

    @Test
    fun slowMotionIsInTheNameAndDoublesTheLength() {
        val name = Filter.withStart(Filter.snippetName(1798205474231, listOf(Filter.PIXEL), speed = 0.5), 5_000)
        assertEquals("snippet-1798205474231-pixel-s2-t5000.mp4", name)
        assertEquals(4_000L, Snippet(File(name), 2_000).durationMs)
        assertEquals(listOf(Filter.PIXEL), Filter.of(File(name)))
        assertEquals("snippet-1798205474231-pixel-t5000.jpg", Filter.pictureName(name))
    }
}
