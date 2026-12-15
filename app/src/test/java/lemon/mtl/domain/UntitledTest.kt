package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class UntitledTest {

    @Test
    fun `the first import is one`() {
        assertEquals(1, Untitled.next(0, emptyList()))
    }

    @Test
    fun `the counter moves forward even with nothing on disk`() {
        assertEquals(8, Untitled.next(7, listOf("aoi 3", "04-old")))
    }

    @Test
    fun `a wiped counter cannot reuse a name on disk`() {
        assertEquals(4, Untitled.next(0, listOf("untitled 1", "Untitled 3", "untitled 2")))
    }

    @Test
    fun `a renamed project does not hold the number back`() {
        assertEquals(3, Untitled.next(2, listOf("Chapter One")))
    }

    @Test
    fun `similar names are not counted`() {
        assertEquals(
            1,
            Untitled.next(0, listOf("untitled", "untitled 1 extra", "my untitled 4", "untitled x")),
        )
    }

    @Test
    fun `the first profile with no project is untitled one`() {
        assertEquals("untitled 1", Untitled.profileName(0, emptyList()))
    }

    @Test
    fun `a profile name moves past the ones on disk`() {
        assertEquals(
            "untitled 4",
            Untitled.profileName(0, listOf("untitled 1", "Untitled 3", "Default")),
        )
    }

    @Test
    fun `the profile counter keeps a deleted number from coming back`() {
        assertEquals("untitled 3", Untitled.profileName(2, emptyList()))
        assertEquals("untitled 5", Untitled.profileName(4, listOf("untitled 1", "untitled 4")))
    }

    @Test
    fun `deleting every profile puts the replacement past all of them`() {
        assertEquals("untitled 5", Untitled.profileName(4, listOf("Default", "untitled 3")))
        assertEquals("untitled 2", Untitled.profileName(1, listOf("untitled 1")))
    }

    @Test
    fun `a profile name is read back as its number`() {
        assertEquals(3, Untitled.numberOf("untitled 3"))
        assertEquals(2, Untitled.numberOf(" Untitled 2 "))
        assertEquals(null, Untitled.numberOf("my untitled 4"))
        assertEquals(null, Untitled.numberOf("Default"))
    }
}
