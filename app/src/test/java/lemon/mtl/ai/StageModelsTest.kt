package lemon.mtl.ai

import lemon.mtl.model.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StageModelsTest {

    @Test
    fun `every choice names its files and an engine`() {
        for (choice in StageModels.DETECTORS + StageModels.OCRS) {
            assertTrue("${choice.id} has no files", choice.files.isNotEmpty())
            assertTrue("${choice.id} has no name", choice.name.isNotBlank())
            assertTrue("${choice.id} has no note", choice.note.isNotBlank())
        }
        assertTrue(StageModels.DETECTORS.all { it.stage == Stage.DETECTION })
        assertTrue(StageModels.OCRS.all { it.stage == Stage.OCR })
    }

    @Test
    fun `ids are unique, because preferences store one`() {
        val ids = (StageModels.DETECTORS + StageModels.OCRS).map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `an unknown id falls back to the first choice`() {
        // An install that had selected a model a later build dropped must still
        // open a page rather than crash on a missing id.
        assertEquals(StageModels.DETECTORS.first(), StageModels.detector("no-such-detector"))
        assertEquals(StageModels.OCRS.first(), StageModels.ocr("no-such-reader"))
        assertEquals(StageModels.DETECTORS.first(), StageModels.detector(""))
    }

    @Test
    fun `only the selected stages and models contribute files`() {
        val detector = StageModels.DETECTORS.last()
        val reader = StageModels.OCRS.last()
        assertEquals(
            detector.files,
            StageModels.filesFor(listOf(Stage.DETECTION), detector.id, reader.id),
        )
        assertEquals(
            reader.files,
            StageModels.filesFor(listOf(Stage.OCR), detector.id, reader.id),
        )
        // Inpainting names nothing: LaMa ships in the APK.
        assertEquals(
            emptyList<String>(),
            StageModels.filesFor(listOf(Stage.INPAINTING), detector.id, reader.id),
        )
        assertEquals(
            (detector.files + reader.files).distinct(),
            StageModels.activeFiles(detector.id, reader.id),
        )
    }

    @Test
    fun `a character-spotting reader knows its vocabulary padding`() {
        // The id the graph returns indexes a list padded to n_cls and followed
        // by the combo glyphs; a zero here would read every combos id as blank.
        val readers = StageModels.OCRS.filter { it.kind == ModelKind.CHARSPOT }
        assertTrue(readers.isNotEmpty())
        assertTrue(readers.all { it.vocabPad > 0 })
        assertTrue(readers.all { it.budgetCells > 0 })
        assertTrue(readers.all { choice -> choice.files.any { it.endsWith(".json") } })
    }
}
