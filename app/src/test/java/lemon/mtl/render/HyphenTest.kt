package lemon.mtl.render

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The hyphen rule (1.180): a long word may only be cut where at least three
 * letters stay before the hyphen and two after it, so "understood" becomes
 * "under-" / "stood" and never "u-nderstood" or "understoo-d".
 *
 * The measurement is faked at one unit per character, so the arithmetic is
 * tested without a Paint.
 */
class HyphenTest {

    private val unit: (String) -> Float = { it.length.toFloat() }

    @Test
    fun `cuts where the room allows and the limits permit`() {
        assertEquals(5, TextLayoutEngine.hyphenatePrefix("understood", 5f, unit))
        assertEquals(7, TextLayoutEngine.hyphenatePrefix("understood", 7f, unit))
        assertEquals(4, TextLayoutEngine.hyphenatePrefix("impossible", 4f, unit))
    }

    @Test
    fun `never cuts inside the first or last letters`() {
        // Two letters before the hyphen is too few.
        assertEquals(0, TextLayoutEngine.hyphenatePrefix("understood", 2f, unit))
        // One letter left after the hyphen is too few.
        assertEquals(0, TextLayoutEngine.hyphenatePrefix("understood", 9f, unit))
    }

    @Test
    fun `leaves short words whole`() {
        assertEquals(0, TextLayoutEngine.hyphenatePrefix("cat", 2f, unit))
        assertEquals(0, TextLayoutEngine.hyphenatePrefix("even!", 3f, unit))
    }

    @Test
    fun `no room is no cut`() {
        assertEquals(0, TextLayoutEngine.hyphenatePrefix("understood", 0f, unit))
        assertEquals(0, TextLayoutEngine.hyphenatePrefix("understood", -4f, unit))
    }
}
