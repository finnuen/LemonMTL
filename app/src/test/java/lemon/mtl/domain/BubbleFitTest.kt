package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.Region
import lemon.mtl.model.RegionKind
import lemon.mtl.model.TextLayer
import lemon.mtl.model.TextRole
import lemon.mtl.model.Typography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Detection applies the Text box size slider as soon as the bubble detector has
 * linked the boxes: the visible box becomes the percentage-scaled balloon frame,
 * stays pinned, and the tight detector box stays hidden in `maskBox`.
 */
class BubbleFitTest {

    private val bubble = Region(id = "b1", kind = RegionKind.BUBBLE, box = Box(80f, 80f, 320f, 320f))
    private val tight = Box(120f, 120f, 200f, 200f)

    private fun page(vararg layers: TextLayer) = Page(
        id = "p",
        label = "p",
        imageFile = "p.png",
        width = 1000,
        height = 1000,
        regions = listOf(bubble),
        text = layers.toList(),
    )

    private fun layer(
        id: String = "t1",
        box: Box = tight,
        autoFrame: Boolean = true,
        role: TextRole = TextRole.DIALOGUE,
        bubbleId: String? = "b1",
        autoFit: Boolean = true,
        maskBox: Box? = null,
    ) = TextLayer(
        id = id,
        bubbleId = bubbleId,
        box = box,
        autoFrame = autoFrame,
        role = role,
        maskBox = maskBox,
        typography = Typography(autoFit = autoFit),
    )

    @Test
    fun `detection at 100 percent sizes the visible box to the balloon frame and hides the detector box`() {
        val original = layer(maskBox = tight)
        val fitted = BubbleFit.fitDetected(page(original), 100f).text.single()
        // 8 % inset of the 240 px balloon leaves 99.2 .. 300.8.
        assertEquals(99.2f, fitted.box.left, 0.01f)
        assertEquals(300.8f, fitted.box.right, 0.01f)
        assertFalse(fitted.autoFrame)
        assertTrue(fitted.typography.bubbleApplied)
        assertEquals(tight, fitted.maskBox)
        assertEquals(tight, fitted.detectionBox)
        // The 100 % bubble frame is saved hidden for later Apply after a trim.
        assertEquals(99.2f, fitted.bubbleBox?.left ?: 0f, 0.01f)
        assertEquals(300.8f, fitted.bubbleBox?.right ?: 0f, 0.01f)
    }

    @Test
    fun `apply reads the saved hidden bubble frame after the visible box is trimmed and moved`() {
        val fitted = BubbleFit.fitDetected(page(layer()), 100f).text.single()
        val trimmed = fitted.copy(
            box = Box(10f, 10f, 40f, 35f),
            bubbleId = null,
        )
        // No BUBBLE region is left: only the saved hidden bubble box can place it.
        val orphan = page(trimmed).copy(regions = emptyList())
        val refit = BubbleFit.frame(trimmed, orphan, 90f)
        assertEquals(200f, refit?.centerX ?: 0f, 0.01f)
        assertEquals(200f, refit?.centerY ?: 0f, 0.01f)
        assertEquals(fitted.bubbleBox!!.width * 0.9f, refit?.width ?: 0f, 0.01f)
        assertEquals(fitted.bubbleBox!!.height * 0.9f, refit?.height ?: 0f, 0.01f)
    }

    @Test
    fun `detection scales the balloon frame about its centre`() {
        val half = BubbleFit.fitDetected(page(layer()), 50f).text.single().box
        assertEquals(200f, half.centerX, 0.01f)
        assertEquals(200f, half.centerY, 0.01f)
        assertEquals(100.8f, half.width, 0.01f)
        assertEquals(100.8f, half.height, 0.01f)

        val big = BubbleFit.fitDetected(page(layer()), 150f).text.single().box
        assertEquals(200f, big.centerX, 0.01f)
        assertEquals(302.4f, big.width, 0.01f)
    }

    @Test
    fun `the slider percentage is clamped to its range`() {
        val narrow = BubbleFit.fitDetected(page(layer()), 1f).text.single().box
        assertEquals(50f, narrow.width / Frames.bubbleFrame(layer(), page(layer()))!!.width * 100f, 0.01f)
        val wide = BubbleFit.fitDetected(page(layer()), 999f).text.single().box
        assertEquals(150f, wide.width / Frames.bubbleFrame(layer(), page(layer()))!!.width * 100f, 0.01f)
    }

    @Test
    fun `eligible ids are auto-fit dialogue layers with a bubble frame`() {
        val fitted = BubbleFit.fitDetected(page(layer()), 90f)
        assertEquals(setOf("t1"), BubbleFit.eligibleIds(fitted))
        val shared = page(layer("a"), layer("b"))
        assertTrue(BubbleFit.eligibleIds(shared).isEmpty())
    }

    @Test
    fun `a shared balloon is left alone`() {
        val first = layer("a")
        val second = layer("b")
        val original = page(first, second)
        assertSame(original, BubbleFit.fitDetected(original, 100f))
        assertNull(BubbleFit.frame(first, original, 100f))
    }

    @Test
    fun `a free text box, a fixed box and a box outside a balloon are left alone`() {
        val free = layer("a", role = TextRole.FREE_TEXT, bubbleId = null)
        val fixed = layer("b", autoFit = false)
        val outside = layer(
            "c",
            box = Box(400f, 400f, 500f, 500f),
            bubbleId = null,
        )
        val original = page(free, fixed, outside)
        assertSame(original, BubbleFit.fitDetected(original, 100f))
    }
}
