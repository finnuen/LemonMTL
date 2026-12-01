package lemon.mtl.ai

import lemon.mtl.model.Stage

/**
 * The models a stage can run.
 *
 * One place names each choice, the files it needs and what it does, so the
 * Settings dropdown, the download check and the engines cannot disagree about
 * which model is installed. The file names are the ones in
 * `assets/models_remote.json`. **Every set of weights is downloaded, never
 * bundled** — including LaMa, so the APK carries none of them and a fresh
 * install fetches only the models of the stages it can actually run.
 *
 * A choice is stored by [id] in preferences, so a later build may drop one
 * without breaking an install that had selected it: an unknown id falls back to
 * the first entry.
 */
data class ModelChoice(
    val id: String,
    val stage: Stage,
    val name: String,
    /** The engine that runs it; the pipeline switches on this, not on [id]. */
    val kind: ModelKind,
    /** One line under the dropdown: what it is good at, and what it lacks. */
    val note: String,
    /** Manifest file names this choice needs. */
    val files: List<String>,
    /** Where the weights come from, for the note the licence asks for. */
    val licence: String = "",
    /**
     * The reader's class count, from its `config.json`. The vocabulary is a
     * character list that the model's ids index, padded with blanks to this
     * length and followed by the tate-chu-yoko `!?` glyphs, so the padding
     * length has to be known to read an id back as a character.
     */
    val vocabPad: Int = 0,
    /** A character-spotting reader's cell budget: how large a crop may scale to. */
    val budgetCells: Int = 0,
    /**
     * A detector's class-score threshold. Each YOLO12 size has its own — the
     * model card gives 0.425 for x down to 0.251 for n, and using one value for
     * all of them either floods the small ones with false boxes or starves the
     * large ones.
     */
    val scoreThreshold: Float = 0.40f,
    /**
     * What an install runs when it has no preference. Without it the first entry
     * would be the default, and the first entry is the largest model.
     */
    val isDefault: Boolean = false,
)

/** Which engine runs a [ModelChoice]. */
enum class ModelKind { LAYOUT, ANIMETEXT, HAYAI, CHARSPOT, LAMA, MIGAN, HAYAI_INPAINT, TEXT_MASK, NONE }

object StageModels {

    val DETECTORS: List<ModelChoice> = listOf(
        ModelChoice(
            id = "rfdetr-528",
            kind = ModelKind.LAYOUT,
            stage = Stage.DETECTION,
            name = "Koharu Layout RF-DETR Seg 2XL",
            note = "Text, bubbles, panels and sound effects from one model, run over " +
                "overlapping tiles so small lettering survives the 528 px input. The only " +
                "detector that returns instance masks, so a fill follows the lettering " +
                "instead of a box, and a balloon's paper is what it samples. The slowest: " +
                "seven passes on a full page.",
            files = listOf("layout.tflite"),
            licence = "koharu, AGPL-3.0",
        ),
        ModelChoice(
            id = "animetext-yolo12x",
            kind = ModelKind.ANIMETEXT,
            stage = Stage.DETECTION,
            name = "AnimeText YOLO12X",
            note = "The largest of the five and the most accurate on the author's benchmark " +
                "(F1 0.90). Text blocks only: no bubbles, panels or instance masks. Slow to " +
                "download and slow to run; worth it on a chapter that only runs once.",
            files = listOf("animetext_yolo12x.onnx"),
            licence = "deepghs/AnimeText_yolo, GPL-3.0",
            scoreThreshold = 0.425f,
        ),
        ModelChoice(
            id = "animetext-yolo12l",
            kind = ModelKind.ANIMETEXT,
            stage = Stage.DETECTION,
            name = "AnimeText YOLO12L",
            note = "The default: within a point of X on the same benchmark at half the size, " +
                "and it reads small, slanted and vertical print the layout model missed. Text " +
                "blocks only — a balloon is framed as a plain box.",
            files = listOf("animetext_yolo12l.onnx"),
            licence = "deepghs/AnimeText_yolo, GPL-3.0",
            scoreThreshold = 0.426f,
            isDefault = true,
        ),
        ModelChoice(
            id = "animetext-yolo12m",
            kind = ModelKind.ANIMETEXT,
            stage = Stage.DETECTION,
            name = "AnimeText YOLO12M",
            note = "A middle size: the same F1 as L on paper at three-quarters of the weights. " +
                "Its own threshold is lower (0.30), so it reports slightly softer boxes.",
            files = listOf("animetext_yolo12m.onnx"),
            licence = "deepghs/AnimeText_yolo, GPL-3.0",
            scoreThreshold = 0.299f,
        ),
        ModelChoice(
            id = "animetext-yolo12s",
            kind = ModelKind.ANIMETEXT,
            stage = Stage.DETECTION,
            name = "AnimeText YOLO12S",
            note = "Small enough for an older phone, and still close to the large models on " +
                "ordinary pages; the first to lose faint narration over tone.",
            files = listOf("animetext_yolo12s.onnx"),
            licence = "deepghs/AnimeText_yolo, GPL-3.0",
            scoreThreshold = 0.272f,
        ),
        ModelChoice(
            id = "animetext-yolo12n",
            kind = ModelKind.ANIMETEXT,
            stage = Stage.DETECTION,
            name = "AnimeText YOLO12N",
            note = "The smallest at 2.6 M parameters: the only one that runs comfortably on a " +
                "weak CPU, and it does miss small print. Its threshold is 0.25.",
            files = listOf("animetext_yolo12n.onnx"),
            licence = "deepghs/AnimeText_yolo, GPL-3.0",
            scoreThreshold = 0.251f,
        ),
    )

