package lemon.mtl.ai

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A model that echoes the prompt's segment numbers (`5: text`) must not put the
 * number on the page. The separator is only taken when it cannot be a time or a
 * score, which a translation may legitimately start with.
 */
class TranslationReplyTest {

    @Test
    fun anEchoedSegmentNumberIsDropped() {
        assertEquals(
            listOf("Everyone was worried about you.", "Next line"),
            parseTranslations("""["5: Everyone was worried about you.","2: Next line"]""", 2),
        )
    }

    @Test
    fun aFullWidthColonCountsAsTheSeparator() {
        assertEquals("Everyone was worried.", cleanTranslation("5： Everyone was worried."))
    }

    @Test
    fun aTimeIsLeftAlone() {
        assertEquals("5:30 is too early.", cleanTranslation("5:30 is too early."))
        assertEquals("2:1 on that.", cleanTranslation("2:1 on that."))
    }

    @Test
    fun aYearIsNotASegmentNumber() {
        assertEquals("2024: a long year.", cleanTranslation("2024: a long year."))
    }

    @Test
    fun leadingSpaceBeforeTheNumberIsIgnored() {
        assertEquals("Ready.", cleanTranslation("  12: Ready."))
    }

    @Test
    fun aNumberedPlainTextAnswerIsCleanedToo() {
        // The fallback path when the model ignores the JSON request.
        assertEquals(
            listOf("First", "Second"),
            parseTranslations("0: First\n1: Second", 2),
        )
    }

    @Test
    fun ordinaryTextIsUntouched() {
        assertEquals("Hello there.", cleanTranslation("Hello there."))
        assertEquals("", cleanTranslation(""))
    }
}
