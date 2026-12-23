package lemon.mtl.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectSortTest {

    private fun project(
        id: String,
        name: String,
        createdAt: Long,
        pages: Int = 0,
        lastUsedAt: Long = 0,
        translated: Boolean = false,
    ) = Project(
        id = id,
        name = name,
        createdAt = createdAt,
        lastUsedAt = lastUsedAt,
        translated = translated,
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
    fun `last open prefers the stamp and falls back to creation`() {
        val openedOld = project("u", "opened", 100, lastUsedAt = 500)
        val newButNeverOpened = project("n", "new", 300)
        val openedNewer = project("v", "newer", 200, lastUsedAt = 600)
        val list = listOf(newButNeverOpened, openedOld, openedNewer)
        assertEquals(
            listOf(openedNewer, openedOld, newButNeverOpened),
            ProjectSort.LAST_OPEN.sorted(list),
        )
    }

    @Test
    fun `opening a project moves it to the top`() {
        // The stamp is the open time, so merely reading a project reorders it -
        // that is why this order is an option and not the default.
        val read = project("r", "read", 100, lastUsedAt = 9_000)
        val writtenLater = project("w", "written", 800)
        assertEquals(
            listOf(read, writtenLater),
            ProjectSort.LAST_OPEN.sorted(listOf(writtenLater, read)),
        )
    }

    @Test
    fun `equal dates tie by name`() {
        val zed = project("z", "zed", 100)
        val abe = project("a", "abe", 100)
        assertEquals(listOf(abe, zed), ProjectSort.NEWEST.sorted(listOf(zed, abe)))
    }

    @Test
    fun `translated first ties by name`() {
        val done = project("d", "done", 500, translated = true)
        // The stamps disagree with the names on purpose: open is older than new.
        val open = project("o", "open", 400)
        val new = project("n", "new", 300)
        assertEquals(
            listOf(done, new, open),
            ProjectSort.TRANSLATED_FIRST.sorted(listOf(open, done, new)),
        )
    }

    @Test
    fun `translated last ties by name`() {
        val done = project("d", "done", 500, translated = true)
        val open = project("o", "open", 400)
        val new = project("n", "new", 300)
        assertEquals(
            listOf(new, open, done),
            ProjectSort.TRANSLATED_LAST.sorted(listOf(done, open, new)),
        )
    }

    @Test
    fun `a stored order name still resolves`() {
        // SettingsRepository keeps the name; the enum is the contract.
        assertEquals(ProjectSort.NEWEST, ProjectSort.valueOf(ProjectSort.NEWEST.name))
        assertEquals(ProjectSort.LAST_OPEN, ProjectSort.valueOf(ProjectSort.LAST_OPEN.name))
        assertEquals(ProjectSort.entries.size, 9)
    }
}
