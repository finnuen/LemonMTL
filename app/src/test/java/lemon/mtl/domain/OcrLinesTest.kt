package lemon.mtl.domain

import lemon.mtl.model.Box
import org.junit.Assert.assertEquals
import org.junit.Test

class OcrLinesTest {

    private fun box(l: Float, t: Float, r: Float, b: Float) = Box(l, t, r, b)

    @Test
    fun `a line centred in the block belongs to it`() {
        val block = box(0f, 0f, 100f, 100f)
        val line = box(10f, 10f, 40f, 20f)
        assertEquals(listOf(line), OcrLines.inside(block, listOf(line)))
    }

    @Test
    fun `a line that only touches the block does not`() {
        val block = box(0f, 0f, 100f, 100f)
        val line = box(90f, 10f, 200f, 20f)
        assertEquals(emptyList<Box>(), OcrLines.inside(block, listOf(line)))
    }

    @Test
    fun `a line straddling the edge but mostly inside belongs to it`() {
        val block = box(0f, 0f, 100f, 100f)
        val line = box(-2f, 10f, 90f, 20f)
        assertEquals(listOf(line), OcrLines.inside(block, listOf(line)))
    }

    @Test
    fun `rows read top to bottom and left to right`() {
        val topLeft = box(0f, 0f, 40f, 20f)
        val topRight = box(60f, 0f, 100f, 20f)
        val bottom = box(0f, 40f, 100f, 60f)
        assertEquals(
            listOf(topLeft, topRight, bottom),
            OcrLines.order(listOf(bottom, topRight, topLeft)),
        )
    }

    @Test
    fun `columns read right to left`() {
        val right = box(60f, 0f, 90f, 200f)
        val middle = box(30f, 0f, 60f, 200f)
        val left = box(0f, 0f, 30f, 200f)
        assertEquals(listOf(right, middle, left), OcrLines.order(listOf(left, right, middle)))
    }

    @Test
    fun `a single line is left as it is`() {
        val line = box(0f, 0f, 10f, 10f)
        assertEquals(listOf(line), OcrLines.order(listOf(line)))
    }
}