    val OCRS: List<ModelChoice> = listOf(
        ModelChoice(
            id = "charspot-small",
            kind = ModelKind.CHARSPOT,
            stage = Stage.OCR,
            name = "Manga OCR CharSpot small",
            note = "Spots every character, classifies it and sorts the box by a learned reading " +
                "order. No decoder, so a long line costs one pass; Japanese only.",
            files = listOf("charspot_small.onnx", "charspot_small_vocab.json"),
            licence = "muscgab/manga-ocr-charspot-small, CC BY-NC-SA 4.0",
            vocabPad = 6818,
            budgetCells = 256,
        ),
        ModelChoice(
            id = "charspot-nano",
            kind = ModelKind.CHARSPOT,
            stage = Stage.OCR,
            name = "Manga OCR CharSpot nano",
            note = "The same reader at a seventh of the size: quicker, and a little less sure of " +
                "long or hand-lettered lines. 6.9 MB against 42.",
            files = listOf("charspot_nano.onnx", "charspot_nano_vocab.json"),
            licence = "muscgab/manga-ocr-charspot-nano, CC BY-NC-SA 4.0",
            vocabPad = 6818,
            budgetCells = 196,
        ),
    )

    /**
     * Inpainting runs inside a mask, so the model only sees the hole and decides
     * what the artwork behind the lettering becomes.
     */
    val INPAINTERS: List<ModelChoice> = listOf(
        ModelChoice(
            id = "lama",
            kind = ModelKind.LAMA,
            stage = Stage.INPAINTING,
            name = "LaMa Manga",
            note = "A 512 px crop, four channels: the masked image and the hole. The " +
                "slowest of the two and the cleanest on screentone and line work.",
            files = listOf("lama_512_int8.onnx"),
            licence = "lama-cleaner / advimman, Apache-2.0",
            isDefault = true,
        ),
        ModelChoice(
            id = "hayai_inpaint",
            kind = ModelKind.HAYAI_INPAINT,
            stage = Stage.INPAINTING,
            name = "Hayai Inpaint Nano",
            note = "Two tensors: the crop and the hole. Eight times faster, trained on Manga109, " +
                "so ink lines and panel borders come back cleanly. A screentone under the " +
                "lettering blurs instead of continuing, so LaMa stays the cleaner one on tone.",
            files = listOf("hayai_inpaint_nano_512.onnx"),
            licence = "JustANormalTinkerer/hayai-inpaint-nano, Apache-2.0",
        ),
    )

