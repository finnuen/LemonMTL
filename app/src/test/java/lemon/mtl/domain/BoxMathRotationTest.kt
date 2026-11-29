package lemon.mtl.domain

import lemon.mtl.model.Box
import org.junit.Assert.assertEquals
import org.junit.Test

class BoxMathRotationTest {

    @Test
    fun `a rotated resize keeps the opposite corner where it was on screen`() {
        val base = Box(100f, 100f, 200f, 200f)
        val angle = 90f
        val resized = BoxMath.resizeRotated(base, ResizeHandle.TOP_LEFT, dx = 10f, dy = 0f, angleDegrees = angle)

        val baseCenterX = (base.left + base.right) / 2f
        val baseCenterY = (base.top + base.bottom) / 2f
        val resizedCenterX = (resized.left + resized.right) / 2f
        val resizedCenterY = (resized.top + resized.bottom) / 2f
        val before = Rotation.point(base.right, base.bottom, baseCenterX, baseCenterY, angle)
        val after = Rotation.point(resized.right, resized.bottom, resizedCenterX, resizedCenterY, angle)

        assertEquals(before.x, after.x, 0.01f)
        assertEquals(before.y, after.y, 0.01f)
        // The dragged edge did move, or nothing was resized at all.
        assertEquals(90f, resized.width, 0.01f)
    }

    @Test
    fun `an unrotated resize is the plain one`() {
        val base = Box(100f, 100f, 200f, 200f)
        val plain = BoxMath.resize(base, ResizeHandle.BOTTOM_RIGHT, 10f, 20f)
        assertEquals(plain, BoxMath.resizeRotated(base, ResizeHandle.BOTTOM_RIGHT, 10f, 20f, 0f))
    }
}
