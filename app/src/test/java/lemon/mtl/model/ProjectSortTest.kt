package lemon.mtl.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectSortTest {

    private fun project(
        id: String,
        name: String,
        createdAt: Long,
        pages: Int = 0,
        modifiedAt: Long = 0,
    ) = Project(
        id = id,
        name = name,
        createdAt = createdAt,
        modifiedAt = modifiedAt,
        pages = (1..pages).map { Page("$id-$it", "$it", "$it.png", 100, 200) },
    )

    private val a = project("a", "alpha", 100, pages = 1)
    private val b = project("b", "Bravo", 200, pages = 3)
    private val c = project("c", "charlie", 300, pages = 2)

    @Test
    fun `date orders follow createdAt both ways`() {
        val list = listOf(b, a, c)
        assertEquals(listOf(c, b, a), ProjectSort.NEWEST.sorted(list))
        assertEquals(listOf(a, b, c), ProjectSort.OLDEST.sorted(list))
    }

    @Test
    fun `name orders ignore case`() {
        val list = listOf(c, a, b)
        assertEquals(listOf(a, b, c), ProjectSort.NAME_ASC.sorted(list))
        assertEquals(listOf(c, b, a), ProjectSort.NAME_DESC.sorted(list))
    }

    @Test
    fun `names with numbers sort by value`() {
        val one = project("1", "Chapter 1", 1)
        val two = project("2", "Chapter 2", 2)
        val ten = project("10", "Chapter 10", 10)
        val list = listOf(ten, one, two)
        assertEquals(listOf(one, two, ten), ProjectSort.NAME_ASC.sorted(list))
        assertEquals(listOf(ten, two, one), ProjectSort.NAME_DESC.sorted(list))
    }

    @Test
    fun `page orders put the name first on a tie`() {
        val list = listOf(c, a, b)
        assertEquals(listOf(b, c, a), ProjectSort.PAGES_DESC.sorted(list))
        assertEquals(listOf(a, c, b), ProjectSort.PAGES_ASC.sorted(list))
    }

    @Test
    fun `last modified prefers the stamp and falls back to creation`() {
        val editedOld = project("u", "edited", 100, modifiedAt = 500)
        val newButNeverEdited = project("n", "new", 300)
        val editedNewer = project("v", "newer", 200, modifiedAt = 600)
        val list = listOf(newButNeverEdited, editedOld, editedNewer)
        assertEquals(
            listOf(editedNewer, editedOld, newButNeverEdited),
            ProjectSort.LAST_MODIFIED.sorted(list),
        )
    }

    @Test
    fun `an open stamp alone does not reorder the list`() {
        // lastUsedAt is when a project was opened; only modifiedAt counts.
        val openedRecently = Project(
            id = "o",
            name = "opened",
            createdAt = 100,
            lastUsedAt = 9_000,
            modifiedAt = 400,
        )
        val editedLater = project("e", "edited", 200, modifiedAt = 800)
        assertEquals(
            listOf(editedLater, openedRecently),
            ProjectSort.LAST_MODIFIED.sorted(listOf(openedRecently, editedLater)),
        )
    }

    @Test
    fun `a stored order name still resolves`() {
        // SettingsRepository keeps the name; the enum is the contract.
        assertEquals(ProjectSort.NEWEST, ProjectSort.valueOf(ProjectSort.NEWEST.name))
        assertEquals(ProjectSort.LAST_MODIFIED, ProjectSort.valueOf(ProjectSort.LAST_MODIFIED.name))
        assertEquals(ProjectSort.entries.size, 7)
    }
}
