package lemon.mtl.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TeleaTest {

    private fun argb(red: Int, green: Int, blue: Int): Int =
        (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

    @Test
    fun aFlatHoleTakesThePaperColour() {
        val width = 32
        val height = 24
        val pixels = IntArray(width * height) { argb(240, 238, 230) }
        val holes = BooleanArray(width * height)
        for (y in 8 until 16) {
            for (x in 8 until 16) holes[y * width + x] = true
        }
        val filled = Telea.inpaint(pixels, width, height, holes, 5)
        for (y in 8 until 16) {
            for (x in 8 until 16) {
                val color = filled[y * width + x]
                assertTrue(abs(((color ushr 16) and 0xFF) - 240) <= 2)
                assertTrue(abs(((color ushr 8) and 0xFF) - 238) <= 2)
                assertTrue(abs((color and 0xFF) - 230) <= 2)
            }
        }
    }

    @Test
    fun aHoleOnALinearGradientIsInterpolated() {
        val width = 64
        val height = 32
        val pixels = IntArray(width * height) { index ->
            val x = index % width
            argb((x * 4).coerceAtMost(255), 128, (255 - x * 4).coerceAtLeast(0))
        }
        val holes = BooleanArray(width * height)
        for (y in 12 until 20) {
            for (x in 20 until 32) holes[y * width + x] = true
        }
        val filled = Telea.inpaint(pixels, width, height, holes, 5)
        for (y in 12 until 20) {
            for (x in 20 until 32) {
                val got = filled[y * width + x]
                val expectedRed = x * 4
                val expectedBlue = 255 - x * 4
                assertTrue(
                    "red at $x,$y: ${(got ushr 16) and 0xFF} vs $expectedRed",
                    abs(((got ushr 16) and 0xFF) - expectedRed) <= 12,
                )
                assertTrue(
                    "blue at $x,$y: ${got and 0xFF} vs $expectedBlue",
                    abs((got and 0xFF) - expectedBlue) <= 12,
                )
            }
        }
    }

    @Test
    fun aHoleTouchingTheBorderDoesNotCrash() {
        val width = 24
        val height = 18
        val pixels = IntArray(width * height) { argb(120, 130, 140) }
        val holes = BooleanArray(width * height)
        for (y in 0 until 5) {
            for (x in 0 until 5) holes[y * width + x] = true
        }
        val filled = Telea.inpaint(pixels, width, height, holes, 3)
        assertEquals(pixels.size, filled.size)
        val color = filled[0]
        assertTrue(((color ushr 16) and 0xFF) in 110..130)
    }
}
