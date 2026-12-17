package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DurationFormatTest {

    @Test
    fun `zero units are left out`() {
        assertEquals("3 minutes", formatDuration(180_000))
        assertEquals("1 hour 2 minutes 5 seconds", formatDuration(3_725_000))
        assertEquals("5 seconds", formatDuration(5_000))
    }

    @Test
    fun `comma form joins the units`() {
        assertEquals("1 hour, 2 minutes, 5 seconds", formatDuration(3_725_000, comma = true))
    }

    @Test
    fun `zero duration still shows a unit`() {
        assertEquals("0 seconds", formatDuration(0))
    }

    @Test
    fun `round up is used for an ETA`() {
        assertEquals("1 second", formatDuration(1, roundUpSeconds = true))
        assertEquals("2 seconds", formatDuration(1_001, roundUpSeconds = true))
    }

    @Test
    fun `clock form pads the minutes and seconds`() {
        assertEquals("1:02:05", formatHms(3_725_000))
        assertEquals("0:00:07", formatHms(7_000))
    }

    @Test
    fun `remaining time needs meaningful progress`() {
        assertNull(estimateRemainingMs(0, 0.5f))
        assertNull(estimateRemainingMs(10_000, 0f))
        assertNull(estimateRemainingMs(10_000, 1f))
        assertEquals(10_000L, estimateRemainingMs(10_000, 0.5f))
        assertEquals(30_000L, estimateRemainingMs(10_000, 0.25f))
    }
}
