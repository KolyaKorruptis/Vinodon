package io.github.kolyakorruptis.vinodon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingLimitTest {
    @Test
    fun goesFromOneSecondToSevenMinutes() {
        assertEquals(1_000L, RecordingLimit.STOPS_MS.first())
        assertEquals(7 * 60_000L, RecordingLimit.STOPS_MS.last())
        assertEquals(RecordingLimit.STOPS_MS.sorted().distinct(), RecordingLimit.STOPS_MS)
        assertTrue(RecordingLimit.DEFAULT_MS in RecordingLimit.STOPS_MS)
    }

    @Test
    fun findsTheClosestStop() {
        RecordingLimit.STOPS_MS.forEachIndexed { i, ms -> assertEquals(i, RecordingLimit.indexOf(ms)) }
        assertEquals(RecordingLimit.STOPS_MS.lastIndex, RecordingLimit.indexOf(Long.MAX_VALUE / 2))
    }

    @Test
    fun labels() {
        assertEquals("7 s", RecordingLimit.label(7_000))
        assertEquals("1 min", RecordingLimit.label(60_000))
        assertEquals("1:30 min", RecordingLimit.label(90_000))
        assertEquals("3.2 / 7 s", RecordingLimit.progressLabel(3_290, 7_000))
        assertEquals("0:32 / 1:30", RecordingLimit.progressLabel(32_900, 90_000))
    }
}
