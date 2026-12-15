package lemon.mtl.ui.components

import androidx.compose.ui.text.font.FontWeight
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
}
