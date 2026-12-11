package lemon.mtl.render

import lemon.mtl.render.TextLayoutEngine.HyphenCut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The hyphen rule (1.180, 1.254): a long word may only be cut where at least
 * three letters stay before the hyphen and two after it, so "understood"
 * becomes "under-" / "stood" and never "u-nderstood" or "understoo-d".
 *
 * A trailing `,`/`.` never counts as one of those letters, and a word that
 * already carries a dash breaks at that dash with no second mark.
 *
 * The measurement is faked at one unit per character, so the arithmetic is
 * tested without a Paint.
 */
class HyphenTest {

    private val unit: (String) -> Float = { it.length.toFloat() }

    @Test
    fun `cuts where the room allows and the limits permit`() {
        // The room is for the whole piece, hyphen included: six units hold
        // "under-" (five letters plus the mark).
        assertEquals(HyphenCut(5, true), TextLayoutEngine.hyphenatePrefix("understood", 6f, unit))
        assertEquals(HyphenCut(7, true), TextLayoutEngine.hyphenatePrefix("understood", 8f, unit))
        assertEquals(HyphenCut(4, true), TextLayoutEngine.hyphenatePrefix("impossible", 5f, unit))
    }

    @Test
    fun `never cuts inside the first or last letters`() {
        // Two letters before the hyphen is too few.
        assertNull(TextLayoutEngine.hyphenatePrefix("understood", 3f, unit))
        // One letter left after the hyphen is too few.
        assertNull(TextLayoutEngine.hyphenatePrefix("understood", 10f, unit))
    }

    @Test
    fun `leaves short words whole`() {
        assertNull(TextLayoutEngine.hyphenatePrefix("cat", 3f, unit))
        assertNull(TextLayoutEngine.hyphenatePrefix("even!", 4f, unit))
    }

    @Test
    fun `no room is no cut`() {
        assertNull(TextLayoutEngine.hyphenatePrefix("understood", 0f, unit))
        assertNull(TextLayoutEngine.hyphenatePrefix("understood", -4f, unit))
    }

    @Test
    fun `trailing punctuation is not a letter to keep`() {
        // "together," used to be cut as "togethe-" / "r," because the comma
        // counted as the second letter after the hyphen.
        assertNull(TextLayoutEngine.hyphenatePrefix("together,", 8f, unit))
        // A word whose letters are too few is not hyphenated because of its
        // punctuation either - "hurt?!" is "hurt".
        assertNull(TextLayoutEngine.hyphenatePrefix("hurt?!", 5f, unit))
        // The punctuation stays on the last piece: "frightening," is cut on
        // its letters alone and the comma travels with "ening,".
        assertEquals(
            HyphenCut(7, true),
            TextLayoutEngine.hyphenatePrefix("frightening,", 8f, unit),
        )
    }

    @Test
    fun `a word's own dash is the break`() {
        // "Rudolf-sama," breaks after its dash and the rest moves whole, with
        // no second mark added.
        assertEquals(
            HyphenCut(7, false),
            TextLayoutEngine.hyphenatePrefix("Rudolf-sama,", 7f, unit),
        )
        assertEquals(
            HyphenCut(9, false),
            TextLayoutEngine.hyphenatePrefix("state-of-the-art", 9f, unit),
        )
        // The last dash that fits is the one used.
        assertEquals(
            HyphenCut(6, false),
            TextLayoutEngine.hyphenatePrefix("state-of-the-art", 6f, unit),
        )
        // A dash prefix that does not fit is not cut around: the word moves
        // whole rather than leaving "Rudol" / "f-sama".
        assertNull(TextLayoutEngine.hyphenatePrefix("Rudolf-sama,", 6f, unit))
    }
}
