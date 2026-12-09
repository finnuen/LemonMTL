package lemon.mtl.domain

import lemon.mtl.model.Page
import lemon.mtl.model.Project
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * How a run's progress messages name a page (1.223): its place in the project
 * for a one-page run, its place in the run and the run's size otherwise.
 */
class PageProgressTest {

    private fun page(id: String) = Page(
        id = id,
        label = "00$id",
        imageFile = "00$id.png",
        width = 800,
        height = 1200,
    )

    private val project = Project(
        id = "p",
        name = "chapter",
        createdAt = 0,
        pages = listOf(page("a"), page("b"), page("c"), page("d"), page("e")),
    )

    @Test
    fun `one page names its place in the project`() {
        // Page 4 of the chapter, run on its own: the file is 004, the message
        // says page 4.
        assertEquals("page 4", pageProgressName(project, project.pages[3], 1, 1))
    }

    @Test
    fun `several pages count through the run`() {
        assertEquals("page 1 of 3", pageProgressName(project, project.pages[1], 1, 3))
        assertEquals("page 3 of 3", pageProgressName(project, project.pages[4], 3, 3))
    }

    @Test
    fun `a place outside the run is clamped`() {
        assertEquals("page 1 of 2", pageProgressName(project, project.pages[0], 0, 2))
        assertEquals("page 2 of 2", pageProgressName(project, project.pages[0], 9, 2))
    }

    @Test
    fun `a page the project does not hold still reads page 1`() {
        assertEquals("page 1", pageProgressName(project, page("zz"), 1, 1))
    }
}
