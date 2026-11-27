package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import lemon.mtl.model.Box

class BoxMathTest {

    private val box = Box(100f, 100f, 200f, 200f)

    @Test
    fun `bottom right grip grows the box`() {
        val resized = BoxMath.resize(box, ResizeHandle.BOTTOM_RIGHT, 20f, 30f)
        assertEquals(100f, resized.left, 0.01f)
        assertEquals(100f, resized.top, 0.01f)
        assertEquals(220f, resized.right, 0.01f)
        assertEquals(230f, resized.bottom, 0.01f)
    }

    @Test
    fun `left grip moves only the left edge`() {
        val resized = BoxMath.resize(box, ResizeHandle.LEFT, 40f, 0f)
        assertEquals(140f, resized.left, 0.01f)
        assertEquals(200f, resized.right, 0.01f)
    }

    @Test
    fun `dragging an edge past the far side stops at the minimum`() {
        val resized = BoxMath.resize(box, ResizeHandle.RIGHT, -500f, 0f)
        assertEquals(BoxMath.MIN_SIZE, resized.width, 0.01f)
        assertEquals(100f, resized.left, 0.01f)
    }

    @Test
    fun `clamp keeps the box on the page`() {
        val clamped = BoxMath.clamp(Box(-50f, -20f, 90f, 60f), 500, 400)
        assertEquals(0f, clamped.left, 0.01f)
        assertEquals(0f, clamped.top, 0.01f)
        assertEquals(140f, clamped.width, 0.01f)
    }

    @Test
    fun `handle hit test finds the corners but not the edge midpoints`() {
        assertNotNull(BoxMath.handleAt(box, 200f, 200f, 8f))
        assertEquals(ResizeHandle.BOTTOM_RIGHT, BoxMath.handleAt(box, 203f, 198f, 8f))
        assertEquals(ResizeHandle.TOP_LEFT, BoxMath.handleAt(box, 101f, 101f, 8f))
        // Only corners resize now; the middle of an edge is not a grip.
        assertNull(BoxMath.handleAt(box, 101f, 150f, 8f))
        assertNull(BoxMath.handleAt(box, 150f, 150f, 8f))
    }
}
