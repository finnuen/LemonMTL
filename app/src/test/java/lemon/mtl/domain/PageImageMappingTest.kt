package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageImageMappingTest {

    private fun target(id: String, label: String, position: Int) =
        PageImageMapping.Target(id, label, position)

    private fun ready(result: PageImageMapping.Result): PageImageMapping.Mapping {
        assertTrue("expected a ready mapping, got $result", result is PageImageMapping.Result.Ready)
        return (result as PageImageMapping.Result.Ready).mapping
    }

    @Test
    fun `page id names map to their pages first`() {
        val targets = listOf(target("pg-aaaaaaaa", "01", 1), target("pg-bbbbbbbb", "02", 2))
        val mapping = ready(
            PageImageMapping.plan(
                targets,
                listOf("0002-pg-bbbbbbbb.jpg", "0001-pg-aaaaaaaa.jpg"),
            ),
        )
        assertEquals(PageImageMapping.Mode.PAGE_ID, mapping.mode)
        assertEquals(listOf(1, 0), mapping.order)
    }

    @Test
    fun `unique page labels map by file stem`() {
        val targets = listOf(target("pg-aaaaaaaa", "01", 1), target("pg-bbbbbbbb", "02", 2))
        val mapping = ready(
            PageImageMapping.plan(targets, listOf("02.png", "01.jpg")),
        )
        assertEquals(PageImageMapping.Mode.LABEL, mapping.mode)
        assertEquals(listOf(1, 0), mapping.order)
    }

    @Test
    fun `otherwise images map in the given natural order`() {
        val targets = listOf(target("pg-aaaaaaaa", "cover", 1), target("pg-bbbbbbbb", "end", 2))
        val mapping = ready(
            PageImageMapping.plan(targets, listOf("page1.jpg", "page2.jpg")),
        )
        assertEquals(PageImageMapping.Mode.ORDER, mapping.mode)
        assertEquals(listOf(0, 1), mapping.order)
    }

    @Test
    fun `a count mismatch is refused`() {
        val targets = listOf(target("pg-aaaaaaaa", "01", 1), target("pg-bbbbbbbb", "02", 2))
        assertTrue(
            PageImageMapping.plan(targets, listOf("01.jpg")) is PageImageMapping.Result.Mismatch,
        )
        assertTrue(
            PageImageMapping.plan(targets, listOf("01.jpg", "02.jpg", "03.jpg")) is PageImageMapping.Result.Mismatch,
        )
    }

    @Test
    fun `duplicate labels fall back to order`() {
        val targets = listOf(target("pg-aaaaaaaa", "01", 1), target("pg-bbbbbbbb", "01", 2))
        val mapping = ready(
            PageImageMapping.plan(targets, listOf("01.jpg", "01.png")),
        )
        assertEquals(PageImageMapping.Mode.ORDER, mapping.mode)
        assertEquals(listOf(0, 1), mapping.order)
    }
}
