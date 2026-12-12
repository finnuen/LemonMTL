package lemon.mtl.render

import lemon.mtl.render.TextLayoutEngine.HyphenCut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The hyphen rule (1.180, 1.254, 1.289, 1.290): a long word may only be cut on
 * a syllable boundary, keeping at least three letters on each side, and the cut
 * lands as near the word's middle as the room allows. A consonant pair is
 * preferred over a vowel-consonant break, so "responsibility" is
 * "respon-sibility" rather than "responsibi-lity".
 *
 * The letter after the hyphen is a consonant, so vowel-consonant ("Free-dom")
 * and consonant-consonant ("Guar-dian") pass while consonant-vowel
 * ("Presid-ent") and vowel-vowel do not.
 *
 * A trailing `,`/`.`/`'s` never counts as one of those letters, and a word that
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
        // Seven characters fit, but five and five is the middle of the word.
        assertEquals(HyphenCut(5, true), TextLayoutEngine.hyphenatePrefix("understood", 8f, unit))
        assertEquals(HyphenCut(4, true), TextLayoutEngine.hyphenatePrefix("impossible", 5f, unit))
    }

    @Test
    fun `the cut sits near the middle of the word`() {
        // Ten of fourteen letters was "responsibi-lity"; the middle is at
        // seven, and "respon-" is the consonant pair nearest it.
        assertEquals(HyphenCut(6, true), TextLayoutEngine.hyphenatePrefix("responsibility", 11f, unit))
        // "hyphe-nation" is the break nearest the middle here.
        assertEquals(HyphenCut(5, true), TextLayoutEngine.hyphenatePrefix("hyphenation", 8f, unit))
        assertEquals(HyphenCut(4, true), TextLayoutEngine.hyphenatePrefix("together,", 8f, unit))
        assertEquals(HyphenCut(5, true), TextLayoutEngine.hyphenatePrefix("frightening,", 8f, unit))
    }

    @Test
    fun `never cuts inside the first or last letters`() {
        // Two letters before the hyphen is too few.
        assertNull(TextLayoutEngine.hyphenatePrefix("understood", 3f, unit))
        // One letter after it is too few, so the cut moves back.
        assertEquals(HyphenCut(5, true), TextLayoutEngine.hyphenatePrefix("understood", 10f, unit))
        assertEquals(HyphenCut(5, true), TextLayoutEngine.hyphenatePrefix("understand", 9f, unit))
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
    fun `the letter after the hyphen is a consonant`() {
        // Consonant-vowel is refused: "Presid-ent" and "Famil-ies" cannot
        // happen, the cut moves back to the vowel before the consonant.
        assertEquals(HyphenCut(5, true), TextLayoutEngine.hyphenatePrefix("Presiden", 10f, unit))
        assertEquals(HyphenCut(4, true), TextLayoutEngine.hyphenatePrefix("Families", 6f, unit))
        // Vowel-consonant, the ordinary English break.
        assertEquals(HyphenCut(4, true), TextLayoutEngine.hyphenatePrefix("Freedom", 6f, unit))
        // Consonant-consonant, as in "Guar-dian".
        assertEquals(HyphenCut(4, true), TextLayoutEngine.hyphenatePrefix("Guardian", 7f, unit))
        // A word of vowels only has no boundary to cut on.
        assertNull(TextLayoutEngine.hyphenatePrefix("aeiouae", 6f, unit))
    }

    @Test
    fun `a contraction stays on the last piece`() {
        // "President's" measures its letters without the 's, so the cut lands
        // before "dent" rather than on the d-e boundary.
        assertEquals(HyphenCut(5, true), TextLayoutEngine.hyphenatePrefix("President's", 8f, unit))
        assertEquals(HyphenCut(4, true), TextLayoutEngine.hyphenatePrefix("children's", 8f, unit))
    }

    @Test
    fun `trailing punctuation is not a letter to keep`() {
        // "together," used to be cut as "togethe-" / "r," because the comma
        // counted as the second letter after the hyphen.
        // The punctuation stays on the last piece: it travels with the rest.
        assertNull(TextLayoutEngine.hyphenatePrefix("hurt?!", 5f, unit))
    }

    @Test
    fun `a stored hyphen break too short to be current is not reused`() {
        // A crop pinned these lines under an older rule; they are wrapped again.
        org.junit.Assert.assertTrue(
            TextLayoutEngine.staleHyphenBreak(listOf("Mistre-", "ss")),
        )
        org.junit.Assert.assertTrue(
            TextLayoutEngine.staleHyphenBreak(listOf("stoppi-", "ng")),
        )
        // The lines a drag just pinned leave three letters or more, so they are
        // kept: the release must not snap back to an unbroken word (1.292).
        org.junit.Assert.assertFalse(
            TextLayoutEngine.staleHyphenBreak(listOf("respon-", "sibility")),
        )
        org.junit.Assert.assertFalse(
            TextLayoutEngine.staleHyphenBreak(listOf("Rudolf-", "sama,")),
        )
        // Plain lines, and a hyphen with no word continuing below, are kept.
        org.junit.Assert.assertFalse(
            TextLayoutEngine.staleHyphenBreak(listOf("plain lines", "here")),
        )
        org.junit.Assert.assertFalse(
            TextLayoutEngine.staleHyphenBreak(listOf("wait -", "...")),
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

