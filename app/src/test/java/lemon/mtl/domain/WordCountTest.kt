package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class WordCountTest {

    @Test
    fun `blank text has no words`() {
        assertEquals(0, wordCount(""))
        assertEquals(0, wordCount("   \n\t "))
    }

    @Test
    fun `words are whitespace separated`() {
        assertEquals(3, wordCount("one two three"))
        assertEquals(3, wordCount("one  two\nthree"))
        assertEquals(2, wordCount("  started late  "))
    }

    @Test
    fun `punctuation stays with its word`() {
        assertEquals(2, wordCount("hello, world."))
        assertEquals(3, wordCount("Don't over-explain it."))
    }

    @Test
    fun `text without spaces is one word`() {
        assertEquals(1, wordCount("これは日本語の指示です。"))
    }
}
