package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.TextLayer

class HistoryTest {

    @Test
    fun `undo returns the last recorded state and enables redo`() {
        val history = History<Int>()
        history.record(1)
        history.record(2)
        assertTrue(history.canUndo)
        assertEquals(2, history.undo(3))
        assertTrue(history.canRedo)
        assertEquals(3, history.redo(2))
    }

    @Test
    fun `an empty history has nothing to undo`() {
        val history = History<Int>()
        assertFalse(history.canUndo)
        assertNull(history.undo(1))
    }

    @Test
    fun `recording after an undo drops the redo branch`() {
        val history = History<Int>()
        history.record(1)
        history.undo(2)
        history.record(5)
        assertFalse(history.canRedo)
    }

    @Test
    fun `the stack is bounded`() {
        val history = History<Int>(limit = 3)
        repeat(10) { history.record(it) }
        assertEquals(3, history.undoDepth)
    }

    @Test
    fun `a restored stack can be undone and redone`() {
        val history = History<Int>(limit = 5)
        history.restore(listOf(1, 2), listOf(4))
        assertEquals(listOf(1, 2), history.undoEntries())
        assertEquals(listOf(4), history.redoEntries())
        assertEquals(2, history.undo(3))
        assertTrue(history.canRedo)
    }

    @Test
    fun `a restored stack is capped like a recorded one`() {
        val history = History<Int>(limit = 2)
        history.restore(listOf(1, 2, 3), listOf(4, 5, 6))
        assertEquals(listOf(2, 3), history.undoEntries())
        assertEquals(listOf(5, 6), history.redoEntries())
    }
}

class SelectionTest {

    private val bottom = TextLayer(id = "bottom", box = Box(0f, 0f, 200f, 200f))
    private val top = TextLayer(id = "top", box = Box(50f, 50f, 150f, 150f))
    private val page = Page(
        id = "p",
        label = "p",
        imageFile = "p.png",
        width = 400,
        height = 400,
        text = listOf(bottom, top),
    )

    @Test
    fun `the topmost layer wins where boxes overlap`() {
        assertEquals("top", Selection.hitTest(page, 100f, 100f, 0f)?.id)
        assertEquals("bottom", Selection.hitTest(page, 20f, 20f, 0f)?.id)
    }

    @Test
    fun `nothing is hit outside every box`() {
        assertNull(Selection.hitTest(page, 350f, 350f, 0f))
    }

    @Test
    fun `hidden layers are not hit`() {
        val hidden = page.copy(text = listOf(bottom, top.copy(visible = false)))
        assertEquals("bottom", Selection.hitTest(hidden, 100f, 100f, 0f)?.id)
    }

    @Test
    fun `the slop expands the touch target`() {
        assertNull(Selection.hitTest(page.copy(text = listOf(top)), 160f, 160f, 0f))
        assertEquals("top", Selection.hitTest(page.copy(text = listOf(top)), 160f, 160f, 12f)?.id)
    }
}
