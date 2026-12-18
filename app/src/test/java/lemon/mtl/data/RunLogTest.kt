package lemon.mtl.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RunLogTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun run(id: String, finished: List<String> = emptyList()) = SavedRun(
        id = id,
        plans = listOf(SavedPlan("p-1", "chapter", listOf("pg-1", "pg-2"))),
        stages = listOf("DETECTION", "OCR"),
        finished = finished,
    )

    @Test
    fun `what is written is what is read back`() {
        val root = temp.root
        RunLog.write(root, listOf(run("run-1", listOf("p-1/pg-1/DETECTION"))))
        val read = RunLog.read(root)
        assertEquals(1, read.size)
        assertEquals("run-1", read[0].id)
        assertEquals(listOf("p-1/pg-1/DETECTION"), read[0].finished)
        assertEquals(listOf("DETECTION", "OCR"), read[0].stages)
    }

    @Test
    fun `a write leaves no temporary file behind`() {
        val root = temp.root
        RunLog.write(root, listOf(run("run-1")))
        assertTrue(RunLog.file(root).isFile)
        assertFalse(java.io.File(root, "runs.json.tmp").exists())
    }

    @Test
    fun `a batch run keeps its undo-recorded progress`() {
        val root = temp.root
        val batch = run("run-1").copy(
            recordUndoOnRun = true,
            undoRecorded = listOf("p-1"),
        )
        RunLog.write(root, listOf(batch))
        val read = RunLog.read(root)[0]
        assertTrue(read.recordUndoOnRun)
        assertEquals(listOf("p-1"), read.undoRecorded)
    }

    @Test
    fun `a missing file reads as no runs`() {
        val root = temp.root
        assertEquals(emptyList<SavedRun>(), RunLog.read(root))
    }

    @Test
    fun `a huge run log is ignored instead of read into the heap`() {
        val root = temp.root
        RunLog.file(root).writeText("x".repeat(4 * 1024 * 1024 + 1))
        assertEquals(emptyList<SavedRun>(), RunLog.read(root))
    }

    @Test
    fun `an older snapshot replaces a newer one only when it is written last`() {
        val root = temp.root
        RunLog.write(root, listOf(run("run-1", listOf("p-1/pg-1/DETECTION"))))
        RunLog.write(root, listOf(run("run-1")))
        assertEquals(emptyList<String>(), RunLog.read(root)[0].finished)
    }
}
