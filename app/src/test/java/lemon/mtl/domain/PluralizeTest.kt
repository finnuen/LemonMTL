package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class PluralizeTest {

    @Test
    fun `singular for one, plural for the rest`() {
        assertEquals("0 pages", pluralize(0, "page"))
        assertEquals("1 page", pluralize(1, "page"))
        assertEquals("2 pages", pluralize(2, "page"))
    }

    @Test
    fun `an irregular plural is used as given`() {
        assertEquals("1 text box", pluralize(1, "text box", "text boxes"))
        assertEquals("3 text boxes", pluralize(3, "text box", "text boxes"))
    }
}
