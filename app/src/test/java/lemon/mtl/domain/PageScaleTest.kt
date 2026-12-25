package lemon.mtl.domain

import lemon.mtl.model.Align
import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.Pt
import lemon.mtl.model.Region
import lemon.mtl.model.RegionKind
import lemon.mtl.model.TextLayer
import lemon.mtl.model.Typography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageScaleTest {

    @Test
    fun `same aspect ratio accepts a proportional resolution change`() {
        assertTrue(PageScale.sameAspect(1000, 1500, 2000, 3000))
        assertTrue(PageScale.sameAspect(1000, 1500, 500, 750))
        assertFalse(PageScale.sameAspect(1000, 1500, 2000, 2900))
        assertFalse(PageScale.sameAspect(0, 1500, 2000, 3000))
    }

    @Test
    fun `scaled multiplies every page-pixel field and keeps text`() {
        val layer = TextLayer(
            id = "tx-1",
            source = "source",
            translation = "translated",
            box = Box(10f, 20f, 110f, 220f),
            maskBox = Box(5f, 10f, 55f, 110f),
            bubbleBox = Box(0f, 0f, 200f, 400f),
            cleanupBoxes = listOf(Box(1f, 2f, 3f, 4f)),
            typography = Typography(size = 24f, sizeOverride = 30f, strokeWidth = 4f, alignment = Align.CENTER),
            breakSize = 18f,
        )
        val page = Page(
            id = "pg-aaaaaaaa",
            label = "1",
            imageFile = "0001-pg-aaaaaaaa.png",
            width = 1000,
            height = 1500,
            cleanupCleared = listOf(Box(10f, 10f, 20f, 20f)),
            regions = listOf(
                Region(
                    id = "rg-1",
                    kind = RegionKind.BUBBLE,
                    box = Box(0f, 0f, 100f, 200f),
                    polygon = listOf(Pt(0f, 0f), Pt(100f, 0f), Pt(100f, 200f)),
                ),
            ),
            text = listOf(layer),
        )

        val scaled = PageScale.scaled(page, 2000, 3000)

        assertEquals(2000, scaled.width)
        assertEquals(3000, scaled.height)
        assertEquals(Box(20f, 40f, 220f, 440f), scaled.text.single().box)
        assertEquals(Box(10f, 20f, 110f, 220f), scaled.text.single().maskBox)
        assertEquals(Box(0f, 0f, 400f, 800f), scaled.text.single().bubbleBox)
        assertEquals(listOf(Box(2f, 4f, 6f, 8f)), scaled.text.single().cleanupBoxes)
        assertEquals(48f, scaled.text.single().typography.size, 0.001f)
        assertEquals(60f, scaled.text.single().typography.sizeOverride, 0.001f)
        assertEquals(8f, scaled.text.single().typography.strokeWidth, 0.001f)
        assertEquals(36f, scaled.text.single().breakSize, 0.001f)
        assertEquals(listOf(Box(20f, 20f, 40f, 40f)), scaled.cleanupCleared)
        assertEquals(Box(0f, 0f, 200f, 400f), scaled.regions.single().box)
        assertEquals(listOf(Pt(0f, 0f), Pt(200f, 0f), Pt(200f, 400f)), scaled.regions.single().polygon)
        assertEquals("translated", scaled.text.single().translation)
    }
}
