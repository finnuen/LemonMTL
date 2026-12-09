package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The numbered name used for a profile (and a project folder) (1.229): the
 * suffix must survive the 60-character cap, or the "unique" name collides with
 * the one it is meant to avoid.
 */
class UniqueNameTest {

    @Test
    fun `a free name is kept`() {
        assertEquals("Profile 4", uniqueName("Profile 4", listOf("Default"), 60))
    }

    @Test
    fun `a taken name gets the next number`() {
        assertEquals("Default (2)", uniqueName("Default", listOf("Default"), 60))
        assertEquals("Default (3)", uniqueName("Default", listOf("Default", "Default (2)"), 60))
    }

    @Test
    fun `the comparison ignores case`() {
        assertEquals("default (2)", uniqueName("default", listOf("Default"), 60))
    }

    @Test
    fun `a full-length name keeps its number inside the cap`() {
        val base = "A".repeat(60)
        val name = uniqueName(base, listOf(base), 60)
        assertEquals(60, name.length)
        assertTrue(name.endsWith(" (2)"))
        assertTrue(name.lowercase() != base.lowercase())
    }

    @Test
    fun `the next number also fits`() {
        val base = "B".repeat(60)
        val taken = listOf(base, "B".repeat(56) + " (2)")
        val name = uniqueName(base, taken, 60)
        assertEquals(60, name.length)
        assertTrue(name.endsWith(" (3)"))
    }
}
