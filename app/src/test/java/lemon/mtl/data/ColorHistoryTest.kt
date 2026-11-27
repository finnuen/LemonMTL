package lemon.mtl.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ColorHistoryTest {

    @Test
    fun `a picked colour keeps its alpha and skips the fixed swatches`() {
        val translucent = 0x80D32F2FL
        ColorHistory.remember(translucent)
        assertEquals(translucent, ColorHistory.recent().first())

        // Black and white are always in ColorRow; they are not history.
        ColorHistory.remember(0xFF000000L)
        assertFalse(ColorHistory.recent().contains(0xFF000000L))

        // Fully transparent is the absence of a colour.
        ColorHistory.remember(0x00000000L)
        assertFalse(ColorHistory.recent().contains(0x00000000L))
    }
}
