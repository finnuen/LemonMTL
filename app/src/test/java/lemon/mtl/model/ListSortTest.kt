package lemon.mtl.model

import java.io.File
import lemon.mtl.data.ArchiveSort
import lemon.mtl.data.ProjectRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class ListSortTest {

    private fun archived(
        name: String,
        createdAt: Long,
        archivedAt: Long,
        pages: Int = 1,
        translated: Boolean = false,
    ) = ProjectRepository.Archived(
        folder = File(name),
        name = name,
        archivedAt = archivedAt,
        pages = pages,
        translated = translated,
        createdAt = createdAt,
    )

    private val a = archived("alpha", createdAt = 100, archivedAt = 500, pages = 1)
    private val b = archived("Bravo", createdAt = 200, archivedAt = 300, pages = 3, translated = true)
    private val c = archived("charlie", createdAt = 300, archivedAt = 400, pages = 2)

    @Test
    fun `archived date orders use creation and archive stamps separately`() {
        val list = listOf(b, a, c)
        assertEquals(listOf(c, b, a), ArchiveSort.NEWEST.sorted(list))
        assertEquals(listOf(a, b, c), ArchiveSort.OLDEST.sorted(list))
        assertEquals(listOf(a, c, b), ArchiveSort.LAST_ARCHIVED.sorted(list))
    }

    @Test
    fun `archived name and page orders`() {
        val list = listOf(c, a, b)
        assertEquals(listOf(a, b, c), ArchiveSort.NAME_ASC.sorted(list))
        assertEquals(listOf(c, b, a), ArchiveSort.NAME_DESC.sorted(list))
        assertEquals(listOf(b, c, a), ArchiveSort.PAGES_DESC.sorted(list))
        assertEquals(listOf(a, c, b), ArchiveSort.PAGES_ASC.sorted(list))
    }

    @Test
    fun `translated first then newest archived`() {
        val list = listOf(c, a, b)
        assertEquals(listOf(b, a, c), ArchiveSort.TRANSLATED_FIRST.sorted(list))
    }

    @Test
    fun `profile word sort uses counts with name fallback`() {
        val names = listOf("Beta", "alpha", "gamma")
        val words = mapOf("Beta" to 5, "alpha" to 2)
        assertEquals(listOf("alpha", "Beta", "gamma"), InstructionSort.NAME_ASC.sorted(names, words))
        assertEquals(listOf("gamma", "Beta", "alpha"), InstructionSort.NAME_DESC.sorted(names, words))
        assertEquals(listOf("Beta", "alpha", "gamma"), InstructionSort.WORDS_DESC.sorted(names, words))
        assertEquals(listOf("gamma", "alpha", "Beta"), InstructionSort.WORDS_ASC.sorted(names, words))
    }

    @Test
    fun `profile sort ties fall back to name`() {
        val names = listOf("beta", "Alpha")
        val words = mapOf("beta" to 3, "Alpha" to 3)
        assertEquals(listOf("Alpha", "beta"), InstructionSort.WORDS_DESC.sorted(names, words))
        assertEquals(listOf("Alpha", "beta"), InstructionSort.WORDS_ASC.sorted(names, words))
    }

    @Test
    fun `profile creation sort uses timestamps and leaves unknown last`() {
        val names = listOf("Beta", "alpha", "gamma", "unknown")
        val created = mapOf("Beta" to 300L, "alpha" to 100L, "gamma" to 200L)
        assertEquals(
            listOf("Beta", "gamma", "alpha", "unknown"),
            InstructionSort.NEWEST.sorted(names, emptyMap(), created),
        )
        assertEquals(
            listOf("alpha", "gamma", "Beta", "unknown"),
            InstructionSort.OLDEST.sorted(names, emptyMap(), created),
        )
    }

    @Test
    fun `font sort favourites first and name directions`() {
        val fonts = listOf(
            LocalFont("1", "Zeta", "z.ttf"),
            LocalFont("2", "alpha", "a.ttf"),
            LocalFont("3", "Beta", "b.ttf"),
        )
        assertEquals(
            listOf("1", "2", "3"),
            FontSort.FAVOURITES.sorted(fonts, setOf("1")).map { it.id },
        )
        assertEquals(
            listOf("2", "3", "1"),
            FontSort.NAME_ASC.sorted(fonts, setOf("1")).map { it.id },
        )
        assertEquals(
            listOf("1", "3", "2"),
            FontSort.NAME_DESC.sorted(fonts, setOf("1")).map { it.id },
        )
        assertEquals(
            listOf("3", "2", "1"),
            FontSort.NEWLY_ADDED.sorted(fonts, setOf("1")).map { it.id },
        )
    }
}
