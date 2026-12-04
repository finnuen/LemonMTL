package lemon.mtl.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.Project
import lemon.mtl.model.TextLayer

class TranslationCsvTest {

    private fun layer(id: String, source: String, translation: String = "") = TextLayer(
        id = id,
        box = Box(0f, 0f, 10f, 10f),
        source = source,
        translation = translation,
    )

    private fun project(): Project = Project(
        id = "p",
        name = "Test",
        createdAt = 0,
        pages = listOf(
            Page(
                id = "pg1",
                label = "page 01",
                imageFile = "a.png",
                width = 100,
                height = 100,
                text = listOf(layer("t1", "おはよう"), layer("t2", "こんにちは")),
            ),
            Page(
                id = "pg2",
                label = "page 02, \"extra\"",
                imageFile = "b.png",
                width = 100,
                height = 100,
                text = listOf(layer("t3", "ありがとう")),
            ),
        ),
    )

    @Test
    fun `write then parse keeps every field`() {
        val csv = TranslationCsv.write(project(), project().pages)
        val rows = TranslationCsv.parse(csv)
        assertEquals(3, rows.size)
        assertEquals("pg1/t1", rows[0].key)
        assertEquals("page 01", rows[0].page)
        assertEquals(1, rows[0].index)
        assertEquals("おはよう", rows[0].source)
        assertEquals("page 02, \"extra\"", rows[1 + 1].page)
    }

    @Test
    fun `instructions travel above the header without disturbing the round trip`() {
        val base = project().copy(instructions = "Keep honorifics.\nUse short lines, no notes.")
        val csv = TranslationCsv.write(base, base.pages, base.instructions)
        assertTrue(csv.startsWith("\"# Lemon MTL translation sheet"))
        assertTrue(csv.contains("\"# Keep honorifics.\""))
        assertTrue(csv.contains("\"# Use short lines, no notes.\""))
        assertTrue(csv.contains("key,page,index,source,translation"))
        val rows = TranslationCsv.parse(csv)
        assertEquals(3, rows.size)
        assertEquals("おはよう", rows[0].source)
        assertEquals("ありがとう", rows[2].source)
    }

    @Test
    fun `an instruction line mentioning the columns is not mistaken for the header`() {
        val csv = "\"# Fill source and translation for every row\"\r\n" +
            "\"# another note\"\r\n" +
            "key,page,index,source,translation\r\n" +
            "\"pg1/t1\",\"page 01\",1,\"おはよう\",\"Morning\"\r\n"
        val rows = TranslationCsv.parse(csv)
        assertEquals(1, rows.size)
        assertEquals("Morning", TranslationCsv.apply(project(), rows).project.pages[0].text[0].translation)
    }

    @Test
    fun `apply matches by key even when rows are reordered`() {
        val base = project()
        val rows = TranslationCsv.parse(
            "\"key\",\"page\",\"index\",\"source\",\"translation\"\r\n" +
                "\"pg2/t3\",\"x\",9,\"whatever\",\"Thanks\"\r\n" +
                "\"pg1/t2\",\"y\",7,\"nope\",\"Hello\"\r\n",
        )
        val result = TranslationCsv.apply(base, rows)
        assertEquals(2, result.applied)
        assertEquals("Hello", result.project.pages[0].text[1].translation)
        assertEquals("Thanks", result.project.pages[1].text[0].translation)
    }

    @Test
    fun `apply falls back to page and index when keys were rebuilt`() {
        val rows = TranslationCsv.parse(
            "page,index,source,translation\r\n" +
                "\"page 01\",2,\"ignored\",\"Hello\"\r\n",
        )
        val result = TranslationCsv.apply(project(), rows)
        assertEquals("Hello", result.project.pages[0].text[1].translation)
        assertEquals(1, result.applied)
    }

    @Test
    fun `apply falls back to a unique source`() {
        val rows = TranslationCsv.parse("source,translation\r\nありがとう,Thanks\r\n")
        val result = TranslationCsv.apply(project(), rows)
        assertEquals("Thanks", result.project.pages[1].text[0].translation)
    }

