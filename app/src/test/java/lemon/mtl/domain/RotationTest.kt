package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RotationTest {

    @Test
    fun `normalize wraps negative and over-turn angles`() {
        assertEquals(270f, Rotation.normalize(-90f), 0.01f)
        assertEquals(10f, Rotation.normalize(370f), 0.01f)
        assertEquals(0f, Rotation.normalize(0f), 0.01f)
    }

    @Test
    fun `an angle away from the snap points is kept free`() {
        assertEquals(47f, Rotation.snap(47f), 0.01f)
        assertEquals(83f, Rotation.snap(83f), 0.01f)
        assertEquals(311f, Rotation.snap(311f), 0.01f)
    }

    @Test
    fun `an angle close to a quarter turn snaps onto it`() {
        assertEquals(0f, Rotation.snap(3f), 0.01f)
        assertEquals(0f, Rotation.snap(-2f), 0.01f)
        assertEquals(90f, Rotation.snap(88f), 0.01f)
        assertEquals(90f, Rotation.snap(86.5f), 0.01f)
        assertEquals(180f, Rotation.snap(183f), 0.01f)
        assertEquals(270f, Rotation.snap(267f), 0.01f)
    }

    @Test
    fun `the snap reaches across zero`() {
        assertEquals(0f, Rotation.snap(358f), 0.01f)
        assertEquals(0f, Rotation.snap(357.5f), 0.01f)
    }

    @Test
    fun `turning a point a quarter turn swaps its axes`() {
        // Ten pixels right of the centre becomes ten pixels below it.
        val turned = Rotation.point(110f, 50f, 100f, 50f, 90f)
        assertEquals(100f, turned.x, 0.01f)
        assertEquals(60f, turned.y, 0.01f)
    }

    @Test
    fun `isQuarter recognises only square-on angles`() {
        assertTrue(Rotation.isQuarter(90f))
        assertTrue(Rotation.isQuarter(-180f))
        assertFalse(Rotation.isQuarter(89f))
        assertFalse(Rotation.isQuarter(45f))
    }
}
