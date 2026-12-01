package lemon.mtl.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneFilesTest {

    @Test
    fun `a page edge is clamped to what the canvas can allocate`() {
        assertEquals(1, SceneFiles.clampEdge(0))
        assertEquals(1, SceneFiles.clampEdge(-5))
        assertEquals(1125, SceneFiles.clampEdge(1125))
        assertEquals(SceneFiles.MAX_PAGE_EDGE, SceneFiles.clampEdge(60_000))
    }

    @Test
    fun `a decode is sampled down to the target and no further`() {
        assertEquals(1, SceneFiles.sampleSize(1125, 1600, 3000))
        assertEquals(1, SceneFiles.sampleSize(3000, 4000, 3000))
        assertEquals(2, SceneFiles.sampleSize(6000, 8000, 3000))
        assertEquals(4, SceneFiles.sampleSize(12_000, 16_000, 3000))
    }

    @Test
    fun `a stored file name is a bare name`() {
        assertTrue(SceneFiles.isSafe("pg-1.jpg"))
        assertTrue(SceneFiles.isSafe("a..b.png"))
        assertFalse(SceneFiles.isSafe("../x.jpg"))
        assertFalse(SceneFiles.isSafe("dir/x.jpg"))
        assertFalse(SceneFiles.isSafe("dir\\x.jpg"))
        assertFalse(SceneFiles.isSafe(""))
        assertFalse(SceneFiles.isSafe("."))
        assertFalse(SceneFiles.isSafe(".."))
    }
}
