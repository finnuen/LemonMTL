package lemon.mtl.ai

import lemon.mtl.model.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `each stage has one default and an unknown id lands on it`() {
        // The list is ordered largest first, so "the first entry" is the wrong
        // default: a fresh install would fetch 237 MB for the detector.
        assertEquals("animetext-yolo12l", StageModels.detector("").id)
        assertTrue(StageModels.DETECTORS.all { it.stage == Stage.DETECTION })
        assertTrue(StageModels.DETECTORS.count { it.isDefault } <= 1)
        assertTrue(StageModels.OCRS.count { it.isDefault } <= 1)
        assertTrue(StageModels.INPAINTERS.count { it.isDefault } <= 1)
    }

    @Test
    fun `every AnimeText size is offered with its own file and threshold`() {
        val animetext = StageModels.DETECTORS.filter { it.kind == ModelKind.ANIMETEXT }
        val sizes = animetext.map { it.id }
        assertEquals(
            listOf(
                "animetext-yolo12x",
                "animetext-yolo12l",
                "animetext-yolo12m",
                "animetext-yolo12s",
                "animetext-yolo12n",
            ),
            sizes,
        )
        for (choice in animetext) {
            assertTrue("${choice.id} has no threshold", choice.scoreThreshold in 0.1f..0.9f)
            assertEquals(1, choice.files.size)
        }
        // Each size must have its own weights, or two entries would share a file
        // and the download check would call one of them installed.
        val files = StageModels.DETECTORS.map { it.files.first() }
        assertEquals(files.size, files.toSet().size)
    }

    /** The comic text mask reads boxes, so it is a masking choice and nothing else. */
    @Test
    fun `the comic text mask masks boxes and is only needed by detection`() {
        val choice = StageModels.masker("comic-text-mask")
        assertEquals(ModelKind.TEXT_MASK, choice.kind)
        assertEquals(listOf("comic_text_mask_384.onnx"), choice.files)
        assertTrue("comic_text_mask_384.onnx" in StageModels.activeFiles("", "", "", "comic-text-mask"))
        assertTrue(
            "comic_text_mask_384.onnx" in
                StageModels.filesFor(setOf(Stage.DETECTION), "", "", "", "comic-text-mask"),
        )
        // Reading text or filling an existing mask must not wait for 55 MB.
        assertFalse(
            "comic_text_mask_384.onnx" in
                StageModels.filesFor(setOf(Stage.OCR, Stage.INPAINTING), "", "charspot-nano", "hayai_inpaint", "comic-text-mask"),
        )
    }

    /** Masking can be the detector's own, or the layout model's segmentation. */
    @Test
    fun `the mask model is optional and names the layout graph`() {
        val fromDetector = StageModels.masker("")
        assertEquals("detector", fromDetector.id)
        assertTrue(fromDetector.files.isEmpty())
        val layout = StageModels.masker("rfdetr-528")
        assertEquals(ModelKind.LAYOUT, layout.kind)
        assertEquals("layout.tflite", layout.files.single())
        // Both models' files are what a run needs on disk.
        assertTrue("layout.tflite" in StageModels.activeFiles("", "", "", "rfdetr-528"))
        assertTrue(
            "animetext_yolo12l.onnx" in StageModels.activeFiles("", "", "", "detector"),
        )
    }

    /** The one detector with instance masks; it reads the settings' thresholds. */
    @Test
    fun `the layout segmenter is offered and carries the mask graph`() {
        val layout = StageModels.DETECTORS.firstOrNull { it.kind == ModelKind.LAYOUT }
        assertTrue("no layout detector", layout != null)
        requireNotNull(layout)
        assertEquals("layout.tflite", layout.files.single())
        // Its score field is unused: text, bubble and panel thresholds come from
        // the settings, and onomatopoeia has its own constant.
    }

    @Test
    fun `ids are unique, because preferences store one`() {
        val ids = (StageModels.DETECTORS + StageModels.OCRS).map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `an unknown id falls back to the default`() {
        // An install that had selected a model a later build dropped must still
        // open a page rather than crash on a missing id.
        val fallback = StageModels.DETECTORS.first { it.isDefault }
        assertEquals(fallback, StageModels.detector("no-such-detector"))
        assertEquals(fallback, StageModels.detector(""))
        assertEquals(StageModels.OCRS.first(), StageModels.ocr("no-such-reader"))
        assertEquals(StageModels.INPAINTERS.first(), StageModels.inpaint("no-such-inpainter"))
    }

    @Test
    fun `only the selected stages and models contribute files`() {
        val detector = StageModels.DETECTORS.last()
        val reader = StageModels.OCRS.last()
        val inpainter = StageModels.INPAINTERS.last()
        assertEquals(
            detector.files,
            StageModels.filesFor(listOf(Stage.DETECTION), detector.id, reader.id, inpainter.id),
        )
        assertEquals(
            reader.files,
            StageModels.filesFor(listOf(Stage.OCR), detector.id, reader.id, inpainter.id),
        )
        // Every stage names its own file now; LaMa included, so nothing is in the
        // APK. The point of the test is that a stage's files never leak into
        // another stage's download.
        assertEquals(
            inpainter.files,
            StageModels.filesFor(listOf(Stage.INPAINTING), detector.id, reader.id, inpainter.id),
        )
        assertEquals(
            emptyList<String>(),
            StageModels.filesFor(emptyList(), detector.id, reader.id, inpainter.id),
        )
        assertEquals(
            (detector.files + reader.files + inpainter.files).distinct(),
            StageModels.activeFiles(detector.id, reader.id, inpainter.id),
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
