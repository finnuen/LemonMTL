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
     * What an install runs when it has no preference: the smallest of each
     * family plus the default bubble model, so a fresh install fetches about
     * 37 MB rather than the 237 MB the first (largest) detection entry would.
     * Without this flag the first entry would be the default.
     */
    val isDefault: Boolean = false,
)

/** Which engine runs a [ModelChoice]. */
enum class ModelKind {
    LAYOUT,
    ANIMETEXT,
    HAYAI,
    CHARSPOT,
    PADDLE,
    LAMA,
    HAYAI_INPAINT,
    TEXT_MASK,
    BUBBLE_RTDETR,
    BUBBLE_YOLO11,
    NONE,
}

object StageModels {

    val DETECTORS: List<ModelChoice> = listOf(
        ModelChoice(
            id = "rfdetr-528",
            kind = ModelKind.LAYOUT,
            stage = Stage.DETECTION,
            name = "Koharu Layout RF-DETR Seg 2XL",
            note = "Finds text, speech balloons, panels and sound effects together. This is " +
                "the only detector that marks the lettering itself instead of the whole box, " +
                "so frames and artwork around text survive the fill better. Large (131 MB) and slow.",
            files = listOf("layout.tflite"),
            licence = "koharu · AGPL-3.0",
        ),
        ModelChoice(
            id = "animetext-yolo12x",
            kind = ModelKind.ANIMETEXT,
            stage = Stage.DETECTION,
            name = "AnimeText YOLO12X",
            note = "The largest **AnimeText** size and usually the most accurate. At 226 MB the " +
                "model is slow to download and run — worth choosing for a chapter you process once.",
            files = listOf("animetext_yolo12x.onnx"),
            licence = "deepghs/AnimeText_yolo · GPL-3.0",
            scoreThreshold = 0.425f,
        ),
        ModelChoice(
            id = "animetext-yolo12l",
            kind = ModelKind.ANIMETEXT,
            stage = Stage.DETECTION,
            name = "AnimeText YOLO12L",
            note = "The best all-round size: nearly as accurate as X at half the size, and good " +
                "at small, slanted and sideways lettering. AnimeText finds text only, so speech " +
                "balloons become plain boxes; choose a bubble model under **Bubble detection** in " +
                "**Settings → Pipeline** to frame them.",
            files = listOf("animetext_yolo12l.onnx"),
            licence = "deepghs/AnimeText_yolo · GPL-3.0",
            scoreThreshold = 0.426f,
        ),
        ModelChoice(
            id = "animetext-yolo12m",
            kind = ModelKind.ANIMETEXT,
            stage = Stage.DETECTION,
            name = "AnimeText YOLO12M",
            note = "Almost as accurate as L in a smaller file, and faster. A good middle choice " +
                "for a mid-range phone.",
            files = listOf("animetext_yolo12m.onnx"),
            licence = "deepghs/AnimeText_yolo · GPL-3.0",
            scoreThreshold = 0.299f,
        ),
        ModelChoice(
            id = "animetext-yolo12s",
            kind = ModelKind.ANIMETEXT,
            stage = Stage.DETECTION,
            name = "AnimeText YOLO12S",
            note = "For an older phone: close to the larger sizes on ordinary pages, but faint " +
                "grey narration over screentone is the first thing lost.",
            files = listOf("animetext_yolo12s.onnx"),
            licence = "deepghs/AnimeText_yolo · GPL-3.0",
            scoreThreshold = 0.272f,
        ),
        ModelChoice(
            id = "animetext-yolo12n",
            kind = ModelKind.ANIMETEXT,
            stage = Stage.DETECTION,
            name = "AnimeText YOLO12N",
            note = "The default: the smallest and fastest **AnimeText** size. Fine on a slow phone, " +
                "but small print can be missed.",
            files = listOf("animetext_yolo12n.onnx"),
            licence = "deepghs/AnimeText_yolo · GPL-3.0",
            scoreThreshold = 0.251f,
            isDefault = true,
        ),
    )

