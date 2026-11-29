package lemon.mtl.domain

import lemon.mtl.model.Box
import org.junit.Assert.assertEquals
import org.junit.Test

class TextBoxesTest {

    @Test
    fun `a box that is the union of two sentences is dropped`() {
        val first = Box(0f, 0f, 100f, 50f)
        val second = Box(0f, 50f, 100f, 100f)
        val union = Box(0f, 0f, 100f, 100f)
        assertEquals(setOf(2), unionBoxIndices(listOf(first, second, union)))
    }

    @Test
    fun `a large box that merely contains two small ones keeps everyone`() {
        val left = Box(10f, 10f, 30f, 30f)
        val right = Box(70f, 70f, 90f, 90f)
        val container = Box(0f, 0f, 100f, 100f)
        assertEquals(emptySet<Int>(), unionBoxIndices(listOf(left, right, container)))
    }

    @Test
    fun `two boxes alone are never a union`() {
        val first = Box(0f, 0f, 100f, 50f)
        val second = Box(0f, 50f, 100f, 100f)
        assertEquals(emptySet<Int>(), unionBoxIndices(listOf(first, second)))
    }
}
