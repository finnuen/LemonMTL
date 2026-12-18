package lemon.mtl.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownBlocksTest {

    @Test
    fun `a bullet keeps its headline and explanation apart`() {
        val blocks = markdownBlocks(
            "- **The mask can be dilated**\n  It grows the hole the fill uses.\n\n" +
                "- **Hayai OCR is back**\n  It batches boxes.",
        )
        assertEquals(2, blocks.size)
        val first = blocks[0] as MarkdownBlock.Bullet
        assertEquals("**The mask can be dilated**", first.headline)
        assertEquals("It grows the hole the fill uses.", first.body)
        val second = blocks[1] as MarkdownBlock.Bullet
        assertEquals("**Hayai OCR is back**", second.headline)
    }

    @Test
    fun `a note without descriptions is still bullets`() {
        val blocks = markdownBlocks("- One\n- Two")
        assertEquals(2, blocks.size)
        assertTrue(blocks.all { it is MarkdownBlock.Bullet && it.body == null })
    }

    @Test
    fun `a version heading is separate from the bullets under it`() {
        val blocks = markdownBlocks("# 1.451\n\n- **A change**\n  Detail.")
        assertEquals(2, blocks.size)
        assertEquals(MarkdownBlock.Heading("1.451"), blocks[0])
        assertTrue(blocks[1] is MarkdownBlock.Bullet)
    }

    @Test
    fun `the checksum and footer are paragraphs, not changes`() {
        val blocks = markdownBlocks(
            "- **A change**\n  Detail.\n\nSHA256: `abc`\nSize: 1 byte\n\nA footer.",
        )
        assertEquals(1, blocks.count { it is MarkdownBlock.Bullet })
        assertTrue(blocks.any { it is MarkdownBlock.Paragraph && it.text.startsWith("SHA256:") })
        assertTrue(blocks.any { it is MarkdownBlock.Paragraph && it.text == "A footer." })
    }
}
