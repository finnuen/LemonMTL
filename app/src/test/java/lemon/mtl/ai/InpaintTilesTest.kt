package lemon.mtl.ai

import lemon.mtl.model.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InpaintTilesTest {

    /** A mask with one filled rectangle per box. */
    private fun mask(boxes: List<Box>, width: Int, height: Int): Pair<BooleanArray, Labels> {
        val bits = BooleanArray(width * height)
        for (box in boxes) {
            for (y in box.top.toInt() until box.bottom.toInt()) {
                for (x in box.left.toInt() until box.right.toInt()) {
                    bits[y * width + x] = true
                }
            }
        }
        return bits to labelAll(bits, width, height)
    }

    @Test
    fun `two nearby components share one tile`() {
        val width = 1200
        val height = 1200
        val (_, labels) = mask(
            listOf(Box(40f, 40f, 80f, 80f), Box(100f, 40f, 140f, 80f)),
            width,
            height,
        )
        assertEquals(2, labels.components.size)
        val tiles = planTiles(labels.components, 512)
        assertEquals(1, tiles.size)
        assertEquals(2, tiles.single().labels.size)
    }

    @Test
    fun `components in two panels keep two tiles`() {
        val width = 1200
        val height = 1200
        val panels = listOf(
            Box(0f, 0f, 600f, 1200f),
            Box(600f, 0f, 1200f, 1200f),
        )
        // Side by side, so without the panel rule these would merge.
        val (_, labels) = mask(
            listOf(Box(540f, 40f, 570f, 80f), Box(610f, 40f, 640f, 80f)),
            width,
            height,
        )
        assertEquals(2, labels.components.size)
        val tiles = planTiles(labels.components, 512, panels)
        assertEquals(2, tiles.size)
        assertEquals(setOf(0, 1), tiles.map { it.panel }.toSet())
        assertTrue(tiles.all { it.labels.size == 1 })
    }

    @Test
    fun `a component bigger than the model keeps its own tile`() {
        val width = 1600
        val height = 1600
        val (_, labels) = mask(listOf(Box(10f, 10f, 900f, 900f)), width, height)
        val tiles = planTiles(labels.components, 512)
        assertEquals(1, tiles.size)
        assertEquals(890, tiles.single().right - tiles.single().left)
    }

    @Test
    fun `tiles are ordered top to bottom then left to right`() {
        val width = 1400
        val height = 1600
        val (_, labels) = mask(
            listOf(Box(40f, 800f, 80f, 840f), Box(600f, 40f, 640f, 80f), Box(40f, 40f, 80f, 80f)),
            width,
            height,
        )
        val tiles = planTiles(labels.components, 512)
        assertEquals(3, tiles.size)
        assertEquals(listOf(40, 40, 800), tiles.map { it.top })
        assertEquals(listOf(40, 600, 40), tiles.map { it.left })
    }
}
