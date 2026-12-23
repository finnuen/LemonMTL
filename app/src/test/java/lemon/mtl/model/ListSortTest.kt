package lemon.mtl.model

import java.io.File
import lemon.mtl.data.ArchiveSort
import lemon.mtl.data.TrashSort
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
    fun `translated first puts the finished first`() {
        val list = listOf(c, a, b)
        assertEquals(listOf(b, a, c), ArchiveSort.TRANSLATED_FIRST.sorted(list))
    }

    @Test
    fun `translated last puts the untranslated first`() {
        val list = listOf(b, a, c)
        assertEquals(listOf(a, c, b), ArchiveSort.TRANSLATED_LAST.sorted(list))
    }

    @Test
    fun `archived translated sorts tie by name`() {
        // The archive stamps disagree with the names: zeta is archived newest.
        val zeta = archived("zeta", createdAt = 1, archivedAt = 400)
        val alpha = archived("alpha", createdAt = 2, archivedAt = 100)
        val bravo = archived("Bravo", createdAt = 3, archivedAt = 200, translated = true)
        val list = listOf(zeta, alpha, bravo)
        assertEquals(listOf(bravo, alpha, zeta), ArchiveSort.TRANSLATED_FIRST.sorted(list))
        assertEquals(listOf(alpha, zeta, bravo), ArchiveSort.TRANSLATED_LAST.sorted(list))
    }

    @Test
    fun `trashed translated last ties by name`() {
        fun trashed(name: String, deletedAt: Long, translated: Boolean = false) =
            ProjectRepository.Trashed(
                folder = File(name),
                name = name,
                deletedAt = deletedAt,
                pages = 1,
                translated = translated,
            )
        val x = trashed("x", 100)
        val y = trashed("y", 300, translated = true)
        val z = trashed("z", 200)
        assertEquals(listOf(x, z, y), TrashSort.TRANSLATED_LAST.sorted(listOf(y, x, z)))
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

    @Test
    fun `project sort orders groups by their own dates, names and total pages`() {
        fun group(
            name: String,
            createdAt: Long,
            lastUsedAt: Long = 0,
            pages: Int,
            translated: Boolean = false,
        ) = ProjectGroup(
            folder = File(name),
            name = name,
            translated = translated,
            createdAt = createdAt,
            lastUsedAt = lastUsedAt,
            projectIds = emptyList(),
            pages = pages,
        )
        val a = group("alpha", 100, pages = 1)
        val b = group("Bravo", 200, lastUsedAt = 500, pages = 3)
        val c = group("charlie", 300, lastUsedAt = 400, pages = 2)
        val list = listOf(b, a, c)
        assertEquals(listOf(c, b, a), ProjectSort.NEWEST.sortedGroups(list))
        assertEquals(listOf(a, b, c), ProjectSort.OLDEST.sortedGroups(list))
        assertEquals(listOf(b, c, a), ProjectSort.LAST_OPEN.sortedGroups(list))
        assertEquals(listOf(a, b, c), ProjectSort.NAME_ASC.sortedGroups(list))
        assertEquals(listOf(c, b, a), ProjectSort.NAME_DESC.sortedGroups(list))
        assertEquals(listOf(b, c, a), ProjectSort.PAGES_DESC.sortedGroups(list))
        assertEquals(listOf(a, c, b), ProjectSort.PAGES_ASC.sortedGroups(list))
        val done = group("done", 500, pages = 2, translated = true)
        assertEquals(
            listOf(done, a, b, c),
            ProjectSort.TRANSLATED_FIRST.sortedGroups(listOf(b, a, c, done)),
        )
        assertEquals(
            listOf(a, b, c, done),
            ProjectSort.TRANSLATED_LAST.sortedGroups(listOf(done, b, a, c)),
        )
    }
}
