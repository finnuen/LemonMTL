package lemon.mtl.domain

import lemon.mtl.model.Page
import org.junit.Assert.assertEquals
import org.junit.Test

class PageSortTest {

    private fun page(id: String, label: String) =
        Page(id = id, label = label, imageFile = "$id.jpg", width = 100, height = 200)

    @Test
    fun `numbers sort by value`() {
        val pages = listOf(page("1", "1"), page("10", "10"), page("2", "2"))
        assertEquals(
            listOf("1", "2", "10"),
            PageSort.byName(pages).map { it.label },
        )
    }

    @Test
    fun `names sort case-insensitively`() {
        val pages = listOf(page("c", "charlie"), page("a", "Alpha"), page("b", "bravo"))
        assertEquals(
            listOf("Alpha", "bravo", "charlie"),
            PageSort.byName(pages).map { it.label },
        )
    }

    @Test
    fun `a padded scan number keeps its order`() {
        val pages = listOf(page("3", "003"), page("1", "001"), page("2", "002"))
        assertEquals(
            listOf("001", "002", "003"),
            PageSort.byName(pages).map { it.label },
        )
    }

    @Test
    fun `an unlabelled page goes last`() {
        val pages = listOf(page("x", ""), page("b", "b"), page("a", "a"))
        assertEquals(
            listOf("a", "b", ""),
            PageSort.byName(pages).map { it.label },
        )
    }

    @Test
    fun `equal names keep the order they had`() {
        val pages = listOf(page("first", "page"), page("second", "page"))
        assertEquals(
            listOf("first", "second"),
            PageSort.byName(pages).map { it.id },
        )
    }

    @Test
    fun `sorting an ordered chapter changes nothing`() {
        val pages = listOf(page("1", "1"), page("2", "2"), page("10", "10"))
        assertEquals(pages, PageSort.byName(pages))
    }
}
