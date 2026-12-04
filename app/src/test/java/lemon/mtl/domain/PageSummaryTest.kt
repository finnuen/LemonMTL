package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Test

class PageSummaryTest {

    private fun page(vararg translations: String?, cleanup: Boolean = false) = Page(
        id = "p",
        label = "1",
        imageFile = "1.png",
        width = 100,
        height = 200,
        cleanupFile = if (cleanup) "cleanup.png" else null,
        text = translations.mapIndexed { index, translation ->
            TextLayer(
                id = "t$index",
                box = Box(0f, 0f, 10f, 10f),
                translation = translation ?: "",
            )
        },
    )

    @Test
    fun `all translated shows translated and cleanup`() {
        assertEquals(
            "2 text layers · Translated · Cleanup layer",
            pageLayerSummary(page("one", "two", cleanup = true)),
        )
    }

    @Test
    fun `one translated shows partially translated`() {
        assertEquals(
            "2 text layers · Partially translated",
            pageLayerSummary(page("one", "")),
        )
    }

    @Test
    fun `a blank translation does not count`() {
        assertEquals(
            "2 text layers · Partially translated",
            pageLayerSummary(page("one", "   ")),
        )
    }

    @Test
    fun `no translated text has no status`() {
        assertEquals("2 text layers", pageLayerSummary(page("", "")))
    }

    @Test
    fun `a page with no text still names its cleanup`() {
        assertEquals("0 text layers · Cleanup layer", pageLayerSummary(page(cleanup = true)))
    }

    @Test
    fun `a page with no text or cleanup`() {
        assertEquals("0 text layers", pageLayerSummary(page()))
    }
}
