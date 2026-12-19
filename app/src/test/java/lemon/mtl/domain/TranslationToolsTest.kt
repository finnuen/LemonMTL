package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.Project
import lemon.mtl.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationToolsTest {
    private fun layer(id: String, source: String, translation: String) = TextLayer(
        id = id,
        box = Box(0f, 0f, 10f, 10f),
        source = source,
        translation = translation,
        breakText = translation,
        breakLines = listOf(translation),
        breakSize = 20f,
    )

    private fun project(): Project = Project(
        id = "p",
        name = "Test",
        createdAt = 0,
        pages = listOf(
            Page(
                id = "pg1",
                label = "1",
                imageFile = "a.png",
                width = 100,
                height = 100,
                text = listOf(layer("t1", "src", "one"), layer("t2", "src2", "")),
            ),
            Page(
                id = "pg2",
                label = "2",
                imageFile = "b.png",
                width = 100,
                height = 100,
                text = listOf(layer("t3", "src3", "two")),
            ),
        ),
    )

    @Test
    fun clearsOnlyTargetPagesAndResetsLineState() {
        val base = project()
        val cleared = base.clearPageTranslations(setOf("pg1"))
        assertEquals("", cleared.pages[0].text[0].translation)
        assertEquals("", cleared.pages[0].text[0].breakText)
        assertTrue(cleared.pages[0].text[0].breakLines.isEmpty())
        assertEquals(0f, cleared.pages[0].text[0].breakSize)
        assertEquals("src", cleared.pages[0].text[0].source)
        assertEquals("two", cleared.pages[1].text[0].translation)
    }

    @Test
    fun noTargetTranslationLeavesProjectUnchanged() {
        val base = project()
        assertEquals(base, base.clearPageTranslations(setOf("missing")))
        assertTrue(base.hasAnyTranslation())
        assertFalse(base.copy(pages = base.pages.map { it.copy(text = emptyList()) }).hasAnyTranslation())
    }
}
