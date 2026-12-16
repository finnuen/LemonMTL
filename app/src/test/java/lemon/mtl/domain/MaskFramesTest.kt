package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The frames a page-level mask trim keeps (1.226): a cropped layer keeps the
 * frame the mask was built from as well as its own, so a later fill still
 * erases the source lettering.
 */
class MaskFramesTest {

    private fun box(left: Float, top: Float, right: Float, bottom: Float) =
        Box(left, top, right, bottom)

    private fun layer(id: String, box: Box, maskBox: Box? = null) =
        TextLayer(id = id, box = box, maskBox = maskBox)

    private fun page(vararg layers: TextLayer) = Page(
        id = "p",
        label = "01",
        imageFile = "01.png",
        width = 800,
        height = 1200,
        text = layers.toList(),
    )

    @Test
    fun `a cropped layer keeps its source frame too`() {
        val source = box(0f, 0f, 100f, 300f)
        val crop = box(20f, 40f, 80f, 90f)
        assertEquals(
            listOf(crop, source),
            maskFrames(page(layer("a", crop, maskBox = source))),
        )
    }

    @Test
    fun `the hidden detector box wins over the visible box`() {
        val hidden = box(0f, 0f, 100f, 300f)
        val visible = box(10f, 20f, 90f, 80f)
        assertEquals(hidden, layer("a", visible, maskBox = hidden).detectionBox)
        assertEquals(visible, layer("b", visible).detectionBox)
    }

    @Test
    fun `a layer without a recorded frame falls back to its box`() {
        val current = box(10f, 10f, 20f, 20f)
        assertEquals(listOf(current), maskFrames(page(layer("a", current))))
    }

    @Test
    fun `the same frame twice is one entry`() {
        val same = box(10f, 10f, 20f, 20f)
        assertEquals(listOf(same), maskFrames(page(layer("a", same, maskBox = same))))
    }

    @Test
    fun `every layer contributes its frames`() {
        val a = box(0f, 0f, 10f, 10f)
        val aMask = box(0f, 0f, 30f, 30f)
        val b = box(40f, 40f, 50f, 50f)
        assertEquals(
            listOf(a, aMask, b),
            maskFrames(page(layer("a", a, maskBox = aMask), layer("b", b))),
        )
    }
}
