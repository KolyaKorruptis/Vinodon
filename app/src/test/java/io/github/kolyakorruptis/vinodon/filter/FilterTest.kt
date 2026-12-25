package io.github.kolyakorruptis.vinodon.filter

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class FilterTest {
    @Test
    fun snippetsRememberTheirFilter() {
        for (filter in Filter.entries) assertEquals(filter, Filter.of(File(filter.snippetName(1798205474231))))
    }

    @Test
    fun snippetsFromBeforeTheFiltersHaveNone() =
        assertEquals(Filter.NONE, Filter.of(File("snippet-1798205474231.mp4")))

    @Test
    fun unknownFiltersCountAsNone() =
        assertEquals(Filter.NONE, Filter.of(File("snippet-1798205474231-hologram.mp4")))

    @Test
    fun idsAreUniqueAndSafeInFileNames() {
        assertEquals(Filter.entries.size, Filter.entries.map { it.id }.toSet().size)
        for (filter in Filter.entries) assertEquals(true, Regex("[a-z0-9]*").matches(filter.id))
    }

    @Test
    fun snippetsSortByTimeWhateverTheirFilter() {
        val names = listOf(Filter.FISH_EYE.snippetName(1798205474231), Filter.NONE.snippetName(1798205474232),
            Filter.BLACK_AND_WHITE.snippetName(1798205474233))
        assertEquals(names, names.sorted())
    }

    @Test
    fun squareIsTheMiddleOfTheFrame() {
        assertArrayEquals(floatArrayOf(0.75f, 1f), squareScale(1440, 1080), 1e-6f)
        assertArrayEquals(floatArrayOf(1f, 0.75f), squareScale(1080, 1440), 1e-6f)
    }
}
