package lemon.mtl.render

import lemon.mtl.domain.Rotation
import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextHitTest {

    private fun page(vararg layers: TextLayer) = Page(
        id = "p",
        label = "1",
        imageFile = "p.png",
        width = 1000,
        height = 1000,
        text = layers.toList(),
    )

    private fun layer(id: String, box: Box, angle: Float = 0f) =
        TextLayer(id = id, box = box, angle = angle, autoFrame = false)

    @Test
    fun `the text under the finger wins, not the larger frame on top`() {
        val small = layer("small", Box(40f, 40f, 200f, 120f))
        val big = layer("big", Box(0f, 0f, 600f, 600f))
        val hits = mapOf(
            "small" to TextHit(listOf(Box(50f, 50f, 190f, 100f)), false),
            "big" to TextHit(listOf(Box(10f, 550f, 90f, 590f)), false),
        )
        // "big" is drawn last (topmost) and its frame covers the tap, but its
        // text is at the bottom; the tap is on "small"'s line.
        val p = page(small, big)
        assertEquals("small", hitText(p, hits, 120f, 70f, 0f)?.id)
    }

    @Test
    fun `the topmost line wins when two texts overlap`() {
        val below = layer("below", Box(0f, 0f, 200f, 100f))
        val above = layer("above", Box(0f, 0f, 200f, 100f))
        val hits = mapOf(
            "below" to TextHit(listOf(Box(10f, 10f, 190f, 90f)), false),
            "above" to TextHit(listOf(Box(10f, 10f, 190f, 90f)), false),
        )
        assertEquals("above", hitText(page(below, above), hits, 100f, 50f, 0f)?.id)
    }

    @Test
    fun `blank space in a frame is not a text hit`() {
        val l = layer("l", Box(0f, 0f, 200f, 200f))
        val hits = mapOf("l" to TextHit(listOf(Box(10f, 10f, 90f, 40f)), false))
        assertNull(hitText(page(l), hits, 160f, 160f, 6f))
    }

    @Test
    fun `slop widens the line a little`() {
        val l = layer("l", Box(0f, 0f, 200f, 200f))
        val hits = mapOf("l" to TextHit(listOf(Box(10f, 10f, 90f, 40f)), false))
        assertNull(hitText(page(l), hits, 50f, 46f, 0f))
        assertEquals("l", hitText(page(l), hits, 50f, 46f, 6f)?.id)
    }

    @Test
    fun `a rotated layer is tested where the canvas draws it`() {
        val l = layer("l", Box(0f, 0f, 100f, 20f), angle = 90f)
        val hits = mapOf("l" to TextHit(listOf(Box(10f, 5f, 60f, 15f)), false))
        val drawn = Rotation.point(30f, 10f, 50f, 10f, 90f)
        assertEquals("l", hitText(page(l), hits, drawn.x, drawn.y, 0f)?.id)
        // The same spot unrotated is not where the text was drawn.
        assertNull(hitText(page(l), hits, 30f, 10f, 0f))
    }

    @Test
    fun `rotated latin is tested in its transposed frame`() {
        val l = layer("l", Box(0f, 0f, 40f, 100f))
        val hits = mapOf("l" to TextHit(listOf(Box(-20f, 40f, 40f, 60f)), true))
        // A point on the line in the transposed frame, and where the canvas'
        // extra 90 degree turn puts it on the page.
        val drawn = Rotation.point(0f, 50f, 20f, 50f, 90f)
        assertEquals("l", hitText(page(l), hits, drawn.x, drawn.y, 0f)?.id)
        assertNull(hitText(page(l), hits, 0f, 50f, 0f))
    }
}