    /**
     * Who finds speech balloons for the auto-fit pass.
     *
     * This is not a stage of its own: it runs right after detection when
     * "Auto-fit to bubble" is on. "From the detector" costs nothing and keeps
     * whatever the detection model found (the layout model has bubbles,
     * AnimeText has none). The two dedicated models fill the gap for a
     * text-only detector, or find a rounder outline than the detector's own
     * bubble box.
     */
    val BUBBLE_DETECTORS: List<ModelChoice> = listOf(
        ModelChoice(
            id = "detector",
            kind = ModelKind.NONE,
            stage = Stage.DETECTION,
            name = "From the detector",
            note = "Uses the speech balloons the detection model found, if any. Free — no extra " +
                "pass and no download. AnimeText finds text only, so that detector supplies no " +
                "bubbles for the fit.",
            files = emptyList(),
        ),
        ModelChoice(
            id = "comic-text-bubble",
            kind = ModelKind.BUBBLE_RTDETR,
            stage = Stage.DETECTION,
            name = "Comic text bubble detector",
            note = "Finds speech balloons and text blocks in addition to the text detector's " +
                "boxes. Best with AnimeText, which finds no bubbles; the layout model already " +
                "supplies balloon outlines. 11 MB and one extra pass per page.",
            files = listOf("comic_text_bubble_detector_int8.onnx"),
            licence = "ogkalu/comic-text-and-bubble-detector · Apache-2.0 " +
                "(int8 ONNX export: Sundowner123)",
            scoreThreshold = 0.30f,
            isDefault = true,
        ),
        ModelChoice(
            id = "speech-bubble-yolo11n",
            kind = ModelKind.BUBBLE_YOLO11,
            stage = Stage.DETECTION,
            name = "Speech bubble YOLO11n",
            note = "A YOLO11n segmenter trained on manga speech balloons. Best with AnimeText, " +
                "which finds no bubbles; the layout model already supplies balloon outlines. " +
                "The model also returns a mask that this app ignores. 12 MB and one 1600 px " +
                "pass per page.",
            files = listOf("speech_bubble_yolo11n.onnx"),
            licence = "huyvux3005/manga109-segmentation-bubble · Apache-2.0 " +
                "(ONNX export: NeuronCState)",
            scoreThreshold = 0.25f,
        ),
    )

    val OCRS: List<ModelChoice> = listOf(
        ModelChoice(
            id = "charspot-small",
            kind = ModelKind.CHARSPOT,
            stage = Stage.OCR,
            name = "Manga OCR CharSpot small",
            note = "Reads Japanese only, and is more reliable than nano on long or handwritten " +
                "lines. 42 MB.",
            files = listOf("charspot_small.onnx", "charspot_small_vocab.json"),
            licence = "muscgab/manga-ocr-charspot-small · CC BY-NC-SA 4.0",
            vocabPad = 6818,
            budgetCells = 256,
        ),
        ModelChoice(
            id = "charspot-nano",
            kind = ModelKind.CHARSPOT,
            stage = Stage.OCR,
            name = "Manga OCR CharSpot nano",
            note = "The default: reads Japanese only, at about a seventh of the small model's " +
                "size and faster, with a little less certainty on long or handwritten lines. 7 MB.",
            files = listOf("charspot_nano.onnx", "charspot_nano_vocab.json"),
            licence = "muscgab/manga-ocr-charspot-nano · CC BY-NC-SA 4.0",
            vocabPad = 6818,
            budgetCells = 196,
            isDefault = true,
        ),
        ModelChoice(
            id = "paddle-small",
            kind = ModelKind.PADDLE,
            stage = Stage.OCR,
            name = "PaddleOCR small (PP-OCRv6)",
            note = "A line-based reader for Chinese, Japanese, English and 46 Latin-script " +
                "languages; this reader does not read Korean. It finds the text lines itself, so " +
                "horizontal pages read well, while vertical Japanese columns come out rougher than " +
                "CharSpot reads them. The smaller of the two tiers, 30 MB.",
            files = listOf(
                "paddle_v6_small_det.onnx",
                "paddle_v6_small_rec.onnx",
                "paddle_v6_dict_18708.json",
            ),
            licence = "PaddlePaddle/PP-OCRv6 · Apache-2.0",
        ),
        ModelChoice(
            id = "paddle-medium",
            kind = ModelKind.PADDLE,
            stage = Stage.OCR,
            name = "PaddleOCR medium (PP-OCRv6)",
            note = "The same line-based reader for Chinese, Japanese, English and 46 " +
                "Latin-script languages (no Korean), and the more accurate of the two tiers " +
                "for dense or hard-to-read pages. 133 MB and slow to download.",
            files = listOf(
                "paddle_v6_medium_det.onnx",
                "paddle_v6_medium_rec.onnx",
                "paddle_v6_dict_18708.json",
            ),
            licence = "PaddlePaddle/PP-OCRv6 · Apache-2.0",
        ),
        ModelChoice(
            id = "hayai-v27",
            kind = ModelKind.HAYAI,
            stage = Stage.OCR,
            name = "Hayai OCR v2.7 Supernova",
            note = "Reads Japanese and Korean, one token at a time with its own tokenizer. " +
                "Batches text boxes whose crops are alike, follows vertical and turned text, " +
                "and takes about a second per box. The largest reader, 191 MB.",
            files = listOf("hayai_prefill_int4.onnx", "hayai_decode_int8.onnx"),
            licence = "JustANormalTinkerer/hayai-ocr-v2.7-supernova-onnx · Apache-2.0",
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
            note = "Repaints the artwork behind removed lettering. The cleanest result on " +
                "screentone, gradients and fine lines, and the slowest inpainter. 59 MB.",
            files = listOf("lama_512_int8.onnx"),
            licence = "lama-cleaner / advimman · Apache-2.0",
        ),
        ModelChoice(
            id = "hayai_inpaint",
            kind = ModelKind.HAYAI_INPAINT,
            stage = Stage.INPAINTING,
            name = "Hayai Inpaint Nano",
            note = "Repaints the artwork behind removed lettering about eight times faster than " +
                "**LaMa Manga**. Good on most pages; screentone under the lettering can come out " +
                "slightly soft. 9 MB.",
            files = listOf("hayai_inpaint_nano_512.onnx"),
            licence = "JustANormalTinkerer/hayai-inpaint-nano · Apache-2.0",
            isDefault = true,
        ),
    )

