package lemon.mtl.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.TextLayer

/** Hit testing has to follow the angle, or a turned box is tapped where it is not. */
class SelectionRotationTest {

    private fun turnedPage(angle: Float): Page = Page(
        id = "pg",
        label = "page 1",
        imageFile = "page.png",
        width = 400,
        height = 400,
        text = listOf(
            TextLayer(id = "tx", box = Box(100f, 100f, 200f, 120f), angle = angle),
        ),
    )

    @Test
    fun `a level box is hit inside its rectangle only`() {
        assertNotNull(Selection.hitTest(turnedPage(0f), 150f, 110f, 0f))
        assertNull(Selection.hitTest(turnedPage(0f), 150f, 60f, 0f))
    }

    @Test
    fun `a box turned a quarter turn is hit where it is drawn`() {
        // The 100x20 box stands up when turned: tall and narrow.
        assertNotNull(Selection.hitTest(turnedPage(90f), 150f, 60f, 0f))
        assertNull(Selection.hitTest(turnedPage(90f), 190f, 110f, 0f))
    }

    @Test
    fun `a turned box still takes its own centre`() {
        assertNotNull(Selection.hitTest(turnedPage(90f), 150f, 110f, 0f))
        assertNotNull(Selection.hitTest(turnedPage(45f), 150f, 110f, 0f))
    }

    @Test
    fun `the rotate grip turns with the box`() {
        // Level: 30 px above the top edge, straight up from the centre.
        assertTrue(Selection.rotateHandleAt(turnedPage(0f), "tx", 150f, 70f, 30f, 6f))
        assertFalse(Selection.rotateHandleAt(turnedPage(0f), "tx", 190f, 110f, 30f, 6f))
        // Turned: the grip is now 40 px right of the centre (centre to grip is 40).
        assertTrue(Selection.rotateHandleAt(turnedPage(90f), "tx", 190f, 110f, 30f, 6f))
        assertFalse(Selection.rotateHandleAt(turnedPage(90f), "tx", 150f, 70f, 30f, 6f))
    }

    @Test
    fun `a hidden layer is not selectable`() {
        val hidden = turnedPage(0f).let { p ->
            p.copy(text = p.text.map { it.copy(visible = false) })
        }
        assertNull(Selection.hitTest(hidden, 150f, 110f, 0f))
    }
}
