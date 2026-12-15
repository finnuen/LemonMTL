package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Test

class MarqueeSelectionTest {

    private fun page(vararg layers: TextLayer) = Page(
        id = "p1",
        label = "page",
        imageFile = "page.png",
        width = 1000,
        height = 1000,
        text = layers.toList(),
    )

    private fun layer(id: String, box: Box, visible: Boolean = true) = TextLayer(
        id = id,
        box = box,
        visible = visible,
        autoFrame = false,
    )

    @Test
    fun `marquee selects visible boxes intersecting its area`() {
        val page = page(
            layer("a", Box(100f, 100f, 200f, 200f)),
            layer("b", Box(400f, 400f, 500f, 500f)),
            layer("hidden", Box(120f, 120f, 180f, 180f), visible = false),
        )
        assertEquals(setOf("a"), Selection.marqueeSelection(page, Box(150f, 150f, 350f, 350f)))
    }

    @Test
    fun `marquee selection adds to the existing selection and never removes it`() {
        val page = page(
            layer("a", Box(100f, 100f, 200f, 200f)),
            layer("b", Box(400f, 400f, 500f, 500f)),
        )
        assertEquals(
            setOf("outside", "a", "b"),
            Selection.marqueeSelection(page, Box(0f, 0f, 1000f, 1000f), setOf("outside")),
        )
        assertEquals(
            setOf("outside"),
            Selection.marqueeSelection(page, Box(600f, 600f, 700f, 700f), setOf("outside")),
        )
    }

    @Test
    fun `a box touching only the marquee edge is not selected`() {
        val page = page(layer("a", Box(100f, 100f, 200f, 200f)))
        assertEquals(
            emptySet<String>(),
            Selection.marqueeSelection(page, Box(200f, 100f, 300f, 200f)),
        )
    }
}
