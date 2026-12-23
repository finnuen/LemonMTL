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
    fun `the prompt suggests a grouped export filename`() {
        val base = project()
        val csv = TranslationCsv.write(base, base.pages, base.instructions, "Title -- chapter 1")
        assertTrue(csv.contains("named `Title -- chapter 1 translated.csv`"))
        assertEquals("Title -- chapter 1", TranslationCsv.projectNameOf("Title -- chapter 1 translated.csv"))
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
        assertEquals(
            mapOf("pg1" to setOf("t2"), "pg2" to setOf("t3")),
            result.affected,
        )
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
    fun `fill empty keeps existing translations and fills blank boxes`() {
        val base = project()
        val withOne = base.copy(
            pages = base.pages.map { page ->
                page.copy(
                    text = page.text.map { layer ->
                        if (layer.id == "t1") layer.copy(translation = "keep") else layer
                    },
                )
            },
        )
        val rows = TranslationCsv.parse(
            "key,translation\r\n\"pg1/t1\",\"new\"\r\n\"pg1/t2\",\"filled\"\r\n",
        )
        val result = TranslationCsv.apply(withOne, rows, CsvImportMode.FILL_EMPTY)
        assertEquals(1, result.applied)
        assertEquals(1, result.skipped)
        assertEquals("keep", result.project.pages[0].text[0].translation)
        assertEquals("filled", result.project.pages[0].text[1].translation)
        assertEquals(setOf("t2"), result.affected["pg1"])
    }

    @Test
    fun `overwrite replaces existing translations`() {
        val base = project()
        val withOne = base.copy(
            pages = base.pages.map { page ->
                page.copy(
                    text = page.text.map { layer ->
                        if (layer.id == "t1") layer.copy(translation = "old") else layer
                    },
                )
            },
        )
        val rows = TranslationCsv.parse("key,translation\r\n\"pg1/t1\",\"new\"\r\n")
        val result = TranslationCsv.apply(withOne, rows, CsvImportMode.OVERWRITE)
        assertEquals(1, result.applied)
        assertEquals("new", result.project.pages[0].text[0].translation)
    }

    @Test
    fun `fill empty treats an earlier CSV row as filling the box`() {
        val m = TextLayer(id = "t", box = Box(0f, 0f, 10f, 10f), source = "src", translation = "")
        val base = Project(
            id = "p",
            name = "Test",
            createdAt = 0,
            pages = listOf(
                Page(id = "pg", label = "p", imageFile = "a.png", width = 10, height = 10, text = listOf(m)),
            ),
        )
        val rows = TranslationCsv.parse("key,translation\r\n\"pg/t\",\"first\"\r\n\"pg/t\",\"second\"\r\n")
        val result = TranslationCsv.apply(base, rows, CsvImportMode.FILL_EMPTY)
        assertEquals(1, result.applied)
        assertEquals(1, result.skipped)
        assertEquals("first", result.project.pages[0].text[0].translation)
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
    fun `guidance above the header is ignored by the sheet import`() {
        val base = project().copy(instructions = "Keep honorifics.\nUse short lines, no notes.")
        val csv =
            "\"# Outdated guidance from an old export.\"\r\n" +
                "key,page,index,source,translation\r\n" +
                "\"pg1/t1\",\"page 01\",1,\"x\",\"Morning\"\r\n"
        val result = TranslationCsv.apply(base, TranslationCsv.parse(csv))
        assertEquals(1, result.applied)
        assertEquals("Morning", result.project.pages[0].text[0].translation)
        assertEquals("Keep honorifics.\nUse short lines, no notes.", result.project.instructions)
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

    @Test
    fun `records keep a quoted comma in one cell`() {
        // The Open with intent sniffs and maps with these raw records.
        val records = TranslationCsv.records(
            "\uFEFF\"# note, with a comma\",x\r\nkey,source,translation\r\nk1,\"a, b\",c\r\n",
        )
        assertEquals(listOf("# note, with a comma", "x"), records[0])
        assertEquals(listOf("key", "source", "translation"), records[1])
        assertEquals(listOf("k1", "a, b", "c"), records[2])
    }
}
