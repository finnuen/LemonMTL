package lemon.mtl.ai

import lemon.mtl.model.Stage

/**
 * The models a stage can run.
 *
 * One place names each choice, the files it needs and what it does, so the
 * Settings dropdown, the download check and the engines cannot disagree about
 * which model is installed. The file names are the ones in
 * `assets/models_remote.json`; the weights themselves are downloaded, never
 * bundled.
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
)

/** Which engine runs a [ModelChoice]. */
enum class ModelKind { LAYOUT, ANIMETEXT, HAYAI, CHARSPOT, LAMA, MIGAN }

object StageModels {

    val DETECTORS: List<ModelChoice> = listOf(
        ModelChoice(
            id = "rfdetr-528",
            kind = ModelKind.LAYOUT,
            stage = Stage.DETECTION,
            name = "Koharu Layout RF-DETR Seg 2XL",
            note = "Text, bubbles, panels and sound effects in one model, run over overlapping " +
                "tiles so small lettering survives the 528 px input. Instance masks follow the " +
                "lettering, and a balloon's paper is what the fill samples.",
            files = listOf("layout.tflite"),
            licence = "koharu, AGPL-3.0",
        ),
        ModelChoice(
            id = "animetext-yolo12l",
            kind = ModelKind.ANIMETEXT,
            stage = Stage.DETECTION,
            name = "AnimeText YOLO12L",
            note = "Text blocks only, and no instance masks: fills follow the lettering inside " +
                "each box. No bubbles, panels or sound effects, so balloons are drawn as plain " +
                "boxes and per-balloon paper sampling is unavailable.",
            files = listOf("animetext_yolo12l.onnx"),
            licence = "deepghs/AnimeText_yolo, GPL-3.0",
        ),
    )

    val OCRS: List<ModelChoice> = listOf(
        ModelChoice(
            id = "hayai-v27",
            kind = ModelKind.HAYAI,
            stage = Stage.OCR,
            name = "Hayai OCR v2.7 Supernova",
            note = "A token-by-token reader. Batches a page's boxes whose crops are alike, " +
                "follows vertical and turned text, and decodes with the model's own tokenizer.",
            files = listOf("hayai_prefill_int4.onnx", "hayai_decode_int8.onnx"),
            licence = "JustANormalTinkerer/hayai-ocr-v2.7-supernova-onnx",
        ),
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
                "long or hand-lettered lines.",
            files = listOf("charspot_nano.onnx", "charspot_nano_vocab.json"),
            licence = "muscgab/manga-ocr-charspot-nano, CC BY-NC-SA 4.0",
            vocabPad = 6818,
            budgetCells = 196,
        ),
    )

    /**
     * Inpainting runs inside a mask, so the model only sees the region left over
     * after the flat fills and Telea — it decides what the artwork behind
     * lettering looks like, and nothing else.
     */
    val INPAINTERS: List<ModelChoice> = listOf(
        ModelChoice(
            id = "lama",
            kind = ModelKind.LAMA,
            stage = Stage.INPAINTING,
            name = "LaMa Manga",
            note = "A 512 px crop, four channels: the masked image and the hole. Rebuilds " +
                "screentone and line work that the flat fills cannot; it ships inside the APK.",
            // Bundled: nothing to download.
            files = emptyList(),
            licence = "lama-cleaner / advimman, Apache-2.0",
        ),
        ModelChoice(
            id = "migan",
            kind = ModelKind.MIGAN,
            stage = Stage.INPAINTING,
            name = "MI-GAN 512",
            note = "Trained on Places2 for phones, and about five times faster than LaMa on a " +
                "page. It keeps a dense box's frame line and the tone around it where LaMa " +
                "flattens both, but it is a photo inpainter: on a large hole it fills the " +
                "paper with an object instead of leaving it blank. Try it on a chapter; it is " +
                "not the safe default.",
            files = listOf("migan.onnx"),
            licence = "Picsart AI Research, MIT (weights); Places2 for training",
        ),
    )

    fun detector(id: String): ModelChoice = DETECTORS.firstOrNull { it.id == id } ?: DETECTORS.first()

    fun ocr(id: String): ModelChoice = OCRS.firstOrNull { it.id == id } ?: OCRS.first()

    fun inpaint(id: String): ModelChoice =
        INPAINTERS.firstOrNull { it.id == id } ?: INPAINTERS.first()

    /**
     * The files the given stages need under the given selection. LaMa names
     * nothing: it ships in the APK.
     */
    fun filesFor(
        stages: Collection<Stage>,
        detectorId: String,
        ocrId: String,
        inpaintId: String = "",
    ): List<String> {
        val wanted = ArrayList<String>()
        if (Stage.DETECTION in stages) wanted += detector(detectorId).files
        if (Stage.OCR in stages) wanted += ocr(ocrId).files
        if (Stage.INPAINTING in stages) wanted += inpaint(inpaintId).files
        return wanted.distinct()
    }

    /** Every file the current selection names, for the missing-model banner. */
    fun activeFiles(detectorId: String, ocrId: String, inpaintId: String = ""): List<String> =
        (detector(detectorId).files + ocr(ocrId).files + inpaint(inpaintId).files).distinct()
}
