package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.Region
import lemon.mtl.model.RegionKind
import lemon.mtl.model.TextLayer
import lemon.mtl.model.TextRole
import lemon.mtl.model.Typography
import lemon.mtl.model.WritingMode

class LayerEditsTest {

    private fun page(vararg layers: TextLayer, regions: List<Region> = emptyList()) = Page(
        id = "p1",
        label = "page",
        imageFile = "p1.png",
        width = 1000,
        height = 1500,
        regions = regions,
        text = layers.toList(),
    )

    private fun layer(id: String = "t1", box: Box = Box(100f, 100f, 300f, 300f), bubbleId: String? = null) =
        TextLayer(id = id, box = box, bubbleId = bubbleId, source = "hello")

    @Test
    fun `moving pins the frame so the renderer cannot snap it back`() {
        val moved = LayerEdits.move(page(layer()), "t1", 10f, 20f)
        val result = moved.text.single()
        assertEquals(110f, result.box.left, 0.01f)
        assertEquals(120f, result.box.top, 0.01f)
        assertFalse(result.autoFrame)
    }

    @Test
    fun `resizing sets the box and leaves it outside the page`() {
        val resized = LayerEdits.resize(page(layer()), "t1", Box(900f, 100f, 1400f, 400f))
        val result = resized.text.single()
        // A box that a translation or the minimum pushed past the edge keeps
        // its place: a grip must not snap it back inside the artwork.
        assertEquals(1400f, result.box.right, 0.01f)
        assertFalse(result.autoFrame)
    }

    @Test
    fun `fit to balloon hands the frame back`() {
        val pinned = layer().copy(autoFrame = false)
        val restored = LayerEdits.fitToBalloon(page(pinned), "t1")
        assertTrue(restored.text.single().autoFrame)
        assertEquals(TextRole.DIALOGUE, restored.text.single().role)
    }

    @Test
    fun `a sound effect role replaces a free text role`() {
        val custom = layer().copy(role = TextRole.FREE_TEXT, autoFrame = false)
        val marked = LayerEdits.setRole(page(custom), "t1", TextRole.SOUND_EFFECT)
        assertEquals(TextRole.SOUND_EFFECT, marked.text.single().role)
        // Only the role changes; the drawn box stays the frame.
        assertEquals(custom.box, marked.text.single().box)
        assertFalse(marked.text.single().autoFrame)
    }

    @Test
    fun `rotation is normalised into 0 until 360`() {
        val turned = LayerEdits.rotate(page(layer()), "t1", -30f)
        assertEquals(330f, turned.text.single().angle, 0.01f)
        val squared = LayerEdits.rotate(turned, "t1", 390f)
        assertEquals(30f, squared.text.single().angle, 0.01f)
    }

    @Test
    fun `rotation leaves the box and the frame alone`() {
        val turned = LayerEdits.rotate(page(layer()), "t1", 37f)
        val result = turned.text.single()
        assertEquals(Box(100f, 100f, 300f, 300f), result.box)
        assertTrue(result.autoFrame)
    }

    @Test
    fun `typography applies to the whole selection`() {
        val updated = LayerEdits.typography(page(layer("a"), layer("b")), setOf("a", "b")) {
            it.copy(size = 40f, writingMode = WritingMode.VERTICAL)
        }
        updated.text.forEach {
            assertEquals(40f, it.typography.size, 0.01f)
            assertEquals(WritingMode.VERTICAL, it.typography.writingMode)
        }
    }

    @Test
    fun `typography with no selection is a no-op`() {
        val original = page(layer())
        assertSame(original, LayerEdits.typography(original, emptySet()) { it.copy(size = 10f) })
    }

    @Test
    fun `set visibility applies to every selected layer in one page edit`() {
        val original = page(layer("a"), layer("b"), layer("c"))
        val hidden = LayerEdits.setVisibility(original, setOf("a", "c"), visible = false)
        assertEquals(
            listOf(false, true, false),
            hidden.text.map { it.visible },
        )
        assertSame(
            original,
            LayerEdits.setVisibility(original, setOf("a"), visible = true),
        )
    }

    @Test
    fun `delete removes only the named layers`() {
        val deleted = LayerEdits.delete(page(layer("a"), layer("b")), setOf("a"))
        assertEquals(listOf("b"), deleted.text.map { it.id })
    }

    @Test
    fun `set source and translation keep each other`() {
        val withSource = LayerEdits.setSource(page(layer()), "t1", "原文")
        val withTranslation = LayerEdits.setTranslation(withSource, "t1", "translated")
        assertEquals("原文", withTranslation.text.single().source)
        assertEquals("translated", withTranslation.text.single().translation)
        assertEquals(Typography(), withTranslation.text.single().typography)
    }
}
