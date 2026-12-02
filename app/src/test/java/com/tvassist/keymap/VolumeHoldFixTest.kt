package com.tvassist.keymap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The volume hold fix's decisions (issue #6). */
class VolumeHoldFixTest {
    @Test fun `a real volume change starts the pause`() {
        assertTrue(volumeChangeStartsPause(prev = 6, value = 7))
        assertTrue(volumeChangeStartsPause(prev = 7, value = 6))
        assertTrue(volumeChangeStartsPause(prev = 0, value = 1))
    }

    @Test fun `the broadcast on key release that moved nothing does not`() {
        // Re-arming on it put a Guide press after the volume inside the window (VH21).
        assertFalse(volumeChangeStartsPause(prev = 7, value = 7))
        assertFalse(volumeChangeStartsPause(prev = 0, value = 0))
    }

    @Test fun `a broadcast without the previous value counts as a change`() {
        assertTrue(volumeChangeStartsPause(prev = -1, value = 7))
        assertTrue(volumeChangeStartsPause(prev = -1, value = -1))
    }

    @Test fun `the pause is held to 1 to 60 seconds`() {
        assertEquals(10_000L, volumePauseMs(10))
        assertEquals(5_000L, volumePauseMs(5))
        assertEquals(1_000L, volumePauseMs(0))
        assertEquals(1_000L, volumePauseMs(-3))
        assertEquals(60_000L, volumePauseMs(600))
    }
}
