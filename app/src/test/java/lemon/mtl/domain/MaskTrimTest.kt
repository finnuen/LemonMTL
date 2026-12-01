package lemon.mtl.domain

import lemon.mtl.model.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskTrimTest {

    private val width = 40
    private val height = 20

    /** A mask over two boxes, as detection would leave it. */
    private fun mask(): BooleanArray {
        val bits = BooleanArray(width * height)
        for (y in 4 until 12) for (x in 4 until 14) bits[y * width + x] = true
        for (y in 4 until 12) for (x in 24 until 34) bits[y * width + x] = true
        return bits
    }

    @Test
    fun `a deleted box's lettering is dropped from the mask`() {
        val bits = mask()
        // Only the left box still exists, which is the reported case: ten boxes,
        // two deleted, and the fill used to repaint all ten.
        val dropped = MaskTrim.keepInside(bits, width, height, listOf(Box(4f, 4f, 14f, 12f)), pad = 0)

        assertTrue("the left box is kept", bits[5 * width + 5])
        assertFalse("the deleted box is dropped", bits[5 * width + 25])
        assertEquals("every cell of the right box", 8 * 10, dropped)
    }

    @Test
    fun `the pad keeps the mask's own edge`() {
        // The real mask is dilated past its box, so the pad has to keep that rim
        // rather than clip the anti-aliased edge of the lettering.
        val bits = BooleanArray(width * height)
        for (y in 4 until 12) for (x in 4 until 20) bits[y * width + x] = true
        MaskTrim.keepInside(bits, width, height, listOf(Box(4f, 4f, 14f, 12f)), pad = 3)

        assertTrue("two pixels beyond the box survive the dilation", bits[5 * width + 16])
        assertFalse("past the pad it does not", bits[5 * width + 18])
    }

    @Test
    fun `no boxes drops everything, so deleting them all leaves the page alone`() {
        val bits = mask()
        val before = bits.count { it }
        val dropped = MaskTrim.keepInside(bits, width, height, emptyList(), pad = 4)
        assertEquals(before, dropped)
        assertTrue(bits.none { it })
    }

    @Test
    fun `a cell no box covers is never claimed`() {
        val bits = mask()
        MaskTrim.keepInside(bits, width, height, listOf(Box(4f, 4f, 14f, 12f)), pad = 0)
        assertFalse(bits[0])
        assertFalse(bits[19 * width + 39])
    }
}
