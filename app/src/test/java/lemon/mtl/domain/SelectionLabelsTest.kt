package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SelectionLabelsTest {

    @Test
    fun `the translation names the box`() {
        assertEquals("Pencil", textBoxLabel("Pencil", "鉛筆", 0))
    }

    @Test
    fun `an untranslated box falls back to its source`() {
        assertEquals("鉛筆", textBoxLabel("", " 鉛筆 ", 0))
    }

    @Test
    fun `a blank box is named by its place on the page`() {
        assertEquals("Text box 3", textBoxLabel("", "", 2))
    }

    @Test
    fun `a newline becomes one line, and a long line is cut`() {
        assertEquals("line one line two", textBoxLabel("line one\nline two", "", 0))
        val long = textBoxLabel("a".repeat(100), "", 0)
        assertEquals(28, long.length)
        assertEquals("…", long.takeLast(1))
    }
}
