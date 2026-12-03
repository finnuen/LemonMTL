package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class FontStepsTest {

    @Test
    fun `an up step lands on a whole number at least four away`() {
        assertEquals(34f, FontSteps.up(30f))
        // The auto-fit size can be fractional after a resize; the step resolves
        // it to the next solid number instead of carrying the fraction along.
        assertEquals(30f, FontSteps.up(25.5f))
        assertEquals(30f, FontSteps.up(25.1f))
        assertEquals(30f, FontSteps.up(26f))
    }

    @Test
    fun `a down step also lands on a whole number`() {
        assertEquals(26f, FontSteps.down(30f))
        assertEquals(21f, FontSteps.down(25.5f))
        assertEquals(21f, FontSteps.down(25.9f))
    }

    @Test
    fun `the bounds are the control's bounds`() {
        assertEquals(0f, FontSteps.down(3.5f))
        assertEquals(0f, FontSteps.down(0f))
        assertEquals(300f, FontSteps.up(299f))
        assertEquals(300f, FontSteps.up(300f))
    }
}
