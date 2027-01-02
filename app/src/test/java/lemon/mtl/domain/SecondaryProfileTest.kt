package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SecondaryProfileTest {

    @Test
    fun `matches a profile that starts the project name at a word boundary`() {
        assertEquals(
            "sekai",
            matchingSecondaryProfile("sekai 44 english", listOf("Default", "sekai")),
        )
        assertEquals(
            "Sekai",
            matchingSecondaryProfile("SEKAI 44", listOf("Sekai")),
        )
        assertEquals(
            "one piece",
            matchingSecondaryProfile("one piece 100", listOf("one piece", "one")),
        )
    }

    @Test
    fun `does not match inside a word and never repeats the primary`() {
        assertNull(matchingSecondaryProfile("sekai44", listOf("sekai")))
        assertNull(matchingSecondaryProfile("sekai 44", listOf("sekai"), primary = "sekai"))
        assertNull(matchingSecondaryProfile("other 1", listOf("sekai")))
        assertNull(matchingSecondaryProfile("", listOf("sekai")))
    }

    @Test
    fun `the longest matching profile wins`() {
        assertEquals(
            "sekai 44",
            matchingSecondaryProfile("sekai 44 english", listOf("sekai", "sekai 44")),
        )
    }
}