    /**
     * Who draws the hole the inpainter fills.
     *
     * "From the detector" is the default and costs nothing: the detector's own
     * mask, whether that is the layout model's instance masks or AnimeText's ink
     * inside its boxes. The comic text mask is a model of its own that reads each
     * box and marks just the lettering.
     */
    val MASKERS: List<ModelChoice> = listOf(
        ModelChoice(
            id = "detector",
            kind = ModelKind.NONE,
            stage = Stage.MASKING,
            name = "From the detector",
            note = "Uses the mask detection already wrote: the layout model marks the lettering " +
                "itself, and AnimeText marks the ink the detector can pick out inside each box. " +
                "Free — no extra pass or download, and **Masking** keeps the stored mask.",
            files = emptyList(),
            isDefault = true,
        ),
        ModelChoice(
            id = "comic-text-mask",
            kind = ModelKind.TEXT_MASK,
            stage = Stage.MASKING,
            name = "Comic text mask",
            note = "Marks only the lettering inside each text box, so frames, borders and " +
                "drawings stay. It needs text boxes to work from, and masks selected boxes " +
                "including hand-drawn ones. About a second per box; 55 MB.",
            files = listOf("comic_text_mask_384.onnx"),
            licence = "TareHimself/comic-text-mask · MIT",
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

    fun bubble(id: String): ModelChoice = BUBBLE_DETECTORS.firstOrNull { it.id == id }
        ?: BUBBLE_DETECTORS.firstOrNull { it.isDefault }
        ?: BUBBLE_DETECTORS.first()

    fun inpaint(id: String): ModelChoice = INPAINTERS.firstOrNull { it.id == id }
        ?: INPAINTERS.firstOrNull { it.isDefault }
        ?: INPAINTERS.first()

    /** Every choice, across the stage lists. */
    fun all(): List<ModelChoice> =
        DETECTORS + BUBBLE_DETECTORS + OCRS + INPAINTERS + MASKERS

    /**
     * The files of [choice] that no other installed choice still needs.
     *
     * The PaddleOCR small and medium tiers share one dictionary
     * (`paddle_v6_dict_18708.json`): deleting one tier must not take the copy
     * the other still uses. The last installed tier removes it; a choice that
     * is only partly downloaded is not installed, so its missing files are
     * fetched with the rest of it anyway.
     */
    fun filesToDelete(choice: ModelChoice, installed: (ModelChoice) -> Boolean): List<String> {
        val keep = all()
            .filter { it != choice && it.files.isNotEmpty() && installed(it) }
            .flatMap { it.files }
            .toSet()
        return choice.files.filterNot { it in keep }
    }

    /** The files the given stages need under the given selection. */
    fun filesFor(
        stages: Collection<Stage>,
        detectorId: String,
        ocrId: String,
        inpaintId: String = "",
        maskId: String = "",
        bubbleId: String = "",
        bubbleFit: Boolean = false,
    ): List<String> {
        val wanted = ArrayList<String>()
        if (Stage.DETECTION in stages) {
            wanted += detector(detectorId).files
            // The bubble model is part of detection, not a stage of its own;
            // it is only fetched when the auto-fit pass will actually run.
            if (bubbleFit) wanted += bubble(bubbleId).files
        }
        if (Stage.OCR in stages) wanted += ocr(ocrId).files
        if (Stage.INPAINTING in stages) wanted += inpaint(inpaintId).files
        // The masking model belongs to its own stage: a run that only reads
        // text or fills an existing mask must not wait for 55 MB.
        if (Stage.MASKING in stages) wanted += masker(maskId).files
        return wanted.distinct()
    }

    /** Every file the current selection names, for the missing-model banner. */
    fun activeFiles(
        detectorId: String,
        ocrId: String,
        inpaintId: String = "",
        maskId: String = "",
        bubbleId: String = "",
        bubbleFit: Boolean = false,
    ): List<String> =
        (detector(detectorId).files + ocr(ocrId).files + inpaint(inpaintId).files +
            masker(maskId).files + (if (bubbleFit) bubble(bubbleId).files else emptyList()))
            .distinct()

    /**
     * Every file the default choice of each stage names (1.537): what a fresh
     * install downloads, and what the missing-model banner offers as
     * `Download defaults`.
     */
    fun defaultFiles(bubbleFit: Boolean): List<String> = activeFiles(
        detector("").id,
        ocr("").id,
        inpaint("").id,
        masker("").id,
        bubble("").id,
        bubbleFit,
    )
}
