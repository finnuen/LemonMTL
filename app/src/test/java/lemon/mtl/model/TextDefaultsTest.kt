package lemon.mtl.model

import org.junit.Assert.assertEquals
import org.junit.Test

class TextDefaultsTest {

    @Test
    fun `the default style seeds the face along with the ink`() {
        val seeded = Typography().withDefaults(
            TextDefaults(font = "hf:Komika Slick.ttf", color = 0xFF112233, borderWidth = 2f),
        )
        assertEquals("hf:Komika Slick.ttf", seeded.font)
        assertEquals(0xFF112233, seeded.color)
        assertEquals(2f, seeded.strokeWidth)
    }

    @Test
    fun `turning the defaults off leaves the layer's own face`() {
        val kept = Typography(font = "CCWildWords").withDefaults(TextDefaults.Disabled)
        assertEquals("CCWildWords", kept.font)
    }

    @Test
    fun `a blank face in the defaults never erases one`() {
        val kept = Typography(font = "CCWildWords").withDefaults(TextDefaults(font = ""))
        assertEquals("CCWildWords", kept.font)
    }
}
