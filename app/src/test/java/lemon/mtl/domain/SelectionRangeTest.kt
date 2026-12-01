package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SelectionRangeTest {

    @Test
    fun `a range is every position in it`() {
        assertEquals((10..20).toSet(), parsePositions("10-20", 30))
    }

    @Test
    fun `one number is one position`() {
        assertEquals(setOf(3), parsePositions("3", 30))
    }

    @Test
    fun `several tokens add up`() {
        assertEquals(setOf(1, 2, 3, 7), parsePositions("1-3, 7", 30))
        assertEquals(setOf(2, 5), parsePositions("2; 5", 30))
    }

    @Test
    fun `a backwards range is the same range`() {
        assertEquals((10..20).toSet(), parsePositions("20-10", 30))
    }

    @Test
    fun `a position past the end is pulled in`() {
        assertEquals((28..30).toSet(), parsePositions("28-99", 30))
        assertEquals(emptySet<Int>(), parsePositions("0", 30))
    }

    @Test
    fun `junk is skipped without losing the rest`() {
        assertEquals(setOf(4, 5), parsePositions("abc, 4-5, --, 9-x", 30))
    }

    @Test
    fun `an empty field asks for nothing`() {
        assertEquals(emptySet<Int>(), parsePositions("", 30))
        assertEquals(emptySet<Int>(), parsePositions("   ", 30))
        assertEquals(emptySet<Int>(), parsePositions("1-3", 0))
    }
}
