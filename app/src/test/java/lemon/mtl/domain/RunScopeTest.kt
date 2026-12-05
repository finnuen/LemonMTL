package lemon.mtl.domain

import lemon.mtl.model.Page
import lemon.mtl.model.Project
import lemon.mtl.model.Scope
import lemon.mtl.model.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunScopeTest {

    private val first = page("p1")
    private val second = page("p2")
    private val project = Project(id = "pr", name = "test", createdAt = 0L).copy(pages = listOf(first, second))

    private fun page(id: String) = Page(
        id = id,
        label = id,
        imageFile = "$id.jpg",
        width = 100,
        height = 100,
    )

    @Test
    fun `the current page scope is the page in the canvas`() {
        assertEquals(listOf(first), RunScope.pages(project, first, Scope.PAGE))
        assertEquals(emptyList<Page>(), RunScope.pages(project, null, Scope.PAGE))
    }

    @Test
    fun `a text box scope needs a page and a selection`() {
        assertEquals(emptyList<Page>(), RunScope.pages(project, first, Scope.SELECTED_TEXT))
        assertEquals(
            listOf(first),
            RunScope.pages(project, first, Scope.SELECTED_TEXT, selectedTexts = setOf("t1")),
        )
    }

    @Test
    fun `selected pages are the ticked ones, in project order`() {
        assertEquals(
            listOf(first, second),
            RunScope.pages(project, first, Scope.SELECTED_PAGES, selectedPages = setOf("p2", "p1")),
        )
        assertEquals(emptyList<Page>(), RunScope.pages(project, null, Scope.SELECTED_PAGES))
    }

    @Test
    fun `the whole project is every page`() {
        assertEquals(2, RunScope.pageCount(project, first, Scope.PROJECT))
        assertEquals(0, RunScope.pageCount(null, first, Scope.PROJECT))
    }

    @Test
    fun `detection is not part of a text box run`() {
        val all = Stage.entries.toSet()
        assertEquals(all, RunScope.stages(Scope.PAGE, all))
        val box = RunScope.stages(Scope.SELECTED_TEXT, all)
        assertTrue(Stage.DETECTION !in box)
        // Masking does: it re-masks just the selected boxes.
        assertTrue(Stage.MASKING in box)
    }
}
