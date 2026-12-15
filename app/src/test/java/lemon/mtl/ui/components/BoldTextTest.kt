package lemon.mtl.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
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

    @Test
    fun `annotated string parses markers and preserves existing spans and annotations`() {
        val source = buildAnnotatedString {
            append("Open ")
            withStyle(SpanStyle(color = Color.Red)) {
                append("**Settings → Pipeline**")
            }
            append(" and ")
            pushStringAnnotation("origin", "release")
            append("**Archived**")
            pop()
        }
        val result = boldMarked(source)
        assertEquals("Open Settings → Pipeline and Archived", result.text)
        val red = result.spanStyles.first { it.item.color == Color.Red }
        assertEquals("Settings → Pipeline", result.text.substring(red.start, red.end))
        val bold = result.spanStyles
            .filter { it.item.fontWeight == FontWeight.Bold }
            .map { result.text.substring(it.start, it.end) }
        assertEquals(listOf("Settings → Pipeline", "Archived"), bold)
        val annotation = result.getStringAnnotations("origin", 0, result.length).single()
        assertEquals("Archived", result.text.substring(annotation.start, annotation.end))
    }

    @Test
    fun `annotated string keeps escaped literal asterisks`() {
        val source = buildAnnotatedString {
            append("**${literalText("A**B**C")}**")
        }
        val result = boldMarked(source)
        assertEquals("A**B**C", result.text)
        val bold = result.spanStyles.single { it.item.fontWeight == FontWeight.Bold }
        assertEquals("A**B**C", result.text.substring(bold.start, bold.end))
    }
}
