package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScrollBarTest {

    private val eps = 0.001f

    @Test
    fun `content that fits has no thumb`() {
        assertNull(scrollThumb(track = 300f, viewport = 300, content = 300, value = 0, minLength = 20f))
        assertNull(scrollThumb(track = 300f, viewport = 300, content = 120, value = 0, minLength = 20f))
        assertNull(scrollThumb(track = 0f, viewport = 300, content = 600, value = 0, minLength = 20f))
    }

    @Test
    fun `the thumb is the visible share of the track`() {
        val thumb = scrollThumb(track = 300f, viewport = 150, content = 600, value = 0, minLength = 20f)!!
        assertEquals(75f, thumb.length, eps)
        assertEquals(0f, thumb.top, eps)
    }

    @Test
    fun `the thumb ends at the bottom`() {
        val thumb = scrollThumb(track = 300f, viewport = 150, content = 600, value = 450, minLength = 20f)!!
        assertEquals(75f, thumb.length, eps)
        assertEquals(225f, thumb.top, eps)
    }

    @Test
    fun `a short thumb keeps its minimum length without leaving the track`() {
        // One visible page of forty: the share is below the 24 px minimum.
        val thumb = scrollThumb(track = 300f, viewport = 50, content = 2000, value = 0, minLength = 24f)!!
        assertEquals(24f, thumb.length, eps)
        assertEquals(0f, thumb.top, eps)

        // A minimum longer than the track cannot be honoured.
        val tiny = scrollThumb(track = 10f, viewport = 1, content = 100, value = 50, minLength = 24f)!!
        assertEquals(10f, tiny.length, eps)
        assertEquals(0f, tiny.top, eps)
    }

    @Test
    fun `a value outside the range is clamped`() {
        val past = scrollThumb(track = 300f, viewport = 150, content = 600, value = 9999, minLength = 20f)!!
        assertEquals(225f, past.top, eps)
        val before = scrollThumb(track = 300f, viewport = 150, content = 600, value = -20, minLength = 20f)!!
        assertEquals(0f, before.top, eps)
    }

    @Test
    fun `a list with nothing to scroll has no thumb`() {
        assertNull(scrollThumbForItems(track = 300f, total = 5, visible = 5, first = 0, minLength = 24f))
        assertNull(scrollThumbForItems(track = 300f, total = 0, visible = 0, first = 0, minLength = 24f))
        assertNull(scrollThumbForItems(track = 300f, total = 10, visible = 0, first = 0, minLength = 24f))
    }

    @Test
    fun `the list thumb follows the visible share and the first item`() {
        val thumb = scrollThumbForItems(track = 300f, total = 40, visible = 10, first = 0, minLength = 24f)!!
        assertEquals(75f, thumb.length, eps)
        assertEquals(0f, thumb.top, eps)

        val scrolled = scrollThumbForItems(track = 300f, total = 40, visible = 10, first = 30, minLength = 24f)!!
        assertEquals(75f, scrolled.length, eps)
        assertEquals(225f, scrolled.top, eps)

        // Halfway through the entries is halfway down the track.
        val middle = scrollThumbForItems(track = 300f, total = 40, visible = 10, first = 15, minLength = 24f)!!
        assertEquals(112.5f, middle.top, eps)
    }

    @Test
    fun `the list thumb keeps its minimum and stops at the end`() {
        val thumb = scrollThumbForItems(track = 300f, total = 400, visible = 4, first = 396, minLength = 24f)!!
        assertEquals(24f, thumb.length, eps)
        assertEquals(276f, thumb.top, eps)
    }
}
