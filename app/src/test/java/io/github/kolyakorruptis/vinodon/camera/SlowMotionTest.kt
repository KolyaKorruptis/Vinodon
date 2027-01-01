package io.github.kolyakorruptis.vinodon.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SlowMotionTest {
    @Test
    fun usesTheRateClosestToTheUsualOne() {
        assertEquals(60, slowMotionFps(listOf(15, 24, 30, 50, 60), 2))
        assertEquals(120, slowMotionFps(listOf(30, 60, 120), 4))
    }

    @Test
    fun aLittleSlowerIsFineToo() {
        assertEquals(50, slowMotionFps(listOf(25, 50), 2))
        assertEquals(50, slowMotionFps(listOf(30, 50), 2))
        assertEquals(100, slowMotionFps(listOf(25, 50, 100), 4))
    }

    @Test
    fun notOfferedIfItWouldBeChoppy() {
        assertNull(slowMotionFps(listOf(15, 24, 30), 2))
        assertNull(slowMotionFps(listOf(30, 60), 4))
    }
}
