package lemon.mtl.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The atomic guidance copy (1.230): a missing file lands under its real name,
 * an existing public copy is left alone, and a file that cannot be written is
 * reported rather than half-created.
 */
class InstructionCopyTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun source(vararg names: String): File = temp.newFolder("private").apply {
        names.forEach { name -> File(this, name).writeText("text-$name") }
    }

    @Test
    fun `a missing file is copied`() {
        val source = source("A.txt")
        val target = temp.newFolder("public")
        val pending = InstructionCopy.copyMissing(source, target, attempts = 1)
        assertEquals(emptyList<String>(), pending)
        assertEquals("text-A.txt", File(target, "A.txt").readText())
    }

    @Test
    fun `an existing public file is not overwritten`() {
        val source = source("A.txt")
        val target = temp.newFolder("public").apply { File(this, "A.txt").writeText("old") }
        val pending = InstructionCopy.copyMissing(source, target, attempts = 1)
        assertEquals(emptyList<String>(), pending)
        assertEquals("old", File(target, "A.txt").readText())
    }

    @Test
    fun `only txt files are copied`() {
        val source = source("A.txt", "notes.md")
        val target = temp.newFolder("public")
        InstructionCopy.copyMissing(source, target, attempts = 1)
        assertTrue(File(target, "A.txt").isFile)
        assertFalse(File(target, "notes.md").exists())
    }

    @Test
    fun `a folder that cannot be made leaves every file pending`() {
        val source = source("A.txt", "B.txt")
        val target = temp.newFile("not-a-folder")
        val pending = InstructionCopy.copyMissing(source, target, attempts = 1)
        assertEquals(listOf("A.txt", "B.txt"), pending)
    }

    @Test
    fun `a stale part file is removed`() {
        val source = source("A.txt")
        val target = temp.newFolder("public").apply { File(this, "B.txt.part").writeText("x") }
        InstructionCopy.copyMissing(source, target, attempts = 1)
        assertFalse(File(target, "B.txt.part").exists())
        assertTrue(File(target, "A.txt").isFile)
    }
}
