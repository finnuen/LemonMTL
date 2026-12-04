package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class FontStepsTest {

    @Test
    fun `an up step is four points from the whole size`() {
        assertEquals(34f, FontSteps.up(30f))
        // A legacy fractional size is snapped to the nearest point, then stepped.
        assertEquals(30f, FontSteps.up(25.5f))
        assertEquals(29f, FontSteps.up(25.1f))
        assertEquals(30f, FontSteps.up(26f))
    }

    @Test
    fun `a down step is four points from the whole size`() {
        assertEquals(26f, FontSteps.down(30f))
        assertEquals(22f, FontSteps.down(25.5f))
        assertEquals(22f, FontSteps.down(25.9f))
    }

    @Test
    fun `the bounds are the control's bounds`() {
        assertEquals(0f, FontSteps.down(3.5f))
        assertEquals(0f, FontSteps.down(0f))
        assertEquals(300f, FontSteps.up(299f))
        assertEquals(300f, FontSteps.up(300f))
    }
}
