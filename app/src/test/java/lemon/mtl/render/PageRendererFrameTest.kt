package lemon.mtl.render

import lemon.mtl.model.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The font-size step has to scale the frame the text is laid out in, not the
 * drawn frame. The renderer takes an outline width plus 2% of the short side
 * off first; that inset is constant, so a direct outer scale loses line width
 * and wraps a tight box.
 */
class PageRendererFrameTest {

    @Test
    fun innerFrameIsTheRendererInset() {
        val outer = Box(0f, 0f, 100f, 50f)
        val inner = PageRenderer.innerFrame(outer, 4f)
        // edge = 4 + 2% of the short side (50) = 5
        assertEquals(5f, inner.left, 0.001f)
        assertEquals(90f, inner.width, 0.001f)
        assertEquals(40f, inner.height, 0.001f)
    }

    @Test
    fun aSizeStepKeepsTheInnerProportions() {
        // The box from the screen recording, at its 21 pt crop.
        val outer = Box(403.75f, 500.28f, 538.31f, 586.13f)
        val ratio = 17f / 21f
        val slack = 0.5f
        val next = PageRenderer.scaledFrame(outer, 4f, ratio, slack)
        val before = PageRenderer.innerFrame(outer, 4f)
        val after = PageRenderer.innerFrame(next, 4f)
        assertEquals(before.width * ratio + slack, after.width, 0.05f)
        assertEquals(before.height * ratio + slack, after.height, 0.05f)
        assertEquals(outer.centerX, next.centerX, 0.001f)
        assertEquals(outer.centerY, next.centerY, 0.001f)
    }

    @Test
    fun shrinkingAndGrowingBackKeepsTheInnerSpace() {
        val outer = Box(403.75f, 500.28f, 538.31f, 586.13f)
        val down = PageRenderer.scaledFrame(outer, 4f, 17f / 21f, 0.5f)
        val back = PageRenderer.scaledFrame(down, 4f, 21f / 17f, 0.5f)
        val before = PageRenderer.innerFrame(outer, 4f)
        val after = PageRenderer.innerFrame(back, 4f)
        assertTrue(after.width >= before.width - 0.01f)
        assertTrue(after.height >= before.height - 0.01f)
    }
}
