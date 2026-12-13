package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** The one rule that turns two guidance profiles into the text a send carries (1.329). */
class CombinedGuidanceTest {

    @Test
    fun `one profile is its own text, rule and all`() {
        assertEquals("Keep honorifics.", combineGuidance("Keep honorifics.", null))
        assertEquals("Keep honorifics.", combineGuidance("Keep honorifics.", ""))
        assertEquals("Keep honorifics.", combineGuidance("Keep honorifics.", "   \n"))
    }

    @Test
    fun `two profiles are joined with a blank line, a rule and a blank line`() {
        assertEquals(
            "Keep honorifics.\n\n---\n\nカタカナは人名で訳す。",
            combineGuidance("Keep honorifics.", "カタカナは人名で訳す。"),
        )
    }

    @Test
    fun `a trailing newline does not put an empty line above the rule`() {
        assertEquals(
            "A\n\n---\n\nB",
            combineGuidance("A\n", "B\n"),
        )
    }

    @Test
    fun `the same text twice is one profile`() {
        assertEquals("A", combineGuidance("A", "A"))
    }

    @Test
    fun `a blank primary leaves the second alone`() {
        assertEquals("B", combineGuidance("", "B"))
        assertEquals("B", combineGuidance("\n\n", "B"))
    }

    @Test
    fun `inner blank lines and spacing are kept`() {
        assertEquals(
            "one\n\ntwo\n\n---\n\nthree",
            combineGuidance("one\n\ntwo", "three"),
        )
    }
}
