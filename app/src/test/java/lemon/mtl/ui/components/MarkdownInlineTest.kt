package lemon.mtl.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownInlineTest {

    @Test
    fun `code inside a bold headline is rendered as code inside bold`() {
        val result = markdownInline(
            "**Every dialog puts `Cancel` on the right**",
            primary = Color.Black,
            codeBackground = Color.Gray,
        )
        assertEquals("Every dialog puts Cancel on the right", result.text)
        val bold = result.spanStyles.filter { it.item.fontWeight == FontWeight.Bold }
        assertEquals(1, bold.size)
        assertEquals(0, bold.single().start)
        assertEquals(result.length, bold.single().end)
        val code = result.spanStyles.first { it.item.fontFamily == FontFamily.Monospace }
        assertEquals("Cancel", result.text.substring(code.start, code.end))
    }

    @Test
    fun `links still render and can contain bold text`() {
        val result = markdownInline(
            "[**release page**](https://example.com)",
            primary = Color.Blue,
            codeBackground = Color.Gray,
        )
        assertEquals("release page", result.text)
        assertTrue(result.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        val link = result.getLinkAnnotations(0, result.length).single().item as LinkAnnotation.Url
        assertEquals("https://example.com", link.url)
    }

    @Test
    fun `brackets followed later by parentheses stay literal text`() {
        val result = markdownInline(
            "See [the docs] at (https://example.com)",
            primary = Color.Blue,
            codeBackground = Color.Gray,
        )
        assertEquals("See [the docs] at (https://example.com)", result.text)
        assertTrue(result.getLinkAnnotations(0, result.length).isEmpty())
    }
}
