package lemon.mtl.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.Project

class ExportSelectionTest {

    private fun page(id: String) = Page(
        id = id,
        label = id,
        imageFile = "$id.png",
        width = 800,
        height = 1200,
    )

    private val first = page("p1")
    private val second = page("p2")
    private val project = Project(id = "prj", name = "Test", createdAt = 0, pages = listOf(first, second))

    @Test
    fun `current page exports only the active page`() {
        val pages = ExportSelection.pages(project, second, setOf("p1"), ExportScope.CURRENT_PAGE)
        assertEquals(listOf("p2"), pages.map { it.id })
    }

    @Test
    fun `selected pages keep project order`() {
        val pages = ExportSelection.pages(project, first, setOf("p2", "p1"), ExportScope.SELECTED_PAGES)
        assertEquals(listOf("p1", "p2"), pages.map { it.id })
    }

    @Test
    fun `all pages ignores the selection`() {
        val pages = ExportSelection.pages(project, null, emptySet(), ExportScope.ALL_PAGES)
        assertEquals(2, pages.size)
    }

    @Test
    fun `availability follows the scope`() {
        assertTrue(ExportSelection.available(project, first, emptySet(), ExportScope.CURRENT_PAGE))
        assertFalse(ExportSelection.available(project, null, emptySet(), ExportScope.CURRENT_PAGE))
        assertFalse(ExportSelection.available(project, first, emptySet(), ExportScope.SELECTED_PAGES))
        assertTrue(ExportSelection.available(project, first, setOf("p2"), ExportScope.SELECTED_PAGES))
        assertFalse(ExportSelection.available(null, first, setOf("p2"), ExportScope.ALL_PAGES))
    }
}
