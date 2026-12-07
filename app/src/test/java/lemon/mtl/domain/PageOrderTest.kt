package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The page drawer's Move acting on ticks (1.186): a run walks together, a page
 * at the edge stays put while the rest move, and Move… gathers the ticks at the
 * position asked for, in their own order.
 */
class PageOrderTest {

    private val order = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "10")

    private fun ids(vararg values: String) = values.toSet()

    @Test
    fun `one page steps up and down`() {
        assertEquals(listOf("2", "1", "3", "4"), PageOrder.step(listOf("1", "2", "3", "4"), ids("2"), -1))
        assertEquals(listOf("1", "3", "2", "4"), PageOrder.step(listOf("1", "2", "3", "4"), ids("2"), 1))
    }

    @Test
    fun `the edges are a no-op`() {
        val pages = listOf("1", "2", "3")
        assertEquals(pages, PageOrder.step(pages, ids("1"), -1))
        assertEquals(pages, PageOrder.step(pages, ids("3"), 1))
        assertEquals(pages, PageOrder.step(pages, emptySet(), -1))
        assertEquals(pages, PageOrder.step(pages, ids("2"), 0))
    }

    @Test
    fun `a run walks together`() {
        // 3,4,5 up one: 2,3,4 have to keep their order around them.
        assertEquals(
            listOf("1", "3", "4", "5", "2", "6"),
            PageOrder.step(listOf("1", "2", "3", "4", "5", "6"), ids("3", "4", "5"), -1),
        )
        assertEquals(
            listOf("1", "6", "2", "3", "4", "5"),
            PageOrder.step(listOf("1", "2", "3", "4", "5", "6"), ids("2", "3", "4", "5"), 1),
        )
    }

    @Test
    fun `a ticked page at the edge does not freeze the rest`() {
        // 1 is ticked too; it cannot move up, but 4 and 5 can.
        assertEquals(
            listOf("1", "2", "4", "3", "5", "6"),
            PageOrder.step(listOf("1", "2", "3", "4", "5", "6"), ids("1", "4"), -1),
        )
    }

    @Test
    fun `move to gathers the ticks in their order`() {
        // Pages 3 and 7 to the top: they become 1 and 2.
        assertEquals(
            listOf("3", "7", "1", "2", "4", "5", "6", "8", "9", "10"),
            PageOrder.to(order, ids("3", "7"), 0),
        )
    }

    @Test
    fun `move to keeps a ticked run together and in place`() {
        // 5,6,7 to position 0 (0-based) already sit at the top: no change.
        assertEquals(order, PageOrder.to(order, ids("1", "2", "3"), 0))
        // A run dropped between two untouched pages.
        assertEquals(
            listOf("1", "2", "5", "6", "7", "3", "4", "8", "9", "10"),
            PageOrder.to(order, ids("5", "6", "7"), 2),
        )
    }

    @Test
    fun `move to clamps past the end`() {
        assertEquals(
            listOf("1", "2", "3", "9", "10"),
            PageOrder.to(listOf("1", "2", "3", "9", "10"), ids("9", "10"), 4),
        )
        assertEquals(
            listOf("1", "2", "3", "9", "10"),
            PageOrder.to(listOf("1", "2", "3", "9", "10"), ids("9", "10"), 99),
        )
    }

    @Test
    fun `nothing ticked is nothing moved`() {
        assertEquals(order, PageOrder.to(order, emptySet(), 3))
        assertEquals(order, PageOrder.to(order, ids("nope"), 3))
    }
}
