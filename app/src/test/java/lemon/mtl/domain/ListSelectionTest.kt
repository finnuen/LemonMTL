package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ListSelectionTest {

    @Test
    fun `existing drops ticks whose row is gone`() {
        assertEquals(
            setOf("b"),
            ListSelection.existing(setOf("a", "b"), listOf("b", "c")),
        )
    }

    @Test
    fun `addRange adds the chosen positions and counts only new rows`() {
        val (next, added) = ListSelection.addRange(
            current = setOf("b"),
            ordered = listOf("a", "b", "c", "d"),
            positions = setOf(2, 3, 4),
        )
        assertEquals(setOf("b", "c", "d"), next)
        assertEquals(2, added)
    }

    @Test
    fun `addRange only on already ticked rows reports zero added`() {
        val (next, added) = ListSelection.addRange(
            current = setOf("a", "c"),
            ordered = listOf("a", "b", "c"),
            positions = setOf(1, 3),
        )
        assertEquals(setOf("a", "c"), next)
        assertEquals(0, added)
    }

    @Test
    fun `addRange ignores positions past the list`() {
        val (next, added) = ListSelection.addRange(
            current = emptySet(),
            ordered = listOf("a", "b"),
            positions = setOf(3, 9),
        )
        assertEquals(emptySet<String>(), next)
        assertEquals(0, added)
    }
}
