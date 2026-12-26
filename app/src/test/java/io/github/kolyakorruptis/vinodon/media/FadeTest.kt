package io.github.kolyakorruptis.vinodon.media

import org.junit.Assert.assertEquals
import org.junit.Test

class FadeTest {
    @Test
    fun fadesAtBothEnds() {
        assertEquals(0f, fadeVolume(0.0, 7000), 0f)
        assertEquals(0.5f, fadeVolume(75.0, 7000), 1e-6f)
        assertEquals(1f, fadeVolume(150.0, 7000), 0f)
        assertEquals(1f, fadeVolume(6850.0, 7000), 0f)
        assertEquals(0.5f, fadeVolume(6925.0, 7000), 1e-6f)
        assertEquals(0f, fadeVolume(7000.0, 7000), 0f)
    }

    @Test
    fun staysSilentOutsideTheClip() {
        assertEquals(0f, fadeVolume(-10.0, 7000), 0f)
        assertEquals(0f, fadeVolume(7100.0, 7000), 0f)
        assertEquals(0f, fadeVolume(0.0, 0), 0f)
    }

    @Test
    fun veryShortClipsFadeToTheMiddle() {
        assertEquals(1f, fadeVolume(100.0, 200), 0f)
        assertEquals(0.5f, fadeVolume(50.0, 200), 1e-6f)
    }
}
