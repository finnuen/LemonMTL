package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.Fonts
import lemon.mtl.model.Page
import lemon.mtl.model.Project
import lemon.mtl.model.TextLayer
import lemon.mtl.model.Typography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FindReplaceProjectTest {

    private fun layer(
        id: String,
        source: String,
        translation: String,
        font: String = Fonts.CCWILDWORDS,
    ) = TextLayer(
        id = id,
        source = source,
        translation = translation,
        box = Box(10f, 10f, 200f, 120f),
        typography = Typography(font = font),
    )

    private fun project(vararg layers: TextLayer) = Project(
        id = "p",
        name = "book",
        createdAt = 0,
        pages = listOf(
            Page(
                id = "page",
                label = "1",
                imageFile = "page.png",
                width = 800,
                height = 1200,
                text = layers.toList(),
            ),
        ),
    )

    @Test
    fun `translation scope replaces only translation and trims it`() {
        val input = project(layer("a", "Manga", "Member"), layer("b", "M", "My M"))
        val trimmed = mutableListOf<Pair<String, Set<String>>>()
        val result = replaceProjectText(
            input, "M", "N", caseSensitive = false,
            scope = ReplaceScope.TRANSLATION, wordOnly = true,
        ) { page, ids ->
            trimmed += page.id to ids
            page
        }
        assertEquals(1, result.replaced)
        assertEquals(listOf("page" to setOf("b")), trimmed)
        val layers = result.project.pages.single().text
        assertEquals("Manga", layers[0].source)
        assertEquals("Member", layers[0].translation)
        assertEquals("M", layers[1].source)
        assertEquals("My N", layers[1].translation)
    }

    @Test
    fun `source-only replacement never trims`() {
        val input = project(layer("a", "My M", "Member"))
        var trimCalls = 0
        val result = replaceProjectText(
            input, "M", "N", caseSensitive = false,
            scope = ReplaceScope.SOURCE, wordOnly = true,
        ) { page, _ ->
            trimCalls++
            page
        }
        assertEquals(1, result.replaced)
        assertEquals(0, trimCalls)
        val updated = result.project.pages.single().text.single()
        assertEquals("My N", updated.source)
        assertEquals("Member", updated.translation)
    }

    @Test
    fun `both scope trims only the layers whose translation changed`() {
        val input = project(
            layer("sourceOnly", "My M", "Member"),
            layer("both", "M", "My M"),
        )
        val trimmedIds = mutableListOf<Set<String>>()
        val result = replaceProjectText(
            input, "M", "N", caseSensitive = false,
            scope = ReplaceScope.BOTH, wordOnly = true,
        ) { page, ids ->
            trimmedIds += ids
            page
        }
        assertEquals(3, result.replaced)
        assertEquals(listOf(setOf("both")), trimmedIds)
        val layers = result.project.pages.single().text
        assertEquals("My N", layers[0].source)
        assertEquals("N", layers[1].source)
        assertEquals("My N", layers[1].translation)
    }

    @Test
    fun `replacing text with itself changes no translation and never trims`() {
        val input = project(layer("a", "Manga", "Manga"))
        var trimCalls = 0
        val result = replaceProjectText(
            input, "Manga", "Manga", caseSensitive = true,
            scope = ReplaceScope.BOTH, wordOnly = false,
        ) { page, _ ->
            trimCalls++
            page
        }
        assertEquals(2, result.replaced)
        assertEquals(0, trimCalls)
        assertEquals(input, result.project)
    }

    @Test
    fun `a translation emptied by replacement is not sent to trim`() {
        val input = project(layer("a", "Manga", "M"))
        var trimCalls = 0
        val result = replaceProjectText(
            input, "M", "", caseSensitive = false,
            scope = ReplaceScope.TRANSLATION, wordOnly = true,
        ) { page, _ ->
            trimCalls++
            page
        }
        assertEquals(1, result.replaced)
        assertEquals(0, trimCalls)
        assertEquals("", result.project.pages.single().text.single().translation)
    }

    @Test
    fun `no match returns the same project`() {
        val input = project(layer("a", "Manga", "Member"))
        val result = replaceProjectText(input, "Z", "X", false, ReplaceScope.BOTH, true)
        assertEquals(0, result.replaced)
        assertTrue(result.project === input)
    }
}
