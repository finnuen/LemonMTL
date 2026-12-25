package lemon.mtl.data

import lemon.mtl.domain.HistoryEntry
import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.Project
import lemon.mtl.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class HistoryCodecTest {

    private fun project(name: String = "Chapter 1", translation: String = "Hello"): Project = Project(
        id = "p1",
        name = name,
        createdAt = 1L,
        pages = listOf(
            Page(
                id = "pg1",
                label = "1",
                imageFile = "pg1.jpg",
                width = 800,
                height = 1200,
                failedStages = listOf("OCR", "TRANSLATION"),
                text = listOf(
                    TextLayer(
                        id = "t1",
                        source = "こんにちは",
                        translation = translation,
                        box = Box(10f, 20f, 110f, 60f),
                    ),
                ),
            ),
        ),
    )

    @Test
    fun `an entry survives the round trip`() {
        val entry = HistoryEntry(project(), listOf("t1"))
        val back = HistoryCodec.decode(HistoryCodec.encode(entry))
        assertEquals(entry.project, back?.project)
        assertEquals(listOf("t1"), back?.selected)
    }

    @Test
    fun `the same state gets the same name`() {
        val a = HistoryCodec.encode(HistoryEntry(project()))
        val b = HistoryCodec.encode(HistoryEntry(project()))
        assertEquals(HistoryCodec.name(a), HistoryCodec.name(b))
    }

    @Test
    fun `a different state gets a different name`() {
        val a = HistoryCodec.encode(HistoryEntry(project(translation = "Hello")))
        val b = HistoryCodec.encode(HistoryEntry(project(translation = "Goodbye")))
        assertNotEquals(HistoryCodec.name(a), HistoryCodec.name(b))
    }

    @Test
    fun `a name is a gzipped entry file`() {
        val name = HistoryCodec.name(HistoryCodec.encode(HistoryEntry(project())))
        // s-<16 hex>.json.gz, a bare file name: an import writes it verbatim.
        assertEquals(true, name.startsWith("s-"))
        assertEquals(true, name.endsWith(".json.gz"))
        assertEquals(false, name.contains('/'))
    }

    @Test
    fun `the index keeps the order of both stacks and the current snapshot`() {
        val index = HistoryCodec.decodeIndex(
            HistoryCodec.encodeIndex(
                listOf("s-1.json.gz", "s-2.json.gz"),
                listOf("s-3.json.gz"),
                current = "s-4.json.gz",
            ),
        )
        assertEquals(listOf("s-1.json.gz", "s-2.json.gz"), index?.undo)
        assertEquals(listOf("s-3.json.gz"), index?.redo)
        assertEquals("s-4.json.gz", index?.current)
    }

    @Test
    fun `garbage is not an entry`() {
        assertNull(HistoryCodec.decode(byteArrayOf(1, 2, 3, 4)))
        assertNull(HistoryCodec.decodeIndex(byteArrayOf(0)))
    }

    @Test
    fun `a payload over the cap is refused`() {
        // A few kilobytes of gzip that claims MAX_ENTRY_BYTES + 1: the cap has
        // to stop it rather than allocate what it asks for.
        val bomb = gzip(ByteArray(HistoryCodec.MAX_ENTRY_BYTES + 1))
        assertNull(HistoryCodec.decode(bomb))
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }
}
