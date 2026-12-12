package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class FontStepsTest {

    @Test
    fun `an up step is one point from the whole size`() {
        assertEquals(31f, FontSteps.up(30f))
        // A legacy fractional size is snapped to the nearest point, then stepped.
        assertEquals(27f, FontSteps.up(25.5f))
        assertEquals(26f, FontSteps.up(25.1f))
        assertEquals(27f, FontSteps.up(26f))
    }

    @Test
    fun `a down step is one point from the whole size`() {
        assertEquals(29f, FontSteps.down(30f))
        assertEquals(25f, FontSteps.down(25.5f))
        assertEquals(25f, FontSteps.down(25.9f))
    }

    @Test
    fun `a wider step is the step the caller names`() {
        assertEquals(34f, FontSteps.up(30f, 4))
        assertEquals(26f, FontSteps.down(30f, 4))
    }

    @Test
    fun `the bounds are the control's bounds`() {
        assertEquals(3f, FontSteps.down(3.5f))
        assertEquals(0f, FontSteps.down(0f))
        assertEquals(0f, FontSteps.down(0.4f))
        assertEquals(300f, FontSteps.up(299f))
        assertEquals(300f, FontSteps.up(300f))
    }
}
