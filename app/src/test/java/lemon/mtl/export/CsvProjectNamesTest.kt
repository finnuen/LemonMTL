package lemon.mtl.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvProjectNamesTest {
    @Test
    fun `root projects keep their own name and only match the bare filename`() {
        assertEquals("chapter 1", csvProjectBaseName("chapter 1", null))
        assertEquals("chapter 1", csvProjectBaseName("chapter 1", ""))
        assertTrue(csvNameMatchesProject("chapter 1", "chapter 1", null))
        assertFalse(csvNameMatchesProject("Title -- chapter 1", "chapter 1", null))
    }

    @Test
    fun `grouped projects prefix their group name and accept both forms`() {
        assertEquals("Title -- chapter 1", csvProjectBaseName("chapter 1", "Title"))
        assertTrue(csvNameMatchesProject("Title -- chapter 1", "chapter 1", "Title"))
        assertTrue(csvNameMatchesProject("Title -- chapter 1", "Chapter 1", "Title"))
        assertTrue(csvNameMatchesProject("Title -- chapter 1", "chapter 1", "title"))
        assertTrue(csvNameMatchesProject("chapter 1", "chapter 1", "Title"))
    }

    @Test
    fun `another group prefix does not match`() {
        assertFalse(csvNameMatchesProject("Other -- chapter 1", "chapter 1", "Title"))
        assertFalse(csvNameMatchesProject("Title -- chapter 1", "chapter 1", "Other"))
        assertFalse(csvNameMatchesProject("chapter 1", "chapter 2", "Title"))
    }

    @Test
    fun `double hyphen separates group and project boundaries`() {
        val shortFirst = csvProjectBaseName("B C", "A")
        val shortSecond = csvProjectBaseName("C", "A B")
        assertEquals("A -- B C", shortFirst)
        assertEquals("A B -- C", shortSecond)
        assertNotEquals(shortFirst, shortSecond)
    }

    @Test
    fun `invalid filename characters and spaces are compared file-safely`() {
        assertTrue(csvNameMatchesProject("My: Group -- chapter 1", "chapter 1", "My: Group"))
        assertTrue(csvNameMatchesProject("My_ Group -- chapter 1", "chapter 1", "My: Group"))
        assertTrue(csvNameMatchesProject("Title -- chapter. 1", "chapter. 1", "Title"))
        assertTrue(csvNameMatchesProject("Title -- chapter 1.", "chapter 1", "Title"))
    }
}
