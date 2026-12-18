package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.Project
import lemon.mtl.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistorySnapshotTest {

    private fun page(id: String, layer: String) = Page(
        id = id,
        label = id,
        imageFile = "$id.png",
        width = 400,
        height = 600,
        text = listOf(TextLayer(id = layer, box = Box(0f, 0f, 100f, 100f))),
    )

    private val first = page("p1", "t1")
    private val second = page("p2", "t2")
    private val project = Project(id = "p", name = "book", createdAt = 0, pages = listOf(first, second))

    private fun entry(vararg selected: String) = HistoryEntry(project, selected.toList())

    /** A step from before the project had a page, or one that lost them all. */
    private val noPages = HistoryEntry(project.copy(pages = emptyList()))

    @Test
    fun `a partial export keeps only the pages it carries`() {
        val snapshot = HistorySnapshot(undo = listOf(entry("t1", "t2")), redo = listOf(entry("t2")))
        val trimmed = snapshot.within(setOf("p1"))

        assertEquals(1, trimmed.undo.size)
        assertEquals(listOf("p1"), trimmed.undo[0].project.pages.map { it.id })
        // The selection outside the kept page is no longer a box on this project.
        assertEquals(listOf("t1"), trimmed.undo[0].selected)
        assertEquals(listOf("p1"), trimmed.redo[0].project.pages.map { it.id })
        assertTrue(trimmed.redo[0].selected.isEmpty())
    }

    @Test
    fun `an entry with none of the pages is dropped`() {
        val snapshot = HistorySnapshot(undo = listOf(noPages, entry()), redo = listOf(noPages))
        assertTrue(snapshot.within(setOf("p3")).isEmpty)
    }

    @Test
    fun `the whole project is unchanged`() {
        val snapshot = HistorySnapshot(undo = listOf(entry("t2")), redo = listOf(entry("t1")))
        assertEquals(snapshot, snapshot.within(setOf("p1", "p2")))
    }

    @Test
    fun `the steps stay in order`() {
        val snapshot = HistorySnapshot(undo = listOf(entry("t1"), noPages, entry("t1")))
        assertEquals(2, snapshot.within(setOf("p1")).undo.size)
    }

    @Test
    fun `a new edit appends its pre-edit scene and clears redo`() {
        val old = entry("t1")
        val added = entry("t2")
        val snapshot = HistorySnapshot(undo = listOf(old), redo = listOf(entry("t1")))
        val next = snapshot.withUndo(added, 20)
        assertEquals(listOf(old, added), next.undo)
        assertTrue(next.redo.isEmpty())
    }

    @Test
    fun `a new edit keeps only the newest stored steps`() {
        val snapshot = HistorySnapshot(undo = listOf(entry("t1"), entry("t2")))
        val added = HistoryEntry(project.copy(name = "replaced"))
        val next = snapshot.withUndo(added, 2)
        assertEquals(listOf(snapshot.undo[1], added), next.undo)
    }
}
