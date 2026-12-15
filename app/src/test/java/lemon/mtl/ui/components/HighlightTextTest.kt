package lemon.mtl.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.em
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightTextTest {

    @Test
    fun `paired backticks are removed and their contents are highlighted`() {
        val result = highlightBackticks(
            "Open `Settings → Pipeline` and `Archived`.",
            Color(0x22A05F00),
        )
        assertEquals("Open Settings → Pipeline and Archived.", result.text)
        assertEquals(2, result.spanStyles.size)
        val spans = result.spanStyles.map { result.text.substring(it.start, it.end) }
        assertEquals(listOf("Settings → Pipeline", "Archived"), spans)
        assertTrue(result.spanStyles.all { it.item.background != Color.Unspecified })
        assertTrue(result.spanStyles.all { it.item.fontFamily == FontFamily.Monospace })
        assertTrue(result.spanStyles.all { it.item.fontSize == 0.85.em })
    }

    @Test
    fun `plain text keeps a single spanless string`() {
        val result = highlightBackticks("No entities here.", Color.Black)
        assertEquals("No entities here.", result.text)
        assertTrue(result.spanStyles.isEmpty())
    }

    @Test
    fun `an unmatched backtick stays literal`() {
        val result = highlightBackticks("Tap `Stop first", Color.Black)
        assertEquals("Tap `Stop first", result.text)
        assertTrue(result.spanStyles.isEmpty())
    }
}