    @Test
    fun `blank translations are skipped and never overwrite`() {
        val base = project()
        val withTranslation = base.copy(
            pages = base.pages.map { it.copy(text = it.text.map { layer -> layer.copy(translation = "keep") }) },
        )
        val rows = TranslationCsv.parse("key,translation\r\npg1/t1,\r\npg1/t2,   \r\n")
        val result = TranslationCsv.apply(withTranslation, rows)
        assertEquals(0, result.applied)
        assertEquals("keep", result.project.pages[0].text[0].translation)
    }

    @Test
    fun `columns may arrive in a different order`() {
        val csv = "translation,source,index,page,key\r\n" +
            "\"Thanks\",\"ありがとう\",1,\"page 02\",\"pg2/t3\"\r\n"
        val rows = TranslationCsv.parse(csv)
        assertEquals("Thanks", TranslationCsv.apply(project(), rows).project.pages[1].text[0].translation)
    }

    @Test
    fun `quoted commas, quotes and newlines survive the round trip`() {
        val tricky = "line one, with \"quotes\"\nand a newline"
        val base = Project(
            id = "p",
            name = "T",
            createdAt = 0,
            pages = listOf(
                Page(
                    id = "pg",
                    label = "p, \"q\"",
                    imageFile = "a.png",
                    width = 10,
                    height = 10,
                    text = listOf(layer("t", "src", tricky)),
                ),
            ),
        )
        val rows = TranslationCsv.parse(TranslationCsv.write(base, base.pages))
        assertEquals(tricky, rows[0].translation)
        assertEquals("p, \"q\"", rows[0].page)
    }

    @Test
    fun `a file with no translation column imports nothing`() {
        assertTrue(TranslationCsv.parse("key,source\r\nk,s\r\n").isEmpty())
    }

    @Test
    fun `the exported sheet reads back as its own instructions`() {
        val base = project().copy(instructions = "Keep honorifics.\nUse short lines, no notes.")
        val csv = TranslationCsv.write(base, base.pages, base.instructions)
        assertEquals(
            "Keep honorifics.\nUse short lines, no notes.",
            TranslationCsv.instructionsOf(csv),
        )
    }

    @Test
    fun `only hash rows become guidance, never the prompt or the table`() {
        val csv =
            "\"# Lemon MTL translation sheet: fill `translation` ($ 15,000 test)\"\r\n" +
                "\"# Keep names as they are\"\r\n" +
                "\"# A note, with a comma\"\r\n" +
                "key,page,index,source,translation\r\n" +
                "\"pg1/t1\",\"page 01\",1,\"おはよう\",\"Morning\"\r\n"
        assertEquals(
            "Keep names as they are\nA note, with a comma",
            TranslationCsv.instructionsOf(csv),
        )
    }

    @Test
    fun `a sheet with no guidance rows gives nothing back`() {
        val csv = "key,page,index,source,translation\r\n\"pg1/t1\",\"page 01\",1,\"x\",\"y\"\r\n"
        assertEquals(null, TranslationCsv.instructionsOf(csv))
    }

    @Test
    fun `a returned file name names its project`() {
        assertEquals("Chapter 1", TranslationCsv.projectNameOf("Chapter 1 translated.csv"))
        assertEquals("Chapter 1", TranslationCsv.projectNameOf("Chapter 1_translated.csv"))
        assertEquals("Chapter 1", TranslationCsv.projectNameOf("Chapter 1.csv"))
        assertEquals("Chapter 1", TranslationCsv.projectNameOf("Chapter 1 translated.CSV"))
        assertEquals("Chapter 1", TranslationCsv.projectNameOf("Chapter 1_translated.CSV"))
        assertEquals("translated", TranslationCsv.projectNameOf("translated.csv"))
    }

    @Test
    fun `the prompt asks for a name with a space, not an underscore`() {
        val base = project().copy(name = "maid 6")
        val csv = TranslationCsv.write(base, base.pages)
        assertTrue(csv.contains("named `maid 6 translated.csv`"))
        assertFalse(csv.contains("maid 6_translated.csv"))
    }

    @Test
    fun `an unquoted quote is text, not the start of a quoted field`() {
        val csv =
            "key,page,index,source,translation\r\n" +
                "k,p,1,He said \"hi\",Hello\r\n" +
                "k2,p,2,second line,Second\r\n"
        val rows = TranslationCsv.parse(csv)
        assertEquals(2, rows.size)
        assertEquals("He said \"hi\"", rows[0].source)
        assertEquals("Hello", rows[0].translation)
        assertEquals("second line", rows[1].source)
    }
}
