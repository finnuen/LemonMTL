package lemon.mtl.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ids projects store must keep resolving now that no face is bundled: each
 * one names its file in koharu's dataset, and two ids may not share a face.
 */
class FontsTest {

    @Test
    fun `every labelled face except System has a dataset file`() {
        val labelled = Fonts.LABELS.keys - Fonts.SYSTEM
        assertEquals(labelled, Fonts.REMOTE.keys)
    }

    @Test
    fun `no two ids point at the same file`() {
        assertEquals(Fonts.REMOTE.size, Fonts.REMOTE.values.toSet().size)
    }

    @Test
    fun `the fallback chain starts with the default face and ends with the system`() {
        assertEquals(Fonts.CCWILDWORDS_LOWER, Fonts.STACK.first())
        assertEquals(Fonts.SYSTEM, Fonts.STACK.last())
        assertEquals(Fonts.STACK.size, Fonts.STACK.toSet().size)
    }

    @Test
    fun `every dataset file is one of the faces the dataset actually lists`() {
        val listed = FontLibraryFiles()
        assertTrue("font_catalog.json was not found from the test's working directory", listed.isNotEmpty())
        Fonts.REMOTE.forEach { (id, file) ->
            assertTrue("$id -> $file is not in font_catalog.json", file in listed)
        }
    }

    /** The file names in the bundled index, read straight from the source tree. */
    private fun FontLibraryFiles(): Set<String> {
        val candidates = listOf(
            java.io.File("src/main/assets/font_catalog.json"),
            java.io.File("app/src/main/assets/font_catalog.json"),
        )
        val path = candidates.firstOrNull { it.isFile } ?: return emptySet()
        return Regex("\"file\":\"([^\"]+)\"").findAll(path.readText())
            .map { it.groupValues[1] }
            .toSet()
    }
}
