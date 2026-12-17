package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TextReplaceTest {

    @Test
    fun `replaces every literal occurrence and counts them`() {
        val result = replaceOccurrences("Aoi met Aoi again", "Aoi", "Mio", ignoreCase = false)
        assertEquals("Mio met Mio again", result.text)
        assertEquals(2, result.count)
    }

    @Test
    fun `case insensitive matches keep the replacement verbatim`() {
        val result = replaceOccurrences("Aoi and AOI", "aoi", "Mio", ignoreCase = true)
        assertEquals("Mio and Mio", result.text)
        assertEquals(2, result.count)
    }

    @Test
    fun `special regex characters are literal`() {
        val result = replaceOccurrences("a+b and a+b", "a+b", "x$", ignoreCase = false)
        assertEquals("x$ and x$", result.text)
        assertEquals(2, result.count)
    }

    @Test
    fun `no match leaves the text untouched`() {
        val result = replaceOccurrences("Aoi", "Mio", "Rin", ignoreCase = false)
        assertEquals("Aoi", result.text)
        assertEquals(0, result.count)
    }

    @Test
    fun `an empty find is a no-op`() {
        val result = replaceOccurrences("Aoi", "", "Rin", ignoreCase = false)
        assertEquals("Aoi", result.text)
        assertEquals(0, result.count)
    }

    @Test
    fun `deleting a match replaces it with nothing`() {
        val result = replaceOccurrences("aa b aa", "aa", "", ignoreCase = false)
        assertEquals(" b ", result.text)
        assertEquals(2, result.count)
    }
}
