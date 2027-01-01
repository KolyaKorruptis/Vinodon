package io.github.kolyakorruptis.vinodon.filter

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenToFrameTest {

    /** Where a point on the screen (from the bottom left) is in the frame (pixels from the top left). */
    private fun FloatArray.at(x: Float, y: Float, width: Int, height: Int) =
        Pair(Math.round((this[0] * x + this[4] * y + this[12]) * width), Math.round((this[1] * x + this[5] * y + this[13]) * height))

    @Test
    fun uprightFrame() {
        val m = screenToFrame(1080, 1440, 0, 0, 1080, 1440, 0, false)
        assertEquals(Pair(0, 180), m.at(0f, 1f, 1080, 1440)) // Top left.
        assertEquals(Pair(1080, 1260), m.at(1f, 0f, 1080, 1440))
    }

    @Test
    fun backCameraLiesOnItsSide() {
        // Turned clockwise by 90 degrees, the frame's bottom left becomes the top left.
        val m = screenToFrame(1440, 1080, 0, 0, 1440, 1080, 90, false)
        assertEquals(Pair(180, 1080), m.at(0f, 1f, 1440, 1080))
        assertEquals(Pair(180, 0), m.at(1f, 1f, 1440, 1080))
    }

    @Test
    fun mirroredAfterTurning() {
        val plain = screenToFrame(1440, 1080, 0, 0, 1440, 1080, 270, false)
        val mirrored = screenToFrame(1440, 1080, 0, 0, 1440, 1080, 270, true)
        assertEquals(Pair(1260, 0), plain.at(0f, 1f, 1440, 1080)) // The frame's top right.
        assertEquals(plain.at(0f, 1f, 1440, 1080), mirrored.at(1f, 1f, 1440, 1080))
        assertEquals(plain.at(1f, 0f, 1440, 1080), mirrored.at(0f, 0f, 1440, 1080))
    }

    @Test
    fun onlyTheCropRectangle() {
        val m = screenToFrame(1000, 1000, 100, 200, 500, 800, 180, false)
        assertEquals(Pair(500, 700), m.at(0f, 1f, 1000, 1000))
        assertEquals(Pair(100, 300), m.at(1f, 0f, 1000, 1000))
    }
}