    /**
     * Who draws the hole LaMa fills.
     *
     * "From the detector" is the default and the old behaviour: the layout model
     * hands over its instance masks, AnimeText gets the ink guess. Picking the
     * layout model here instead runs it *only* to segment - its boxes are
     * discarded and the chosen detector's boxes are kept - so AnimeText can find
     * the text while the model decides which pixels are lettering.
     */
    val MASKERS: List<ModelChoice> = listOf(
        ModelChoice(
            id = "detector",
            kind = ModelKind.NONE,
            stage = Stage.DETECTION,
            name = "From the detector",
            note = "Whatever the selected detector supplies: the layout model's instance masks, " +
                "or the ink inside AnimeText's boxes. No extra download and no extra pass.",
            files = emptyList(),
            isDefault = true,
        ),
        ModelChoice(
            id = "rfdetr-528",
            kind = ModelKind.LAYOUT,
            stage = Stage.DETECTION,
            name = "Koharu Layout RF-DETR · masks only",
            note = "Runs the layout model over the page only to segment it, and takes the mask " +
                "from it, so a caption's dotted frame and a drawn arrow stay while the text " +
                "goes. Adds 131 MB and one full layout pass per page, and it marks a few " +
                "things that are not text.",
            files = listOf("layout.tflite"),
            licence = "koharu, AGPL-3.0",
        ),
        ModelChoice(
            id = "comic-text-mask",
            kind = ModelKind.TEXT_MASK,
            stage = Stage.DETECTION,
            name = "Comic text mask",
            note = "A 384 px text-or-not segmenter run on each text box, with a little " +
                "context, so the mask hugs the lettering and cannot mark art the detector " +
                "did not call text. About a tenth of a second a box; 57 MB.",
            files = listOf("comic_text_mask_384.onnx"),
            licence = "TareHimself/comic-text-mask, MIT",
        ),
    )

    fun detector(id: String): ModelChoice = DETECTORS.firstOrNull { it.id == id }
        ?: DETECTORS.firstOrNull { it.isDefault }
        ?: DETECTORS.first()

    fun ocr(id: String): ModelChoice = OCRS.firstOrNull { it.id == id }
        ?: OCRS.firstOrNull { it.isDefault }
        ?: OCRS.first()

    fun masker(id: String): ModelChoice = MASKERS.firstOrNull { it.id == id }
        ?: MASKERS.firstOrNull { it.isDefault }
        ?: MASKERS.first()

    fun inpaint(id: String): ModelChoice = INPAINTERS.firstOrNull { it.id == id }
        ?: INPAINTERS.firstOrNull { it.isDefault }
        ?: INPAINTERS.first()

    /** The files the given stages need under the given selection. */
    fun filesFor(
        stages: Collection<Stage>,
        detectorId: String,
        ocrId: String,
        inpaintId: String = "",
        maskId: String = "",
    ): List<String> {
        val wanted = ArrayList<String>()
        if (Stage.DETECTION in stages) wanted += detector(detectorId).files
        if (Stage.OCR in stages) wanted += ocr(ocrId).files
        if (Stage.INPAINTING in stages) wanted += inpaint(inpaintId).files
        // The masking model is read by detection and by nothing else: a run that
        // only reads text or fills an existing mask must not wait for 131 MB.
        if (Stage.DETECTION in stages) wanted += masker(maskId).files
        return wanted.distinct()
    }

    /** Every file the current selection names, for the missing-model banner. */
    fun activeFiles(
        detectorId: String,
        ocrId: String,
        inpaintId: String = "",
        maskId: String = "",
    ): List<String> =
        (detector(detectorId).files + ocr(ocrId).files + inpaint(inpaintId).files +
            masker(maskId).files).distinct()
}
