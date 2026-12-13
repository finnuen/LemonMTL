package lemon.mtl.ui.components

import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WordRangeTest {

    @Test
    fun `the caret inside a word takes the whole word`() {
        val text = "hello world"
        // Caret numbers are positions between characters, as the field has them.
        assertEquals(TextRange(6, 11), wordRangeAt(text, 8))
        assertEquals(TextRange(6, 11), wordRangeAt(text, 6))
    }

    @Test
    fun `a caret right after a word still takes it`() {
        // A tap on the right half of a word leaves the caret after it.
        assertEquals(TextRange(0, 5), wordRangeAt("hello world", 5))
        assertEquals(TextRange(6, 11), wordRangeAt("hello world", 11))
    }

    @Test
    fun `a caret on punctuation selects nothing`() {
        // Neither side is a word character, so the tap only places the caret.
        assertNull(wordRangeAt("hello , world", 6))
    }

    @Test
    fun `an apostrophe stays inside the word`() {
        assertEquals(TextRange(0, 5), wordRangeAt("don't stop", 3))
        assertEquals(TextRange(0, 5), wordRangeAt("don\u2019t stop", 2))
    }

    @Test
    fun `punctuation ends the word`() {
        assertEquals(TextRange(0, 5), wordRangeAt("hello, world", 2))
    }

    @Test
    fun `an empty field has no word`() {
        assertNull(wordRangeAt("", 0))
    }

    @Test
    fun `a caret past the end is clamped`() {
        assertEquals(TextRange(6, 11), wordRangeAt("hello world", 99))
        assertEquals(TextRange(0, 5), wordRangeAt("hello world", -3))
    }
}
