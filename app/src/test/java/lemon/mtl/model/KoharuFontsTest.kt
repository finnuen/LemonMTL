package lemon.mtl.model

import org.junit.Assert.assertEquals
import org.junit.Test

class KoharuFontsTest {

    @Test
    fun `the lower wild words family keeps its own name`() {
        // Mapping it to CCWildWords made koharu draw the upper face, and the app
        // read the family back as CCWildWords as well.
        assertEquals("CCWildWordsLower", KoharuFonts.toKoharu(Fonts.CCWILDWORDS_LOWER).family)
        assertEquals(
            Fonts.CCWILDWORDS_LOWER,
            KoharuFonts.resolve("CCWildWordsLower", null, null, "Hello"),
        )
    }

    @Test
    fun `the upper family still resolves to its faces`() {
        assertEquals("CCWildWords", KoharuFonts.toKoharu(Fonts.CCWILDWORDS).family)
        assertEquals(Fonts.CCWILDWORDS, KoharuFonts.resolve("CCWildWords", null, null, "Hello"))
        assertEquals(Fonts.CCWILDWORDS_BOLD, KoharuFonts.resolve("CCWildWords", 700, null, "Hello"))
        assertEquals(Fonts.CCWILDWORDS_ITALIC, KoharuFonts.resolve("CCWildWords", null, true, "Hello"))
    }
}
