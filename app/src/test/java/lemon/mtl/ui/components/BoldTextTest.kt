package lemon.mtl.ui.components

import androidx.compose.ui.text.font.FontWeight
import lemon.mtl.domain.literalText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoldTextTest {

    @Test
    fun `paired double asterisks are removed and their contents are bold`() {
        val result = boldMarked("Open **Settings → Pipeline** and **Archived**.")
        assertEquals("Open Settings → Pipeline and Archived.", result.text)
        assertEquals(2, result.spanStyles.size)
        val spans = result.spanStyles.map { result.text.substring(it.start, it.end) }
        assertEquals(listOf("Settings → Pipeline", "Archived"), spans)
        assertTrue(result.spanStyles.all { it.item.fontWeight == FontWeight.Bold })
    }

    @Test
    fun `plain text keeps a single spanless string`() {
        val result = boldMarked("No entities here.")
        assertEquals("No entities here.", result.text)
        assertTrue(result.spanStyles.isEmpty())
    }

    @Test
    fun `an unmatched marker stays literal`() {
        val result = boldMarked("Tap **Stop first")
        assertEquals("Tap **Stop first", result.text)
        assertTrue(result.spanStyles.isEmpty())
    }

    @Test
    fun `literal user text keeps its asterisks inside a bold template`() {
        val name = "A**B**C"
        val result = boldMarked("Open **${literalText(name)}** now.")
        assertEquals("Open $name now.", result.text)
        assertEquals(1, result.spanStyles.size)
        val span = result.spanStyles.single()
        assertEquals(name, result.text.substring(span.start, span.end))
    }

    @Test
    fun `literal text alone is not parsed as a marker`() {
        val result = boldMarked(literalText("**not bold** and ****"))
        assertEquals("**not bold** and ****", result.text)
        assertTrue(result.spanStyles.isEmpty())
    }
}
