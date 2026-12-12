package lemon.mtl.render

import lemon.mtl.render.TextLayoutEngine.HyphenCut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The hyphen rule (1.180, 1.254, 1.294): a long word is cut wherever the line
 * runs out, one letter staying on each side of the mark, and a word takes at
 * most one mark. There is no syllable or contraction rule any more: the box
 * width alone moves the hyphen, so resizing the frame walks it along the word.
 *
 * A trailing `,`/`.`/`!` never counts as a letter to keep, and a word that
 * already carries a dash breaks at that dash with no second mark.
 *
 * The measurement is faked at one unit per character, so the arithmetic is
 * tested without a Paint.
 */
class HyphenTest {

    private val unit: (String) -> Float = { it.length.toFloat() }

    @Test
    fun `the room picks the cut`() {
        // The room is for the whole piece, hyphen included: seven units hold
        // six letters plus the mark.
        assertEquals(HyphenCut(6, true), TextLayoutEngine.hyphenatePrefix("Something", 7f, unit))
        assertEquals(HyphenCut(4, true), TextLayoutEngine.hyphenatePrefix("Something", 5f, unit))
        assertEquals(HyphenCut(2, true), TextLayoutEngine.hyphenatePrefix("Something", 3f, unit))
        // "responsibility" follows its line the same way.
        assertEquals(HyphenCut(10, true), TextLayoutEngine.hyphenatePrefix("responsibility", 11f, unit))
        assertEquals(HyphenCut(8, true), TextLayoutEngine.hyphenatePrefix("responsibility", 9f, unit))
        assertEquals(HyphenCut(6, true), TextLayoutEngine.hyphenatePrefix("responsibility", 7f, unit))
        assertEquals(HyphenCut(4, true), TextLayoutEngine.hyphenatePrefix("responsibility", 5f, unit))
    }

    @Test
    fun `one letter stays on each side`() {
        // Two letters each way is the floor, and a tail that would be shorter
        // takes one letter less rather than refusing the cut.
        assertEquals(HyphenCut(7, true), TextLayoutEngine.hyphenatePrefix("understood", 8f, unit))
        assertEquals(HyphenCut(8, true), TextLayoutEngine.hyphenatePrefix("understood", 10f, unit))
        assertNull(TextLayoutEngine.hyphenatePrefix("Something", 2f, unit))
        assertNull(TextLayoutEngine.hyphenatePrefix("Something", 1f, unit))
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
    fun `any letter is a legal cut`() {
        // No syllable rule: consonant-vowel and vowel-vowel both pass, and the
        // contraction is cut like any other letters.
        assertEquals(HyphenCut(7, true), TextLayoutEngine.hyphenatePrefix("President's", 8f, unit))
        assertEquals(HyphenCut(4, true), TextLayoutEngine.hyphenatePrefix("Families", 5f, unit))
        assertEquals(HyphenCut(5, true), TextLayoutEngine.hyphenatePrefix("aeiouae", 6f, unit))
        assertEquals(HyphenCut(7, true), TextLayoutEngine.hyphenatePrefix("frightening,", 8f, unit))
        assertEquals(HyphenCut(6, true), TextLayoutEngine.hyphenatePrefix("together,", 8f, unit))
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
