package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.Region
import lemon.mtl.model.RegionKind
import lemon.mtl.model.TextLayer
import lemon.mtl.model.TextRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FramesTest {

    private val bubble = Region(id = "b1", kind = RegionKind.BUBBLE, box = Box(80f, 80f, 320f, 320f))
    private val box = Box(120f, 120f, 200f, 200f)

    private fun page(layers: List<TextLayer>) = Page(
        id = "p",
        label = "p",
        imageFile = "p.png",
        width = 1000,
        height = 1000,
        regions = listOf(bubble),
        text = layers,
    )

    private fun layer(
        id: String = "t1",
        autoFrame: Boolean = true,
        role: TextRole = TextRole.DIALOGUE,
        box: Box = this.box,
        bubbleId: String? = "b1",
    ) = TextLayer(
        id = id,
        bubbleId = bubbleId,
        box = box,
        role = role,
        autoFrame = autoFrame,
    )

    @Test
    fun `a lone dialogue layer fills its balloon`() {
        val frame = Frames.resolve(layer(), page(listOf(layer())))
        assertNotEquals(box, frame)
        // 8% of the bubble's 240 px side is the inset, so the frame is
        // (80+19.2) .. (320-19.2).
        assertEquals(99.2f, frame.left, 0.01f)
        assertEquals(300.8f, frame.right, 0.01f)
        assertEquals(300.8f, frame.bottom, 0.01f)
    }

    @Test
    fun `a round balloon gives a frame inside its outline`() {
        // A circle of radius 120 centred in the same 240 px box: its bounding
        // box corners are outside the balloon, which is what let "Ah!" overflow
        // the rim on aoi 3 page 2.
        val circle = (0 until 48).map { step ->
            val angle = step * 2.0 * Math.PI / 48.0
            lemon.mtl.model.Pt(
                (200f + 120f * Math.cos(angle)).toFloat(),
                (200f + 120f * Math.sin(angle)).toFloat(),
            )
        }
        val round = bubble.copy(polygon = circle)
        val page = page(listOf(layer())).copy(regions = listOf(round))
        val frame = Frames.resolve(layer(), page)
        val radius = 120f
        for (x in listOf(frame.left, frame.centerX, frame.right)) {
            for (y in listOf(frame.top, frame.centerY, frame.bottom)) {
                val dx = x - 200f
                val dy = y - 200f
                assertTrue(
                    "corner ($x,$y) is outside the balloon",
                    dx * dx + dy * dy < radius * radius,
                )
            }
        }
        assertTrue(frame.width < 240f)
        assertTrue(frame.width > 60f)
    }

    @Test
    fun `a rectangular balloon keeps its whole usable box`() {
        val square = listOf(
            lemon.mtl.model.Pt(80f, 80f),
            lemon.mtl.model.Pt(320f, 80f),
            lemon.mtl.model.Pt(320f, 320f),
            lemon.mtl.model.Pt(80f, 320f),
        )
        val rect = bubble.copy(polygon = square)
        val page = page(listOf(layer())).copy(regions = listOf(rect))
        val frame = Frames.resolve(layer(), page)
        assertEquals(99.2f, frame.left, 0.01f)
        assertEquals(300.8f, frame.right, 0.01f)
    }

    @Test
    fun `bubbleFrame exposes the same frame used for a lone dialogue`() {
        val frame = Frames.bubbleFrame(layer(), page(listOf(layer())))
        assertNotNull(frame)
        assertEquals(99.2f, frame!!.left, 0.01f)
        assertEquals(300.8f, frame.right, 0.01f)
    }

    @Test
    fun `bubbleFrame returns null for a shared balloon`() {
        // Two boxes in one balloon must not both be fitted to the whole balloon:
        // the auto-fit pass treats a shared balloon as no balloon.
        val first = layer("a")
        val second = layer("b")
        assertNull(Frames.bubbleFrame(first, page(listOf(first, second))))
    }

    @Test
    fun `a layer pinned by a resize keeps its own box`() {
        val pinned = layer(autoFrame = false)
        assertEquals(box, Frames.resolve(pinned, page(listOf(pinned))))
    }

    @Test
    fun `two layers in one balloon keep their own boxes`() {
        val first = layer("a")
        val second = layer("b")
        val page = page(listOf(first, second))
        assertEquals(box, Frames.resolve(first, page))
        assertEquals(box, Frames.resolve(second, page))
    }

    @Test
    fun `a custom free text box stays the box it was drawn in`() {
        // A user-drawn box has no bubbleId and is FREE_TEXT; the balloon under
        // it must not become its frame when it is selected.
        val custom = layer(role = TextRole.FREE_TEXT, bubbleId = null)
        assertEquals(box, Frames.resolve(custom, page(listOf(custom))))
    }

    @Test
    fun `a sound effect box also stays the box it was drawn in`() {
        val sfx = layer(role = TextRole.SOUND_EFFECT, bubbleId = null)
        assertEquals(box, Frames.resolve(sfx, page(listOf(sfx))))
    }

    @Test
    fun `a legacy custom box with autoFrame still keeps its box`() {
        // Boxes drawn before 1.11 store autoFrame = true with the FREE_TEXT
        // role; the role alone must pin them, or selecting one jumps to the
        // balloon it was drawn inside.
        val legacy = layer(role = TextRole.FREE_TEXT, bubbleId = "b1")
        assertEquals(box, Frames.resolve(legacy, page(listOf(legacy))))
    }

    @Test
    fun `dialogue outside any balloon keeps its box`() {
        val free = Box(400f, 400f, 500f, 500f)
        val outside = layer(box = free, bubbleId = null)
        assertEquals(free, Frames.resolve(outside, page(listOf(outside))))
    }
}
