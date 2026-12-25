package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FolderLocksTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val sep = File.separator
    private fun folder(path: String) = FOLDER_LOCK_PREFIX + path.replace("/", sep)

    @Test
    fun `equal paths and ancestor paths collide at a path boundary`() {
        assertTrue(lockKeysOverlap(folder("/a/b"), folder("/a/b")))
        assertTrue(lockKeysOverlap(folder("/a/b"), folder("/a/b/c")))
        assertTrue(lockKeysOverlap(folder("/a/b/c"), folder("/a/b")))
        assertFalse("a prefix that is not a whole folder name does not collide", lockKeysOverlap(folder("/a/b"), folder("/a/bc")))
        assertFalse(lockKeysOverlap(folder("/a/b"), folder("/a/c")))
    }

    @Test
    fun `non-folder locks collide only when equal`() {
        assertTrue(lockKeysOverlap("project:p1", "project:p1"))
        assertFalse(lockKeysOverlap("project:p1", "project:p2"))
        assertFalse(lockKeysOverlap("project:p1", folder("/a/b")))
        assertFalse(lockKeysOverlap("profile:general", "profile:general (2)"))
    }

    @Test
    fun `folder locks use normalized paths and show the folder or bin name`() {
        val base = temp.newFolder("locks")
        val a = File(base, "a")
        val normalized = a.toPath().toAbsolutePath().normalize().toString()
        val keys = folderLockKeysFor(listOf(a))
        assertEquals(setOf(FOLDER_LOCK_PREFIX + normalized), keys)
        assertEquals("a", folderLockDisplayName(FOLDER_LOCK_PREFIX + normalized))
        // The same folder spelled with a parent hop produces the same key.
        assertEquals(keys, folderLockKeysFor(listOf(File(base, "a/../a"))))
        assertEquals(
            "Recycle bin",
            folderLockDisplayName(folder("/x/Lemon MTL/Trash/Projects")),
        )
        assertEquals(
            "guidance Recycle bin",
            folderLockDisplayName(folder("/x/Lemon MTL/Trash/Instructions")),
        )
    }
}
