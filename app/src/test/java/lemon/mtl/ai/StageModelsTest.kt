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
        // The list is ordered largest first, so "the first entry" would be the
        // wrong default: a fresh install would fetch 237 MB for the detector.
        assertEquals("animetext-yolo12n", StageModels.detector("").id)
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

    /** The comic text mask reads boxes, so it is its own stage's model. */
    @Test
    fun `the comic text mask masks boxes and is only needed by masking`() {
        val choice = StageModels.masker("comic-text-mask")
        assertEquals(ModelKind.TEXT_MASK, choice.kind)
        assertEquals(listOf("comic_text_mask_384.onnx"), choice.files)
        assertTrue("comic_text_mask_384.onnx" in StageModels.activeFiles("", "", "", "comic-text-mask"))
        assertTrue(
            "comic_text_mask_384.onnx" in
                StageModels.filesFor(setOf(Stage.MASKING), "", "", "", "comic-text-mask"),
        )
        // Detection places boxes, reading reads them, and filling a mask does
        // not need the masker: only the Masking stage does.
        assertFalse(
            "comic_text_mask_384.onnx" in
                StageModels.filesFor(setOf(Stage.DETECTION), "", "", "", "comic-text-mask"),
        )
        assertFalse(
            "comic_text_mask_384.onnx" in
                StageModels.filesFor(setOf(Stage.OCR, Stage.INPAINTING), "", "charspot-nano", "hayai_inpaint", "comic-text-mask"),
        )
        assertTrue(StageModels.MASKERS.all { it.stage == Stage.MASKING })
    }

    /** Masking is the detector's own, or the comic text mask; the layout model left it. */
    @Test
    fun `masking offers the detector or the comic text mask`() {
        val fromDetector = StageModels.masker("")
        assertEquals("detector", fromDetector.id)
        assertTrue(fromDetector.files.isEmpty())
        assertEquals(listOf("detector", "comic-text-mask"), StageModels.MASKERS.map { it.id })
        // The layout model is still a detector, but it is no longer offered as a
        // masker: it costs the same 65 s a page and marks art besides.
        assertTrue(StageModels.DETECTORS.any { it.id == "rfdetr-528" })
        assertFalse(StageModels.MASKERS.any { it.id == "rfdetr-528" })
        assertFalse(StageModels.MASKERS.any { "layout.tflite" in it.files })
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
        assertEquals(
            StageModels.DETECTORS.first { it.isDefault },
            StageModels.detector("no-such-detector"),
        )
        assertEquals(StageModels.detector(""), StageModels.detector("no-such-detector"))
        assertEquals(
            StageModels.OCRS.first { it.isDefault },
            StageModels.ocr("no-such-reader"),
        )
        assertEquals(
            StageModels.INPAINTERS.first { it.isDefault },
            StageModels.inpaint("no-such-inpainter"),
        )
    }

    /**
     * The PaddleOCR tiers: two readers over the same two-graph pipeline. The
     * 6 MB tiny one was offered in 1.63 and removed in 1.67 - its 6,904-character
     * dictionary holds no kana, so it cannot read Japanese at all.
     */
    @Test
    fun `paddle reads lines and offers two tiers`() {
        val paddle = StageModels.OCRS.filter { it.kind == ModelKind.PADDLE }
        assertEquals(listOf("paddle-small", "paddle-medium"), paddle.map { it.id })
        assertTrue(paddle.all { it.stage == Stage.OCR })
        assertTrue(paddle.all { it.files.size == 3 })
        assertTrue(paddle.all { choice -> choice.files.any { it.endsWith("_det.onnx") } })
        assertTrue(paddle.all { choice -> choice.files.any { it.endsWith("_rec.onnx") } })
        assertTrue(paddle.all { choice -> choice.files.any { it.endsWith(".json") } })
        // The default reader stays CharSpot; PaddleOCR is the multilingual option.
        assertEquals("charspot-nano", StageModels.ocr("").id)
    }

    /**
     * The two Paddle tiers share one dictionary. Deleting one must leave the
     * other working, and the last installed tier takes the dictionary with it.
     */
    @Test
    fun `deleting a Paddle tier keeps the dictionary the other one needs`() {
        val small = StageModels.ocr("paddle-small")
        val medium = StageModels.ocr("paddle-medium")
        val dict = "paddle_v6_dict_18708.json"
        val both = { choice: ModelChoice ->
            choice.id in setOf("paddle-small", "paddle-medium")
        }

        assertFalse("small removed the shared dictionary", dict in StageModels.filesToDelete(small, both))
        assertFalse("medium removed the shared dictionary", dict in StageModels.filesToDelete(medium, both))
        assertEquals(
            listOf("paddle_v6_small_det.onnx", "paddle_v6_small_rec.onnx"),
            StageModels.filesToDelete(small, both),
        )
    }

    @Test
    fun `the last Paddle tier deletes the shared dictionary`() {
        val medium = StageModels.ocr("paddle-medium")
        val dict = "paddle_v6_dict_18708.json"

        // Small is gone, so medium is the last installed tier.
        assertTrue(dict in StageModels.filesToDelete(medium) { it.id == "paddle-medium" })
        // A partly downloaded other tier does not count as installed.
        assertTrue(dict in StageModels.filesToDelete(medium) { false })
        // A choice never keeps its own files through its own id.
        assertTrue(dict in StageModels.filesToDelete(medium) { it.id == medium.id })
    }

    @Test
    fun `a model nothing else shares deletes every file it names`() {
        val nano = StageModels.ocr("charspot-nano")
        val paddleInstalled = { choice: ModelChoice -> choice.id == "paddle-medium" }
        assertEquals(nano.files, StageModels.filesToDelete(nano, paddleInstalled))
    }
    /**
     * What a fresh install runs, which is a product decision worth pinning: the
     * smallest of each family, with the bubble detector included in the default
     * set (about 37 MB).
     */
    @Test
    fun `the default pipeline is N, its own mask, CharSpot nano and Hayai`() {
        assertEquals("animetext-yolo12n", StageModels.detector("").id)
        assertEquals("detector", StageModels.masker("").id)
        assertEquals("charspot-nano", StageModels.ocr("").id)
        assertEquals("hayai_inpaint", StageModels.inpaint("").id)
        assertEquals("comic-text-bubble", StageModels.bubble("").id)
        // One default per stage, and only one.
        assertTrue(StageModels.DETECTORS.count { it.isDefault } == 1)
        assertTrue(StageModels.OCRS.count { it.isDefault } == 1)
        assertTrue(StageModels.INPAINTERS.count { it.isDefault } == 1)
        assertTrue(StageModels.MASKERS.count { it.isDefault } == 1)
        assertTrue(StageModels.BUBBLE_DETECTORS.count { it.isDefault } == 1)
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

    /** The balloon model is detection-adjacent, and only costs a download when used. */
    @Test
    fun `bubble models are only fetched when auto-fit is on`() {
        // The comic model is the default: AnimeText is the default detector and
        // has no bubbles of its own.
        assertEquals("comic-text-bubble", StageModels.bubble("").id)
        assertEquals(listOf("detector", "comic-text-bubble", "speech-bubble-yolo11n"), StageModels.BUBBLE_DETECTORS.map { it.id })
        assertTrue(StageModels.BUBBLE_DETECTORS.all { it.stage == Stage.DETECTION })
        assertTrue(StageModels.BUBBLE_DETECTORS.count { it.isDefault } == 1)
        val comic = StageModels.bubble("comic-text-bubble")
        assertEquals(ModelKind.BUBBLE_RTDETR, comic.kind)
        assertEquals(listOf("comic_text_bubble_detector_int8.onnx"), comic.files)
        val yolo = StageModels.bubble("speech-bubble-yolo11n")
        assertEquals(ModelKind.BUBBLE_YOLO11, yolo.kind)
        assertEquals(listOf("speech_bubble_yolo11n.onnx"), yolo.files)
        // No bubble model is fetched for a detection-only run with the pass off.
        assertTrue(
            StageModels.filesFor(
                setOf(Stage.DETECTION), "", "", bubbleId = "comic-text-bubble", bubbleFit = false,
            ).none { it.endsWith("bubble_detector_int8.onnx") },
        )
        assertTrue(
            StageModels.filesFor(
                setOf(Stage.DETECTION), "", "", bubbleId = "comic-text-bubble", bubbleFit = true,
            ).contains("comic_text_bubble_detector_int8.onnx"),
        )
        // And a run without detection never asks for it: there are no boxes to
        // fit, so the model would have nothing to do.
        assertFalse(
            StageModels.filesFor(
                setOf(Stage.OCR), "", "charspot-nano", bubbleId = "comic-text-bubble", bubbleFit = true,
            ).contains("comic_text_bubble_detector_int8.onnx"),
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
