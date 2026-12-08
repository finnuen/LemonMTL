package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The areas a deleted text box takes with it (1.200). */
class CleanupAreasTest {

    private fun layer(id: String, vararg boxes: Box) = TextLayer(
        id = id,
        box = Box(0f, 0f, 10f, 10f),
        cleanupBoxes = boxes.toList(),
    )

    @Test
    fun `only the deleted layers give up their areas`() {
        val kept = Box(0f, 0f, 5f, 5f)
        val gone = Box(20f, 20f, 40f, 40f)
        val areas = CleanupAreas.forLayers(
            listOf(layer("a", kept), layer("b", gone)),
            setOf("b"),
        )
        assertEquals(listOf(gone), areas)
    }

    @Test
    fun `a repeated area is cleared once`() {
        val box = Box(1f, 2f, 3f, 4f)
        val areas = CleanupAreas.forLayers(
            listOf(layer("a", box, box), layer("b", box)),
            setOf("a", "b"),
        )
        assertEquals(listOf(box), areas)
    }

    @Test
    fun `a box that was never filled carries nothing`() {
        assertTrue(CleanupAreas.forLayers(listOf(layer("a")), setOf("a")).isEmpty())
        assertTrue(CleanupAreas.forLayers(listOf(layer("a")), emptySet()).isEmpty())
    }
}
