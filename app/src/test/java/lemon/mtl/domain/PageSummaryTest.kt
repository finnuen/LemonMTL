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
    fun `the size line names the resolution first and then the layers`() {
        assertEquals("100 × 200 · 2 text layers", pageSizeSummary(page("one", "two")))
    }

    @Test
    fun `a page with no text still counts zero layers`() {
        assertEquals("100 × 200 · 0 text layers", pageSizeSummary(page()))
    }

    @Test
    fun `all translated shows translated and cleanup`() {
        assertEquals(
            "Translated · Cleanup layer",
            pageLayerSummary(page("one", "two", cleanup = true)),
        )
    }

    @Test
    fun `one translated shows partially translated`() {
        assertEquals(
            "Partially translated",
            pageLayerSummary(page("one", "")),
        )
    }

    @Test
    fun `a blank translation does not count`() {
        assertEquals(
            "Partially translated",
            pageLayerSummary(page("one", "   ")),
        )
    }

    @Test
    fun `no translated text has no status`() {
        assertEquals("", pageLayerSummary(page("", "")))
    }

    @Test
    fun `a page with no text still names its cleanup`() {
        assertEquals("Cleanup layer", pageLayerSummary(page(cleanup = true)))
    }

    @Test
    fun `a page with no text or cleanup has no second line`() {
        assertEquals("", pageLayerSummary(page()))
    }
}
