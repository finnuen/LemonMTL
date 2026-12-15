package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkupTest {

    @Test
    fun `plain copy strips paired markers`() {
        assertEquals(
            "Open Settings → Pipeline and Archived.",
            plainCopy("Open **Settings → Pipeline** and **Archived**."),
        )
    }

    @Test
    fun `plain copy keeps unmatched markers literal`() {
        assertEquals("Tap **Stop first", plainCopy("Tap **Stop first"))
    }

    @Test
    fun `literal text survives interpolation and plain copy unchanged`() {
        val name = "A**B**C and ****"
        val template = "Open **${literalText(name)}** now."
        assertEquals("Open $name now.", plainCopy(template))
    }

    @Test
    fun `literal text also protects the escape character`() {
        val text = "E${MARKUP_ESCAPE}*F**G"
        assertEquals(text, plainCopy(literalText(text)))
    }
}
