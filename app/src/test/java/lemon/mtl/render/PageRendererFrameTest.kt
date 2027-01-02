package lemon.mtl.render

import lemon.mtl.model.Box
import lemon.mtl.model.FontSizePivot
import org.junit.Assert.assertEquals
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
        val next = PageRenderer.scaledFrame(outer, 4f, ratio)
        val before = PageRenderer.innerFrame(outer, 4f)
        val after = PageRenderer.innerFrame(next, 4f)
        assertEquals(before.width * ratio, after.width, 0.05f)
        assertEquals(before.height * ratio, after.height, 0.05f)
        assertEquals(outer.centerX, next.centerX, 0.001f)
        assertEquals(outer.centerY, next.centerY, 0.001f)
    }

    @Test
    fun shrinkingAndGrowingBackKeepsTheInnerSpace() {
        val outer = Box(403.75f, 500.28f, 538.31f, 586.13f)
        val down = PageRenderer.scaledFrame(outer, 4f, 17f / 21f)
        val back = PageRenderer.scaledFrame(down, 4f, 21f / 17f)
        val before = PageRenderer.innerFrame(outer, 4f)
        val after = PageRenderer.innerFrame(back, 4f)
        assertEquals(before.width, after.width, 0.05f)
        assertEquals(before.height, after.height, 0.05f)
    }

    @Test
    fun pivotsKeepTheChosenEdgeFixed() {
        val outer = Box(100f, 200f, 300f, 500f)
        val top = PageRenderer.scaledFrame(outer, 4f, 1.5f, FontSizePivot.TOP)
        assertEquals(outer.top, top.top, 0.001f)
        assertEquals(outer.centerX, top.centerX, 0.001f)
        val bottom = PageRenderer.scaledFrame(outer, 4f, 0.5f, FontSizePivot.BOTTOM)
        assertEquals(outer.bottom, bottom.bottom, 0.001f)
        assertEquals(outer.centerX, bottom.centerX, 0.001f)
        val left = PageRenderer.scaledFrame(outer, 4f, 1.5f, FontSizePivot.LEFT)
        assertEquals(outer.left, left.left, 0.001f)
        assertEquals(outer.centerY, left.centerY, 0.001f)
        val right = PageRenderer.scaledFrame(outer, 4f, 0.5f, FontSizePivot.RIGHT)
        assertEquals(outer.right, right.right, 0.001f)
        assertEquals(outer.centerY, right.centerY, 0.001f)
    }

    @Test
    fun cornerPivotsKeepTheChosenCornerFixed() {
        val outer = Box(100f, 200f, 300f, 500f)
        val topLeft = PageRenderer.scaledFrame(outer, 4f, 1.5f, FontSizePivot.TOP_LEFT)
        assertEquals(outer.left, topLeft.left, 0.001f)
        assertEquals(outer.top, topLeft.top, 0.001f)
        val topRight = PageRenderer.scaledFrame(outer, 4f, 1.5f, FontSizePivot.TOP_RIGHT)
        assertEquals(outer.right, topRight.right, 0.001f)
        assertEquals(outer.top, topRight.top, 0.001f)
        val bottomLeft = PageRenderer.scaledFrame(outer, 4f, 0.5f, FontSizePivot.BOTTOM_LEFT)
        assertEquals(outer.left, bottomLeft.left, 0.001f)
        assertEquals(outer.bottom, bottomLeft.bottom, 0.001f)
        val bottomRight = PageRenderer.scaledFrame(outer, 4f, 0.5f, FontSizePivot.BOTTOM_RIGHT)
        assertEquals(outer.right, bottomRight.right, 0.001f)
        assertEquals(outer.bottom, bottomRight.bottom, 0.001f)
    }
}
