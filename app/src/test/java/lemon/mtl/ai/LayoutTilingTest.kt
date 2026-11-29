package lemon.mtl.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutTilingTest {

    @Test
    fun aSmallPageIsOneFullPass() {
        val passes = LayoutTiling.passes(800, 600)
        assertEquals(1, passes.size)
        assertTrue(passes.single().full)
        assertEquals(Triple(0, 0, 800), Triple(passes[0].left, passes[0].top, passes[0].width))
    }

    @Test
    fun aTiledPageHasExactlyOneFullPass() {
        val passes = LayoutTiling.passes(1284, 1826)
        assertEquals(7, passes.size)
        val full = passes.filter { it.full }
        assertEquals(1, full.size)
        assertEquals(1284, full.single().width)
        assertEquals(1826, full.single().height)
    }

    @Test
    fun theTopLeftTileIsNotTheFullPass() {
        val passes = LayoutTiling.passes(1284, 1826)
        val topLeftTile = passes.first { it.left == 0 && it.top == 0 && !it.full }
        assertFalse(topLeftTile.full)
        assertTrue(topLeftTile.width < 1284)
        assertTrue(topLeftTile.height < 1826)
    }

    @Test
    fun theMercedesPageUsesSixTilesPlusTheFullPage() {
        val passes = LayoutTiling.passes(1125, 1600)
        assertEquals(7, passes.size)
        assertEquals(6, passes.count { !it.full })
    }
}
