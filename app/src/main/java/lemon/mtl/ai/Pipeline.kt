package lemon.mtl.ai

import lemon.mtl.domain.literalText
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import lemon.mtl.data.CleanupOverlay
import lemon.mtl.data.ProjectRepository
import lemon.mtl.data.SettingsRepository
import lemon.mtl.model.Box
import lemon.mtl.model.EffectiveRun
import lemon.mtl.model.Page
import lemon.mtl.model.PageStatus
import lemon.mtl.domain.BubbleFit
import lemon.mtl.domain.detectionBox
import lemon.mtl.domain.maskFrames
import lemon.mtl.domain.pageProgressName
import lemon.mtl.domain.pluralize
import lemon.mtl.model.Project
import lemon.mtl.model.Region
import lemon.mtl.model.RegionKind
import lemon.mtl.model.Stage
import lemon.mtl.model.TextLayer
import lemon.mtl.model.WritingMode
import lemon.mtl.model.withDefaults
import lemon.mtl.render.PageRenderer
import lemon.mtl.render.TextFit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Runs the five stages over the selected pages, one page at a time (1.224):
 * detection (with the bubble model), masking, inpainting, OCR, then
 * translation, before the next page starts.
 *
 * A page's stages depend on what it still needs: a resumed page runs only the
 * stages the run log has not marked finished, and a page with no source text
 * is not translated. A stage that fails on a page skips that page's later
 * stages and the run continues with the next page, unless *Skip failed pages*
 * is off. After repeated failures for one stage the caller gives that stage up
 * for the rest of the run (1.566): later pages stop at it, so its earlier
 * stages still run while it and the stages after it are skipped.
 */
class Pipeline(
    private val context: Context,
    private val projects: ProjectRepository,
    private val settings: SettingsRepository,
) {

    /**
     * One progress report. [fraction] is already the run's overall share, not
     * a per-stage one: the pipeline weights the stages and the pages, so the
     * strip never has to guess and never jumps backwards between stages.
     */
    data class Progress(
        val stage: Stage,
        val message: String,
        val fraction: Float,
        /** The page this report belongs to, for the project-list title. */
        val pageId: String? = null,
        /** This page's 1-based place in the run and how many pages it has. */
        val pageIndex: Int = 0,
        val pageTotal: Int = 0,
    )

    private var detector: PageDetector? = null
    /** The detector's model id and thresholds the cached instance was built with. */
    private var detectorKey: String? = null
    /** The dedicated bubble model, when auto-fit to bubble asks for one. */
    private var bubbleDetector: BubbleDetector? = null
    private var bubbleKey: String? = null
    /** The per-box text masker, when that is the masking choice. */
    private var textMasker: TextMaskModel? = null
    private var textMaskerKey: String? = null
    private var ocr: PageOcr? = null
    /** The OCR model id the cached reader was built with. */
    private var ocrKey: String? = null
    private var inpaint: InpaintEngine? = null
    /** Thread count the cached interpreters were opened with; -1 until set. */
    private var engineThreads = -1

    /**
     * The run being worked on: the project's language pair and guidance, with
     * the app's stage models. The view model sets it before a run and before a
     * page job; null means "whatever Settings says", which is what a project
     * that never opened the sheet wants. One run at a time touches the engines
     * (`runGate`), so one field is enough. The stage set itself is passed to
     * [run] for each execution.
     */
    private var run: EffectiveRun? = null

    /** Points the engines and the translator at [effective]'s choices. */
    fun useRun(effective: EffectiveRun) {
        run = effective
    }

    /**
     * The provider step that answered last in the current run. A failed step
     * moves to the next one in the chain and stays there for the rest of the
     * run; [resetProviderFailover] gives the next run the first again. The
     * candidate includes the fallback's own model, so two Gemini models are
     * distinct steps.
     */
    private var preferredCandidate: ProviderCandidate? = null

    fun resetProviderFailover() {
        preferredCandidate = null
    }

    /** The model a chain step uses: its fallback model, or the provider's main model. */
    private fun candidateModel(candidate: ProviderCandidate): String =
        candidate.model?.takeIf { it.isNotBlank() } ?: settings.model(candidate.providerId)

    /** Chain steps that have what they need to translate now. */
    private fun providerCandidates(): List<ProviderCandidate> =
        settings.providerChain().filter { candidate ->
            val id = candidate.providerId
            val hasAccess = if (Providers.isCustom(id)) {
                settings.key(id).isNotBlank() || settings.base(id).isNotBlank()
            } else {
                settings.key(id).isNotBlank()
            }
            val needsModel = Providers.kindOf(id) != Provider.Kind.DEEPL
            hasAccess && (!needsModel || candidateModel(candidate).isNotBlank())
        }

    private fun detectorModel(): String = run?.detectorModel ?: settings.detectorModel
    private fun ocrModel(): String = run?.ocrModel ?: settings.ocrModel
    private fun inpaintModel(): String = run?.inpaintModel ?: settings.inpaintModel
    private fun maskModel(): String = run?.maskModel ?: settings.maskModel


    /**
     * Threading is read when a run starts. A changed count closes the cached
     * interpreters so they reopen with the new setting; nothing is closed while
     * the pipeline is using it.
     */
    private fun applyThreading() {
        val threads = Threading.threadsFor(settings.threadMode())
        if (threads == engineThreads) return
        PipelineLog.line("threading: ${settings.threadMode()} -> $threads thread(s)")
        detector?.close()
        bubbleDetector?.close()
        textMasker?.close()
        ocr?.close()
        inpaint?.close()
        detector = null
        detectorKey = null
        bubbleDetector = null
        bubbleKey = null
        textMasker = null
        textMaskerKey = null
        ocr = null
        ocrKey = null
        inpaint = null
        inpaintKey = null
        engineThreads = threads
    }

    /**
     * The detection model and thresholds are read from Settings each run; a
     * changed slider or a different model rebuilds the detector instead of
     * silently keeping the old one.
     */
    private fun detector(): PageDetector {
        val choice = StageModels.detector(detectorModel())
        val key = "${choice.id}/${settings.textThreshold}/" +
            "${settings.bubbleThreshold}/${settings.panelThreshold}/" +
            "${settings.removeCombinedBoxes}/${settings.combinedBoxCoverage}"
        val current = detector
        if (current != null && detectorKey == key) return current
        current?.close()
        val created: PageDetector = when (choice.kind) {
            ModelKind.ANIMETEXT -> AnimeTextDetector(
                file = choice.files.first(),
                scoreThreshold = choice.scoreThreshold,
                dropCombinedBoxes = settings.removeCombinedBoxes,
                combinedBoxCoverage = settings.combinedBoxCoverage,
                threads = engineThreads,
            )

            else -> LayoutDetector(
                context,
                settings.textThreshold,
                settings.bubbleThreshold,
                settings.panelThreshold,
                engineThreads,
                combinedBoxCoverage = settings.combinedBoxCoverage,
            )
        }
        PipelineLog.line("detector: ${choice.name}")
        detector = created
        detectorKey = key
        return created
    }

    /**
     * The dedicated balloon model, or null for "From the detector".
     *
     * Like the text masker it is not a [PageDetector]: it answers only bubbles,
     * and only the auto-fit pass asks for it. It is cached for the same reason
     * as every other graph, and closed when the threading changes.
     */
    private fun bubbleDetector(): BubbleDetector? {
        val choice = StageModels.bubble(settings.bubbleModel)
        if (choice.kind == ModelKind.NONE) return null
        val key = "${choice.id}/${engineThreads}"
        val current = bubbleDetector
        if (current != null && bubbleKey == key) return current
        current?.close()
        val created: BubbleDetector = when (choice.kind) {
            ModelKind.BUBBLE_RTDETR -> ComicTextBubbleDetector(
                file = choice.files.first(),
                scoreThreshold = choice.scoreThreshold,
                threads = engineThreads,
            )

            ModelKind.BUBBLE_YOLO11 -> SpeechBubbleYoloDetector(
                file = choice.files.first(),
                scoreThreshold = choice.scoreThreshold,
                threads = engineThreads,
            )

            else -> return null
        }
        PipelineLog.line("bubble detection: ${choice.name}")
        bubbleDetector = created
        bubbleKey = key
        return created
    }

    /**
     * The per-box text masker, when that is the masking choice.
     *
     * It answers a mask for each text box rather than for the page, so it is not
     * a [PageDetector] and gets its own cache: the model file is opened once per
     * process and closed when the threading changes.
     */
    private fun textMasker(): TextMaskModel? {
        val choice = StageModels.masker(maskModel())
        if (choice.kind != ModelKind.TEXT_MASK) return null
        val key = "${choice.id}/${engineThreads}"
        val current = textMasker
        if (current != null && textMaskerKey == key) return current
        current?.close()
        val created = TextMaskModel(choice.files.first(), engineThreads)
        PipelineLog.line("masking model: ${choice.name}")
        textMasker = created
        textMaskerKey = key
        return created
    }

    /**
     * The mask model's answer, plus the detector's own ink for any box it missed.
     *
     * A union of both would be wrong in the other direction: the ink of every
     * box would come back and drag the frames and arrows with it. Only a box the
     * model read as empty falls back to ink.
     */
    private fun maskFromSegmentation(
        source: Bitmap,
        texts: List<TextLayer>,
        segmented: Bitmap?,
    ): Bitmap? {
        if (segmented == null) return null
        val width = segmented.width
        val height = segmented.height
        val pixels = IntArray(width * height)
        segmented.getPixels(pixels, 0, width, 0, 0, width, height)
        // The page at mask scale, to tell which cells of a box are its ink: a
        // box the model did not see can still catch a stray cell or two of its
        // coarse plane, and "some cell is masked" would then leave the
        // lettering out in the cold.
        val pagePixels = IntArray(source.width * source.height)
        source.getPixels(pagePixels, 0, source.width, 0, 0, source.width, source.height)
        val pageWidth = source.width
        val uncovered = ArrayList<TextLayer>()
        for (layer in texts) {
            val box = layer.detectionBox
            val left = (box.left * TextMask.SCALE).toInt().coerceIn(0, width - 1)
            val top = (box.top * TextMask.SCALE).toInt().coerceIn(0, height - 1)
            val right = (box.right * TextMask.SCALE).toInt().coerceIn(left + 1, width)
            val bottom = (box.bottom * TextMask.SCALE).toInt().coerceIn(top + 1, height)
            var ink = 0
            var maskedInk = 0
            for (y in top until bottom) {
                val sourceY = (y / TextMask.SCALE).toInt().coerceIn(0, source.height - 1)
                val row = y * width
                for (x in left until right) {
                    val sourceX = (x / TextMask.SCALE).toInt().coerceIn(0, pageWidth - 1)
                    val color = pagePixels[sourceY * pageWidth + sourceX]
                    val luma = (android.graphics.Color.red(color) * 54 +
                        android.graphics.Color.green(color) * 183 +
                        android.graphics.Color.blue(color) * 19) shr 8
                    if (luma >= 100) continue
                    ink++
                    if (android.graphics.Color.red(pixels[row + x]) >= 127) maskedInk++
                }
            }
            // A box with almost no ink has nothing to mask; one whose ink the
            // model covered less than half of is a box it did not read.
            if (ink > 20 && maskedInk * 2 < ink) uncovered += layer
        }
        if (uncovered.isEmpty()) return segmented
        val fallback = TextMask.build(
            source.width,
            source.height,
            planes = emptyList(),
            source = source,
            inkBoxes = uncovered.map { it.detectionBox to it.angle },
        ) ?: return segmented
        if (fallback.width != width || fallback.height != height) {
            fallback.recycle()
            return segmented
        }
        val extra = IntArray(width * height)
        fallback.getPixels(extra, 0, width, 0, 0, width, height)
        fallback.recycle()
        var added = 0
        for (index in pixels.indices) {
            if (android.graphics.Color.red(extra[index]) >= 127 &&
                android.graphics.Color.red(pixels[index]) < 127
            ) {
                pixels[index] = -1
                added++
            }
        }
        PipelineLog.line(
            "mask: ${uncovered.size} of ${texts.size} box(es) fell back to ink, " +
                "$added cell(s) added",
        )
        val union = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        union.setPixels(pixels, 0, width, 0, 0, width, height)
        return union
    }

    /** The OCR model is read the same way: a different reader is a new instance. */
    private fun ocr(): PageOcr {
        val choice = StageModels.ocr(ocrModel())
        val current = ocr
        if (current != null && ocrKey == choice.id) return current
        current?.close()
        val created: PageOcr = when (choice.kind) {
            ModelKind.HAYAI -> OcrEngine(context, engineThreads)

            ModelKind.CHARSPOT -> CharSpotOcr(
                file = choice.files.first { it.endsWith(".onnx") },
                vocabFile = choice.files.first { it.endsWith(".json") },
                vocabPad = choice.vocabPad,
                budgetCells = choice.budgetCells,
                name = choice.name,
                threads = engineThreads,
            )

            ModelKind.PADDLE -> PaddleOcr(
                detFile = choice.files.first { it.endsWith("_det.onnx") },
                recFile = choice.files.first { it.endsWith("_rec.onnx") },
                dictFile = choice.files.first { it.endsWith(".json") },
                name = choice.name,
                threads = engineThreads,
            )

            else -> error("No reader is built for ${choice.kind}")
        }
        PipelineLog.line("ocr: ${choice.name}")
        ocr = created
        ocrKey = choice.id
        return created
    }

    /** The inpainting model and flat-fill setting the cached engine was built with. */
    private var inpaintKey: String? = null

    /**
     * Reading the model choice per run, like the other stages: a different
     * inpainter is a different engine, and the flat fills in front of it do not
     * change.
     */
    private fun inpaint(): InpaintEngine {
        val choice = StageModels.inpaint(inpaintModel())
        val key = choice.id
        val current = inpaint
        if (current != null && inpaintKey == key) return current
        current?.close()
        val created = InpaintEngine(context, engineThreads, choice)
        PipelineLog.line("inpainting: ${choice.name}")
        inpaint = created
        inpaintKey = key
        return created
    }

    suspend fun run(
        project: Project,
        pages: List<Page>,
        stages: Set<Stage>,
        /**
         * What is still to run on one page. A resumed run has finished some
         * stages on some pages; the plan must not repeat detection or OCR on a
         * page whose boxes and text are already saved.
         */
        stagesForPage: (Page) -> Set<Stage> = { stages },
        textIds: Set<String>? = null,
        /** The fill-time mask growth for this run; the settings value otherwise. */
        maskDilation: Int = settings.maskDilation,
        onProgress: (Progress) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        /**
         * A stage's page, ready to commit. [previous] is the page as the run
         * saw it before that stage, so a caller can tell an edit made while
         * the stage ran from the stage's own change.
         */
        onPageUpdated: (page: Page, stage: Stage, previous: Page?) -> Unit = { _, _, _ -> },
        /** A stage failed on one page; true when that stage is given up for the rest of the run. */
        onPageFailed: (page: Page, stage: Stage, message: String) -> Boolean = { _, _, _ -> false },
        /** True when a previous plan in this session already gave [stage] up (1.566). */
        isStageSkipped: (Stage) -> Boolean = { false },
        /** Called once when [stage] is given up for the rest of the run (1.566). */
        onStageSkipped: (Stage, String) -> Unit = { _, _ -> },
        /** A remaining page stopped at an already given-up [stage]; mark it (1.567). */
        onPageSkipped: (page: Page, stage: Stage) -> Unit = { _, _ -> },
        /**
         * Called where the run may stop safely - before every stage of every
         * page, the translation request included. Suspends while the run is
         * paused; the native engines are never held across it.
         */
        onPausePoint: suspend () -> Unit = {},
        /** Per-run stage timings for About → Run timing summary; null for jobs that do not report. */
        timing: RunTiming? = null,
    ): Project = withContext(Threading.cpu) {
        applyThreading()
        var current = project
        // Stages given up for the rest of this run after repeated failures
        // (1.566). A page stops at such a stage; earlier stages still run.
        val skippedStages = HashSet<Stage>()
        val ordered = pages.sortedBy { page -> project.pages.indexOfFirst { it.id == page.id } }
        /**
         * A page as the run's progress messages name it (1.223): `page 4` - its
         * place in the project - when the run covers one page, and `page 1 of 3`
         * - its place in the run and how many pages it will process - when it
         * covers more. The file name is not shown: a chapter's `00142` means
         * nothing to someone watching the notification.
         */
        fun pageName(page: Page): String =
            pageProgressName(project, page, ordered.indexOfFirst { it.id == page.id } + 1, ordered.size)
        // One order for the whole app: detection, masking, inpainting, OCR,
        // translation. Each stage owns a share of its page's slice sized by how
        // long it usually takes, so a run that ticks one stage still owns the
        // whole bar and the bar never goes backwards.
        val weights = mapOf(
            Stage.DETECTION to 0.22f,
            Stage.MASKING to 0.08f,
            Stage.INPAINTING to 0.50f,
            Stage.OCR to 0.10f,
            Stage.TRANSLATION to 0.10f,
        )
        // Page-major (1.224): each page runs its own stages in order, so the
        // bar is weighted per page. A page a resume has partly finished carries
        // only the stages it still runs, which keeps the denominator honest.
        val pageStages: Map<String, List<Stage>> = ordered.associate { page ->
            page.id to Stage.entries.filter { it in stages && it in stagesForPage(page) }
        }
        val pageWeights: Map<String, Float> = pageStages.mapValues { (_, list) ->
            list.sumOf { (weights[it] ?: 0.1f).toDouble() }.toFloat()
        }
        val totalWeight = pageWeights.values.sum().coerceAtLeast(0.0001f)
        // How much of the bar the pages before this one own, so a page's share
        // starts where the previous page's ended and the bar never goes back.
        val weightBefore = HashMap<String, Float>(ordered.size)
        var walked = 0f
        for (page in ordered) {
            weightBefore[page.id] = walked
            walked += pageWeights[page.id] ?: 0f
        }
        fun report(index: Int, stage: Stage, message: String, fraction: Float) {
            val page = ordered.getOrNull(index) ?: return
            val list = pageStages[page.id] ?: emptyList()
            // A stage the page does not run has no slice to report into; an
            // unexpected callback must not push the bar past the next page.
            if (stage !in list) return
            val offset = list.takeWhile { it != stage }
                .sumOf { (weights[it] ?: 0.1f).toDouble() }
                .toFloat()
            val share = weights[stage] ?: 0.1f
            val overall = (
                (weightBefore[page.id] ?: 0f) +
                    offset +
                    share * fraction.coerceIn(0f, 1f)
                ) / totalWeight
            onProgress(
                Progress(
                    stage = stage,
                    message = message,
                    fraction = overall.coerceIn(0f, 1f),
                    pageId = page.id,
                    pageIndex = index + 1,
                    pageTotal = ordered.size,
                ),
            )
        }

        suspend fun inpaintOne(index: Int, working: Page): Page =
            if (textIds != null) {
                // Per-textbox: only the boxes this run targets are filled,
                // and the result is composited onto the existing overlay.
                // With masking selected, the mask the stage just patched is
                // the hole; otherwise the box's own lettering is.
                inpaintLayers(
                    projectId = project.id,
                    page = working,
                    ids = textIds,
                    // Whichever stage produced the stored mask this run, the
                    // fill reads it: a resumed page has masking finished.
                    fromMask = Stage.MASKING in stages,
                    maskDilation = maskDilation,
                ) { message, fraction ->
                    report(index, Stage.INPAINTING, message, fraction)
                }
            } else {
                // Always a fresh overlay: compositing onto the old one kept
                // the previous (possibly wrong) fills and made a re-run a no-op.
                report(index, Stage.INPAINTING, "Inpainting ${pageName(working)}", 0f)
                inpaintPage(project.id, working, maskDilation) { fraction ->
                    report(index, Stage.INPAINTING, "Inpainting ${pageName(working)}", fraction)
                }
            }

        suspend fun detectOn(index: Int, page: Page) {
            var working = current.pages.firstOrNull { it.id == page.id } ?: return
            if (Stage.DETECTION !in stagesForPage(working) || isCancelled()) return
            report(index, Stage.DETECTION, "Detecting ${pageName(working)}", 0f)
            // Detect first, then commit. The previous boxes, cleanup and
            // mask stay until the new analysis exists, so a failed
            // detection cannot leave the page empty on disk.
            val before = working
            working = detect(
                project.id,
                working,
                isCancelled,
                onProgress = { fraction, message ->
                    report(index, Stage.DETECTION, message, fraction)
                },
                name = pageName(working),
                timing = timing,
            )
            if (isCancelled()) return
            current = replace(current, working)
            onPageUpdated(working, Stage.DETECTION, before)
        }

        suspend fun maskOn(index: Int, page: Page) {
            var working = current.pages.firstOrNull { it.id == page.id } ?: return
            if (Stage.MASKING !in stagesForPage(working) || isCancelled()) return
            report(index, Stage.MASKING, "Masking ${pageName(working)}", 0f)
            val before = working
            val started = System.nanoTime()
            working = if (textIds != null) {
                maskBoxes(project.id, working, textIds, isCancelled) { fraction, message ->
                    report(index, Stage.MASKING, message, fraction)
                }
            } else {
                mask(
                    project.id,
                    working,
                    isCancelled,
                    onProgress = { fraction, message ->
                        report(index, Stage.MASKING, message, fraction)
                    },
                    name = pageName(working),
                )
            }
            timing?.addMasking((System.nanoTime() - started) / 1_000_000)
            if (isCancelled()) return
            current = replace(current, working)
            // A "From the detector" run keeps the mask detection wrote;
            // committing it still marks the stage finished for a resume.
            onPageUpdated(working, Stage.MASKING, before)
        }

        suspend fun readOn(index: Int, page: Page) {
            var working = current.pages.firstOrNull { it.id == page.id } ?: return
            if (Stage.OCR !in stagesForPage(working) || isCancelled()) return
            val targets = working.text.filter { it.visible && (textIds == null || it.id in textIds) }
            if (targets.isEmpty()) return
            // Read, then commit. A box whose crop fails keeps its previous
            // source and translation and marks the page as partially read; a
            // read in which every crop fails throws, so the previous text stays
            // on disk and the stage is not marked finished (1.560).
            val before = working
            val started = System.nanoTime()
            working = recognize(
                project.id,
                working,
                textIds,
                onProgress = { fraction, message ->
                    report(index, Stage.OCR, message, fraction)
                },
                name = pageName(working),
            )
            timing?.addOcr((System.nanoTime() - started) / 1_000_000)
            if (isCancelled()) return
            current = replace(current, working)
            onPageUpdated(working, Stage.OCR, before)
        }

        suspend fun fillOn(index: Int, page: Page) {
            val working = current.pages.firstOrNull { it.id == page.id } ?: return
            if (Stage.INPAINTING !in stagesForPage(working) || isCancelled()) return
            val before = working
            val started = System.nanoTime()
            val filled = inpaintOne(index, working)
            timing?.addInpaint((System.nanoTime() - started) / 1_000_000)
            // The engine stops between tiles; a result that arrived after Stop
            // must not be committed as finished.
            if (isCancelled()) return
            current = replace(current, filled)
            onPageUpdated(filled, Stage.INPAINTING, before)
        }

        /** Pages whose translation arrived in this run, for the failure text. */
        var translatedPages = 0

        /**
         * The words for one page, after its own boxes, mask and fill. One page
         * per request: a provider counts requests, so a chapter costs one per
         * page - the price of an answer that fits the read timeout and an
         * output ceiling, and of a failure that costs one page.
         */
        suspend fun translateOn(index: Int, page: Page) {
            val working = current.pages.firstOrNull { it.id == page.id } ?: return
            if (Stage.TRANSLATION !in stagesForPage(working) || isCancelled()) return
            val hasText = working.text.any {
                it.source.isNotBlank() && (textIds == null || it.id in textIds)
            }
            if (!hasText) return
            report(index, Stage.TRANSLATION, "Translating ${pageName(working)}", 0f)
            // The page as it was before the answer arrived: a translation typed
            // while the request was in flight is the user's, and the commit
            // must leave it alone.
            val before = working
            val started = System.nanoTime()
            val batch = translatePages(
                project.id,
                current,
                listOf(working),
                textIds,
                translatedBefore = translatedPages,
            ) { message, fraction ->
                report(index, Stage.TRANSLATION, message, fraction)
            }
            timing?.addTranslator((System.nanoTime() - started) / 1_000_000)
            current = batch.project
            if (page.id in batch.translated) {
                // Only a page whose translation really arrived is committed for
                // the stage; a failed one stays unfinished for a resume.
                current.pages.firstOrNull { it.id == page.id }?.let {
                    onPageUpdated(it, Stage.TRANSLATION, before)
                }
                translatedPages += batch.translated.size
            }
            for (failed in batch.failures) {
                val failedPage = current.pages.firstOrNull { it.id == failed.page.id } ?: failed.page
                if (onPageFailed(failedPage, Stage.TRANSLATION, failed.message)) {
                    if (skippedStages.add(Stage.TRANSLATION)) {
                        onStageSkipped(Stage.TRANSLATION, failed.message)
                    }
                }
            }
            // A provider-wide failure stops translation; with Skip failed pages
            // on the page loop below gives the stage up instead of stopping the
            // whole run (1.566).
            batch.failure?.let { throw RunStopped(it) }
        }

        // Page-major (1.224): one page at a time, its stages in the order the
        // list shows - boxes, mask, fill, read, then the words. A chapter now
        // finishes page by page, so a stop leaves whole pages done, and the
        // progress bar is weighted per page rather than per stage.
        for ((index, page) in ordered.withIndex()) {
            if (isCancelled()) break
            var stage = Stage.DETECTION
            try {
                for (next in Stage.entries) {
                    stage = next
                    if (stage !in stages || isCancelled()) continue
                    // A stage given up for this run (this plan or an earlier
                    // plan in the session): mark this page for the stage it
                    // never got, then skip it and every later stage on this
                    // page; stages before it still run (1.566/1.567).
                    if (stage in skippedStages || isStageSkipped(stage)) {
                        onPageSkipped(page, stage)
                        break
                    }
                    // A pause is honored at every stage boundary, so a press
                    // during detection does not wait for the page's fill and
                    // reading too. No native engine is held here.
                    onPausePoint()
                    if (stage == Stage.TRANSLATION) {
                        translateOn(index, page)
                        continue
                    }
                    when (stage) {
                        Stage.DETECTION -> detectOn(index, page)
                        Stage.MASKING -> maskOn(index, page)
                        Stage.INPAINTING -> fillOn(index, page)
                        Stage.OCR -> readOn(index, page)
                        else -> Unit
                    }
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (stop: RunStopped) {
                if (!settings.skipFailedPages) throw stop
                // Provider-wide translation failure with skip on: mark this
                // page failed and give translation up for the rest of the run
                // instead of stopping the other stages on later pages (1.566).
                val reason = stop.message ?: "Translation failed"
                val currentPage = current.pages.firstOrNull { it.id == page.id } ?: page
                onPageFailed(currentPage, Stage.TRANSLATION, reason)
                if (skippedStages.add(Stage.TRANSLATION)) {
                    onStageSkipped(Stage.TRANSLATION, reason)
                }
            } catch (error: Exception) {
                if (!settings.skipFailedPages) throw error
                // The page's later stages are skipped: an unread page must not
                // be translated, and a failed detection must not be masked or
                // filled from stale boxes. The run continues with the next page.
                val reason = error.message?.take(200) ?: "unknown error"
                val message = "${stage.label} failed on ${page.label}: $reason"
                PipelineLog.line("run: $message")
                report(index, stage, "${stage.label} failed", 1f)
                val currentPage = current.pages.firstOrNull { it.id == page.id } ?: page
                if (onPageFailed(currentPage, stage, message)) {
                    if (skippedStages.add(stage)) onStageSkipped(stage, message)
                }
            }
        }
        current
    }

    private fun replace(project: Project, page: Page): Project =
        project.copy(pages = project.pages.map { if (it.id == page.id) page else it })

    private fun detect(
        projectId: String,
        page: Page,
        isCancelled: () -> Boolean = { false },
        onProgress: (Float, String) -> Unit = { _, _ -> },
        /** What the progress messages call the page: `page 4` or `page 1 of 3`. */
        name: String = page.label,
        timing: RunTiming? = null,
    ): Page {
        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Detection stopped")
        val source = projects.pageBitmap(projectId, page) ?: return page
        // Detection places the boxes; the mask is its own stage, so a page
        // can be masked again without finding them a second time.
        val detectorStarted = System.nanoTime()
        val result = detector().detect(source, isCancelled, onProgress = { phase, done, total ->
            val over = total.coerceAtLeast(1)
            when (phase) {
                // Opening the interpreters is the first tenth of the stage; the
                // pass count is what the rest of the bar measures.
                DetectPhase.LOADING ->
                    onProgress(0.1f * done / over, "Loading model ($done/$total)")

                DetectPhase.PASSES ->
                    onProgress(
                        0.1f + 0.9f * done / over,
                        "Detecting $name ($done/$total)",
                    )
            }
        })
        timing?.addDetector((System.nanoTime() - detectorStarted) / 1_000_000)
        var regions = result.regions
        var texts = result.texts
        // The balloon model is attached to detection, not a stage of its own:
        // it runs once here, after the boxes exist, and only when the auto-fit
        // pass will use the answer. A model failure must not lose the boxes the
        // text detector just found, so it falls back to the detector's own
        // bubbles and lets detection finish.
        if (settings.autoFitToBubble) {
            onProgress(1f, "Detecting bubbles on $name")
            val bubbleStarted = System.nanoTime()
            var bubbleRan = false
            val bubbles = try {
                val model = bubbleDetector()
                if (model == null) {
                    null
                } else {
                    bubbleRan = true
                    model.detect(source, isCancelled) { done, total ->
                        onProgress(1f, "Detecting bubbles on $name ($done/$total)")
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                PipelineLog.line("bubble detection failed: ${error.message}")
                null
            }
            if (bubbleRan) timing?.addBubble((System.nanoTime() - bubbleStarted) / 1_000_000)
            if (!bubbles.isNullOrEmpty()) {
                regions = regions.filterNot { it.kind == RegionKind.BUBBLE } + bubbles
                texts = linkBubbles(texts, regions)
            }
        }
        val maskName = saveMask(projectId, page.id, result.mask)
        // Sampled ink can be grey or half-tone; the app defaults replace it for
        // new text unless the user turned them off. The global minimum is not
        // applied here: the text is still blank, so it is applied once OCR or
        // translation fills it (see applyMinimumOnce).
        val defaults = settings.textDefaults()
        val linked = texts.map {
            // The mask below is built from these boxes, so they are the frames
            // a later crop must not lose (1.226). The visible box is resized to
            // its balloon below, and masking, OCR and inpainting keep reading
            // this hidden detector box.
            it.copy(typography = it.typography.withDefaults(defaults), maskBox = it.box)
        }
        val analyzed = page.copy(
            regions = regions,
            text = linked,
            maskFile = maskName,
            // The new analysis invalidates the old overlay. The file stays on
            // disk because undo may point at it; ProjectRepository.sweep()
            // removes what no page refers to any more.
            cleanupFile = null,
            cleanupCleared = emptyList(),
            status = PageStatus.DETECTED,
        )
        // Apply the Text box size slider right after the bubble detector finished:
        // the visible box is now the percentage-scaled balloon frame, and later
        // translation lays text out inside this box instead of cropping it back.
        return if (settings.autoFitToBubble) {
            BubbleFit.fitDetected(analyzed, settings.bubbleFitPercent)
        } else {
            analyzed
        }
    }

    /**
     * Links every text box to the smallest balloon that contains its centre.
     *
     * The dedicated bubble model replaces the detector's bubbles, so the old
     * `bubbleId` may point at a region that no longer exists. A box outside
     * every balloon gets null and frames itself, exactly as it did before.
     */
    private fun linkBubbles(texts: List<TextLayer>, regions: List<Region>): List<TextLayer> {
        val bubbles = regions.filter { it.kind == RegionKind.BUBBLE }
        if (bubbles.isEmpty()) return texts
        return texts.map { layer ->
            val containing = bubbles.filter { it.box.contains(layer.box.centerX, layer.box.centerY) }
            val bubble = containing.minByOrNull { it.box.width * it.box.height }
            layer.copy(bubbleId = bubble?.id)
        }
    }

    /** One mask bitmap as the page's mask file; the bitmap is recycled. */
    private fun saveMask(projectId: String, pageId: String, mask: Bitmap?): String? =
        mask?.let { bitmap ->
            val file = projects.newMaskFile(projectId, pageId)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            file.name
        }

    /**
     * The page's mask, built from the boxes already on it.
     *
     * The masker choice decides how: the comic text mask reads each box, and
     * a box it reads as empty falls back to its ink; "From the detector"
     * keeps the mask detection wrote, because those instance planes are not
     * stored anywhere else. A page with no mask and no detector choice falls
     * back to the ink of its boxes rather than masking whole rectangles.
     */
    private fun mask(
        projectId: String,
        page: Page,
        isCancelled: () -> Boolean = { false },
        onProgress: (Float, String) -> Unit = { _, _ -> },
        /** What the progress messages call the page: `page 4` or `page 1 of 3`. */
        name: String = page.label,
    ): Page {
        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Masking stopped")
        val source = projects.pageBitmap(projectId, page) ?: return page
        val choice = StageModels.masker(maskModel())
        val mask = if (choice.kind == ModelKind.TEXT_MASK) {
            val model = textMasker() ?: return page
            val segmented = model.mask(source, page.text, isCancelled) { done, total ->
                onProgress(
                    done / total.coerceAtLeast(1).toFloat(),
                    "Masking $name ($done/$total)",
                )
            } ?: return page
            val combined = maskFromSegmentation(source, page.text, segmented)
            if (combined !== segmented) segmented.recycle()
            combined
        } else {
            // The detector's mask is already on the page. Rebuilding it would
            // mean running detection again, which is a different stage.
            if (page.maskFile != null) return page
            TextMask.build(
                page.width,
                page.height,
                planes = emptyList(),
                source = source,
                inkBoxes = page.text.map { it.detectionBox to it.angle },
            )
        }
        if (isCancelled()) {
            // The model stops mid-page, so [mask] may hold only the boxes it
            // reached. Saving that would mark masking finished with a partial
            // page; throw instead, so a resume builds the whole mask.
            mask?.recycle()
            throw kotlinx.coroutines.CancellationException("Masking stopped")
        }
        if (mask == null) {
            PipelineLog.line("mask: nothing to mask on ${page.label}")
            return page
        }
        val name = saveMask(projectId, page.id, mask) ?: return page
        // The mask was built from the hidden detector boxes; keep them as the
        // frames a later crop must not lose (1.226), without replacing an
        // already-recorded hidden box with the visible balloon box.
        return page.copy(
            maskFile = name,
            text = page.text.map { it.copy(maskBox = it.detectionBox) },
        )
    }

    /**
     * Re-masks just the given boxes, inside the page's stored mask.
     *
     * Each target uses its hidden detector box (`detectionBox`), so a visible
     * balloon-sized or cropped box does not move the patched area. A whole-page
     * masking pass would rewrite every box's mask to fix one broken box, so the
     * masker's answer is stamped into the selected boxes' area only and every
     * other cell keeps what it had. A page that has no mask yet is built whole,
     * exactly as the page-wide stage would, so its other boxes are not left
     * with none.
     */
    private fun maskBoxes(
        projectId: String,
        page: Page,
        ids: Set<String>,
        isCancelled: () -> Boolean = { false },
        onProgress: (Float, String) -> Unit = { _, _ -> },
    ): Page {
        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Masking stopped")
        val targets = page.text.filter { it.id in ids }
        if (targets.isEmpty()) return page
        val stored = if (page.maskFile == null) null else projects.maskBitmap(projectId, page)
        // Nothing to patch: build the whole page, the way the stage does.
        if (stored == null) return mask(projectId, page, isCancelled, onProgress)
        val source = projects.pageBitmap(projectId, page) ?: run {
            stored.recycle()
            return page
        }
        val choice = StageModels.masker(maskModel())
        val boxMask = if (choice.kind == ModelKind.TEXT_MASK) {
            val model = textMasker() ?: run {
                stored.recycle()
                return page
            }
            val segmented = model.mask(source, targets, isCancelled) { done, total ->
                onProgress(
                    done / total.coerceAtLeast(1).toFloat(),
                    "Masking ${pluralize(targets.size, "text box", "text boxes")} ($done/$total)",
                )
            } ?: run {
                stored.recycle()
                return page
            }
            val combined = maskFromSegmentation(source, targets, segmented)
            if (combined !== segmented) segmented.recycle()
            combined
        } else {
            // "From the detector" keeps detection's instance planes, and only
            // the boxes detection made have one. A hand-drawn box has none, so
            // its own lettering is the mask that always exists.
            TextMask.ink(source, targets.map { it.detectionBox }, targets.map { it.angle })
        }
        if (isCancelled()) {
            boxMask?.recycle()
            stored.recycle()
            throw kotlinx.coroutines.CancellationException("Masking stopped")
        }
        if (boxMask == null) {
            stored.recycle()
            PipelineLog.line("mask: no lettering in ${targets.size} text box(es) on ${page.label}")
            return page
        }
        if (boxMask.width != stored.width || boxMask.height != stored.height) {
            boxMask.recycle()
            stored.recycle()
            return page
        }
        val width = stored.width
        val height = stored.height
        val pixels = IntArray(width * height)
        stored.getPixels(pixels, 0, width, 0, 0, width, height)
        val fresh = IntArray(width * height)
        boxMask.getPixels(fresh, 0, width, 0, 0, width, height)
        // Only the cells a target box owns are replaced: the new mask inside
        // its rectangle, and nothing outside it, so a neighbouring balloon
        // keeps the mask it had.
        for (layer in targets) {
            val box = layer.detectionBox
            val left = (box.left * TextMask.SCALE).roundToInt().coerceIn(0, width - 1)
            val top = (box.top * TextMask.SCALE).roundToInt().coerceIn(0, height - 1)
            val right = (box.right * TextMask.SCALE).roundToInt().coerceIn(left + 1, width)
            val bottom = (box.bottom * TextMask.SCALE).roundToInt().coerceIn(top + 1, height)
            for (y in top until bottom) {
                val row = y * width
                for (x in left until right) pixels[row + x] = fresh[row + x]
            }
        }
        boxMask.recycle()
        stored.recycle()
        val patched = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        patched.setPixels(pixels, 0, width, 0, 0, width, height)
        val name = saveMask(projectId, page.id, patched) ?: return page
        // The patch covers the hidden detector boxes; keep them as the frames
        // the mask was built from (1.226).
        return page.copy(
            maskFile = name,
            text = page.text.map { if (it.id in ids) it.copy(maskBox = it.detectionBox) else it },
        )
    }

    private suspend fun recognize(
        projectId: String,
        page: Page,
        ids: Set<String>? = null,
        onProgress: (Float, String) -> Unit,
        /** What the progress messages call the page: `page 4` or `page 1 of 3`. */
        name: String = page.label,
    ): Page {
        val source = projects.pageBitmap(projectId, page) ?: return page
        // The same filter the OCR stage counts with: a hidden layer
        // (`visible = false`) is not read, so its source and translation are
        // left alone.
        val targets = page.text.filter { it.visible && (ids == null || it.id in ids) }
        onProgress(0f, "Reading $name (${targets.size} boxes)")
        val texts = HashMap<String, String>(targets.size)
        val straight = targets.filter { abs(it.angle) < 0.5f }
        val angled = targets.filter { abs(it.angle) >= 0.5f }
        val total = targets.size.coerceAtLeast(1)
        // Straight boxes first, then one turned batch per angle. The share is
        // scaled across every group, so the OCR stage never restarts at 0 when
        // the rotated batch begins.
        var base = 0
        fun report(fraction: Float, groupSize: Int) {
            val overall = (base + fraction.coerceIn(0f, 1f) * groupSize) / total
            onProgress(overall.coerceIn(0f, 1f), "Reading $name (${targets.size} boxes)")
        }
        try {
            if (straight.isNotEmpty()) {
                val read = ocr().recognizePage(source, straight.map { it.detectionBox }) { fraction ->
                    report(fraction, straight.size)
                }
                for ((index, layer) in straight.withIndex()) {
                    val read = read.getOrNull(index)
                    if (read != null && !read.failed) texts[layer.id] = read.text
                }
                base += straight.size
            }
            // A turned box is read from a copy of the page turned upright, so
            // the recogniser sees straight lines instead of a diagonal.
            for ((angle, group) in angled.groupBy { it.angle }) {
                val rotated = rotatePage(source, -angle)
                val boxes = group.map { rotateBox(it.detectionBox, -angle, source.width, source.height) }
                val read = try {
                    ocr().recognizePage(rotated, boxes) { fraction ->
                        report(fraction, group.size)
                    }
                } finally {
                    rotated.recycle()
                }
                for ((index, layer) in group.withIndex()) {
                    val read = read.getOrNull(index)
                    if (read != null && !read.failed) texts[layer.id] = read.text
                }
                base += group.size
            }
        } catch (error: Exception) {
            PipelineLog.line("ocr failed: ${error.message}")
            // The caller commits only a page this returns, so letting the
            // failure through keeps the page's previous source text.
            throw error
        }
        if (texts.isEmpty() && targets.isNotEmpty()) {
            // Every crop failed: committing would mark OCR finished with the
            // page blank. Fail instead, so the resume reads it again.
            throw IllegalStateException(
                "OCR could not read any text from ${pluralize(targets.size, "text box", "text boxes")} " +
                    "on **${literalText(page.label)}**. Check the OCR model in **Settings → Pipeline** and try again.",
            )
        }
        val failed = targets.filter { it.id !in texts }
        if (failed.isNotEmpty()) {
            PipelineLog.line(
                "ocr: ${failed.size} of ${targets.size} box(es) failed on ${page.label}; " +
                    "kept their previous text",
            )
        }
        val updated = HashMap<String, TextLayer>(targets.size)
        for (layer in targets) {
            // A failed crop is not a read of nothing: the box keeps its
            // previous source, translation and wrap so nothing is lost, and
            // the page carries the partial-failure mark for the drawer (1.560).
            val text = texts[layer.id] ?: continue
            val readBox = layer.detectionBox
            val direction = when {
                layer.direction != WritingMode.AUTO -> layer.direction
                readBox.height >= readBox.width * 1.15f -> WritingMode.VERTICAL
                else -> WritingMode.HORIZONTAL
            }
            // A new source makes the old translation wrong, and only the
            // boxes this run targets are touched, so a single-box re-read
            // leaves the rest of the page alone.
            updated[layer.id] = layer.copy(
                source = text,
                translation = "",
                direction = direction,
                breakText = "",
                breakLines = emptyList(),
                breakParagraphEnds = emptyList(),
                breakSize = 0f,
            )
        }
        onProgress(1f, "Read $name (${targets.size} boxes)")
        val keptFailures = page.failedStages.filterNot {
            it == Stage.OCR.name || it == Page.OCR_PARTIAL
        }
        val result = page.copy(
            text = page.text.map { updated[it.id] ?: it },
            status = PageStatus.READ,
            failedStages = if (failed.isNotEmpty()) keptFailures + Page.OCR_PARTIAL else keptFailures,
        )
        // The text now exists, so the global minimum can be applied once to a
        // box that would otherwise be too small, and an exact size from a
        // previous edit can be fitted to its real box.
        val withMinimum = TextFit.applyMinimumOnce(
            context,
            result,
            settings.minFontSize,
            settings.fonts(),
            settings.textDefaults(),
            updated.keys,
        )
        return TextFit.ensureExactBoxes(
            context,
            withMinimum,
            settings.fonts(),
            settings.textDefaults(),
            updated.keys,
        )
    }

    /** A copy of the page turned about its centre; same size, corners clipped. */
    private fun rotatePage(source: Bitmap, degrees: Float): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.translate(source.width / 2f, source.height / 2f)
        canvas.rotate(degrees)
        canvas.translate(-source.width / 2f, -source.height / 2f)
        canvas.drawBitmap(source, 0f, 0f, Paint())
        return out
    }

    /** A box's corners turned about the page centre, as their bounding box. */
    private fun rotateBox(box: Box, degrees: Float, width: Int, height: Int): Box {
        val cx = width / 2f
        val cy = height / 2f
        var left = Float.MAX_VALUE
        var top = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        for ((x, y) in listOf(
            box.left to box.top,
            box.right to box.top,
            box.right to box.bottom,
            box.left to box.bottom,
        )) {
            val point = lemon.mtl.domain.Rotation.point(x, y, cx, cy, degrees)
            if (point.x < left) left = point.x
            if (point.x > right) right = point.x
            if (point.y < top) top = point.y
            if (point.y > bottom) bottom = point.y
        }
        return Box(
            left.coerceIn(0f, width.toFloat()),
            top.coerceIn(0f, height.toFloat()),
            right.coerceIn(0f, width.toFloat()),
            bottom.coerceIn(0f, height.toFloat()),
        )
    }

    /**
     * What a translation batch produced, and what stopped it.
     *
     * [translated] is the pages whose answer really arrived; a request that died
     * leaves its page out, so the caller can save the rest and let a resume pick
     * the others up. [failure] is what the run has to report, or null when every
     * page landed.
     */
    private data class TranslationFailure(
        val page: Page,
        val message: String,
    )

    private data class TranslationResult(
        val project: Project,
        val translated: Set<String> = emptySet(),
        val failure: String? = null,
        val failures: List<TranslationFailure> = emptyList(),
    )

    /**
     * A provider-wide translation failure (401/403/404): the page's translation
     * cannot succeed. With *Skip failed pages* on the page loop catches it and
     * gives translation up for the rest of the run (1.566); with the switch off
     * it propagates and stops the run.
     */
    private class RunStopped(message: String) : Exception(message)

    /**
     * Translates every targeted segment in [pages], **one page per request**,
     * and writes the answers back in the same order.
     *
     * The queue is built page by page in project order and consumed the same
     * way, so a provider that returns a reordered or short array cannot move a
     * translation onto another box. A page is the largest unit a request may
     * carry: a chapter batched into one request was measured never to come back
     * inside the read timeout, and a single answer for a whole project also
     * risks the provider's output ceiling. Handing a whole project to a chatbot
     * in one go is the .csv export's job, not this client's.
     */
    private suspend fun translatePages(
        projectId: String,
        project: Project,
        pages: List<Page>,
        ids: Set<String>? = null,
        /** Pages this run translated before this call, for the failure text. */
        translatedBefore: Int = 0,
        /** Crop each translated box to its text; false while a fill still needs the roomy frame. */
        tight: (Page) -> Boolean = { true },
        onProgress: (String, Float) -> Unit = { _, _ -> },
    ): TranslationResult {
        // Failover order: the first usable provider answers; a failure moves
        // to the next and keeps it for the rest of this run.
        val candidates = providerCandidates()
        if (candidates.isEmpty()) {
            val reason = if (settings.providerChain().isEmpty()) {
                "Translator is not selected. Choose one in Settings → Provider."
            } else {
                "No usable translation provider is configured. Set one up in Settings → Provider."
            }
            return TranslationResult(project, failure = reason)
        }
        var activeIndex = candidates.indexOf(preferredCandidate).takeIf { it >= 0 } ?: 0
        preferredCandidate = candidates[activeIndex]
        val translators = HashMap<ProviderCandidate, Translator>()
        fun translatorFor(candidate: ProviderCandidate): Translator = translators.getOrPut(candidate) {
            val id = candidate.providerId
            val local = settings.customEndpoints().firstOrNull { it.id == id }?.local == true
            Translation.create(
                id,
                settings.key(id),
                candidateModel(candidate),
                settings.base(id),
                session = settings.opencodeSession(),
                local = local,
                insecureSsl = local && settings.insecureSsl(id),
            )
        }
        fun providerNameOf(id: String): String =
            Providers.labelOf(id, settings.customEndpoints())
        fun candidateName(candidate: ProviderCandidate): String {
            val label = providerNameOf(candidate.providerId)
            val model = candidate.model?.takeIf { it.isNotBlank() }
            return if (model != null) "$label ($model)" else label
        }
        val ordered = pages.sortedBy { candidate ->
            project.pages.indexOfFirst { page -> page.id == candidate.id }
        }

        // One request per page, in project order: its boxes are read and
        // written together, so the answer's order is the page's own.
        val batches = ArrayList<Pair<Page, List<Triple<String, String, String>>>>()
        for (page in ordered) {
            val segments = page.text
                .filter { it.source.isNotBlank() && (ids == null || it.id in ids) }
                .map { Triple(page.id, it.id, it.source) }
            if (segments.isNotEmpty()) batches += page to segments
        }
        if (batches.isEmpty()) return TranslationResult(project)
        val targets = batches.sumOf { it.second.size }
        PipelineLog.line(
            "translate: $targets segment(s) from ${batches.size} page(s) " +
                "in ${batches.size} request(s), one page each",
        )

        // Only the Gemini client takes an image, and every request is one page
        // now, so each page carries its own instead of one standing in for a
        // batch.
        var updated = project
        var applied = 0
        val translated = HashSet<String>()
        var failure: String? = null
        val failures = ArrayList<TranslationFailure>()
        for ((index, batch) in batches.withIndex()) {
            val (page, chunk) = batch
            // The strip names the page by its place, not its file name (1.223):
            // one page in the run keeps its project number, several read `n of m`.
            val name = pageProgressName(project, page, index + 1, batches.size)
            val share = 0.05f + 0.75f * index / batches.size
            var providerIndex = activeIndex
            val firstProviderName = candidateName(candidates[providerIndex])
            onProgress(
                if (batches.size == 1) {
                    "Sending to $firstProviderName"
                } else {
                    "Sending to $firstProviderName (${index + 1}/${batches.size})"
                },
                share,
            )
            // A page dying to a dropped connection must cost that page, not the
            // chapter: the 1.72 log ends with 'Software caused connection abort'
            // seven minutes in, with ten requests already paid for.
            var attempt = 0
            var answer: List<String>? = null
            var lastError: Exception? = null
            while (answer == null) {
                val provider = candidates[providerIndex]
                val providerId = provider.providerId
                val providerName = candidateName(provider)
                val local = settings.customEndpoints().firstOrNull { it.id == providerId }?.local == true
                val withImage = Providers.kindOf(providerId) == Provider.Kind.GEMINI &&
                    settings.sendPageImage
                val pageImage = if (withImage) projects.pageBitmap(projectId, page) else null
                attempt++
                try {
                    val reply = translatorFor(provider).translate(
                        texts = chunk.map { it.third },
                        // The chapter's own pair, falling back to Settings for a
                        // source it never set (1.193).
                        sourceLanguage = run?.sourceLanguage ?: settings.sourceLanguage,
                        targetLanguage = run?.targetLanguage ?: settings.targetLanguage,
                        instructions = run?.instructions ?: settings.instructions,
                        page = pageImage,
                        reasoning = settings.reasoning(providerId),
                        onStream = { chars ->
                            // A local model writes the array token by token: the
                            // strip counts what has arrived instead of sitting
                            // still for minutes. The fraction sits inside this
                            // page's share, so the bar never jumps backwards
                            // when the answer is applied.
                            onProgress(
                                "Receiving from $providerName (${index + 1}/${batches.size}) · $chars chars",
                                share + 0.75f / batches.size * 0.5f,
                            )
                        },
                    )
                    if (reply.size != chunk.size) {
                        throw IllegalStateException(
                            "the translator returned ${pluralize(reply.size, "segment")} for " +
                                pluralize(chunk.size, "segment"),
                        )
                    }
                    answer = reply
                    activeIndex = providerIndex
                    preferredCandidate = provider
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    lastError = error
                    // A local endpoint is not retried: a timeout means the
                    // server is slow or gone, and waiting another ten minutes
                    // on the same page is not a fix.
                    val attempts = if (local) 1 else TRANSLATE_ATTEMPTS
                    if (isTransientTranslationFailure(error) && attempt < attempts) {
                        PipelineLog.line(
                            "translate: ${page.label} failed " +
                                "(${error.message?.take(160)}); retrying",
                        )
                        onProgress(
                            "Retrying $providerName (${index + 1}/${batches.size})",
                            share,
                        )
                        delay(TRANSLATE_RETRY_MS * attempt)
                        continue
                    }
                    // This provider gave up: fail over to the next usable one
                    // when there is one, for this page and the rest of the run.
                    if (providerIndex + 1 < candidates.size) {
                        val next = candidates[providerIndex + 1]
                        val nextName = candidateName(next)
                        PipelineLog.line(
                            "translate: ${page.label} failed on $providerName " +
                                "(${error.message?.take(160)}); trying $nextName",
                        )
                        providerIndex++
                        activeIndex = providerIndex
                        preferredCandidate = next
                        attempt = 0
                        onProgress(
                            "Trying $nextName" + if (batches.size == 1) "" else " (${index + 1}/${batches.size})",
                            share,
                        )
                        continue
                    }
                    break
                }
            }
            val translations = answer
            if (translations == null) {
                val reason = lastError?.message?.take(200) ?: "the provider gave no answer"
                val fatal = lastError?.let { isProviderWideTranslationFailure(it) } == true
                if (settings.skipFailedPages && !fatal) {
                    val message = "Translation failed on **${literalText(page.label)}** (${literalText(reason)})"
                    PipelineLog.line("translate: $message")
                    onProgress(
                        "Translation failed on $name",
                        0.05f + 0.75f * (index + 1) / batches.size,
                    )
                    failures += TranslationFailure(page, message)
                    continue
                }
                val saved = translatedBefore + translated.size
                val savedText = if (saved == 1) {
                    "1 page translated so far is saved"
                } else {
                    "$saved pages translated so far are saved"
                }
                failure = "Translation stopped at **$name** (${literalText(reason)}). $savedText; resume the " +
                    "run to finish the rest."
                PipelineLog.line("translate: ${page.label} gave up: ${literalText(reason)}")
                break
            }
            // One answer per segment is checked above, before the provider is
            // recorded as the winner: a wrong count is a provider failure and
            // moves on to the next candidate like any other failed request.
            for ((slot, target) in chunk.withIndex()) {
                val (pageId, layerId, _) = target
                updated = applyTranslation(updated, pageId, layerId, translations[slot])
                translated += pageId
                applied++
            }
            onProgress(
                "Applied $applied/$targets",
                0.05f + 0.75f * (index + 1) / batches.size,
            )
        }
        // Mark every page that received a translation, and only those: a page
        // whose request failed stays unfinished so the resume picks it up.
        updated = updated.copy(
            // The page's own language and guidance: this is the project's run.
            // The scene carries the pair an export writes, so a chapter that
            // runs into French says French in its row and its CSV (1.181).
            targetLanguage = run?.targetLanguage ?: updated.targetLanguage,
            instructions = run?.instructions ?: updated.instructions,
            pages = updated.pages.map { page ->
                if (page.id in translated) {
                    val withMinimum = TextFit.applyMinimumOnce(
                        context,
                        page,
                        settings.minFontSize,
                        settings.fonts(),
                        settings.textDefaults(),
                        ids,
                    )
                    val fitted = TextFit.ensureExactBoxes(
                        context,
                        withMinimum,
                        settings.fonts(),
                        settings.textDefaults(),
                        ids,
                    )
                    // The bubble box was sized by the slider right after the
                    // bubble detector in Detection and saved hidden in
                    // `bubbleBox`. The translation is what the page will show,
                    // so every box now crops to its text, including a
                    // bubble-sized one; TextFit.tighten keeps `bubbleBox`, so
                    // Apply to this project can re-fit from the hidden frame.
                    // The crop pins the drawn size, so the text does not move
                    // or re-wrap. A fill that follows still needs the original
                    // frame for its mask, so it is cropped after the fill
                    // instead.
                    if (!tight(page)) {
                        fitted.copy(status = PageStatus.TRANSLATED)
                    } else {
                        val cropped = TextFit.tighten(
                            context,
                            fitted,
                            ids ?: fitted.text.mapTo(HashSet()) { it.id },
                            settings.fonts(),
                            settings.textDefaults(),
                        )
                        cropped.copy(status = PageStatus.TRANSLATED)
                    }
                } else {
                    page
                }
            },
        )
        val failedCount = failures.size
        onProgress(
            when {
                failure != null -> "Applied $applied of $targets"
                failedCount > 0 -> "Applied $applied of $targets; $failedCount failed"
                batches.size == 1 -> {
                    val only = batches.first().first
                    "Applied to ${pageProgressName(project, only, 1, 1)}"
                }
                else -> "Applied to ${batches.size} pages"
            },
            1f,
        )
        return TranslationResult(updated, translated, failure, failures)
    }


    /** One layer's translation, over the project as it stands now. */
    private fun applyTranslation(project: Project, pageId: String, layerId: String, text: String): Project =
        project.copy(
            pages = project.pages.map { page ->
                if (page.id != pageId) {
                    page
                } else {
                    page.copy(
                        text = page.text.map { layer ->
                            if (layer.id == layerId) {
                                layer.copy(
                                    translation = text,
                                    breakText = "",
                                    breakLines = emptyList(),
                                    breakParagraphEnds = emptyList(),
                                    breakSize = 0f,
                                )
                            } else {
                                layer
                            }
                        },
                    )
                }
            },
        )

    /**
     * Fills just the given textboxes and lays the result over the existing
     * cleanup overlay. A full-page inpaint replaces the overlay outright; this
     * one must only touch the boxes it was given.
     *
     * A plain fill takes the ink inside each target's hidden detector box
     * (`detectionBox`): a textbox has no instance mask of its own, and masking
     * the whole visible box (as this used to) erased the artwork around the
     * lettering — a white rectangle. With masking in the run, the page mask
     * the masking stage just patched is the hole instead, trimmed to the same
     * hidden boxes so a neighbouring balloon is not filled.
     */
    private suspend fun inpaintLayers(
        projectId: String,
        page: Page,
        ids: Set<String>,
        /** True after a masking pass: the stored mask is the hole. */
        fromMask: Boolean = false,
        /** Fill-time mask growth, in page pixels. */
        maskDilation: Int = settings.maskDilation,
        onProgress: (String, Float) -> Unit,
    ): Page {
        val targets = page.text.filter { it.id in ids }
        if (targets.isEmpty()) return page
        applyThreading()
        val source = projects.pageBitmap(projectId, page) ?: return page
        val bubbles = page.regions.filter { it.kind == RegionKind.BUBBLE }.map { it.polygon }
        val panels = page.regions.filter { it.kind == RegionKind.PANEL }.map { it.box }
        val boxes = targets.map { it.detectionBox }
        val angles = targets.map { it.angle }
        val stored = if (fromMask) projects.maskBitmap(projectId, page) else null
        val base = stored ?: TextMask.ink(source, boxes, angles)
        if (base == null) {
            PipelineLog.line("inpaint: no lettering in ${targets.size} textbox(es), skipped")
            onProgress("Nothing to remove in ${pluralize(targets.size, "text box", "text boxes")}", 1f)
            return page
        }
        // The same fill-time growth the page path applies: one mask cell is
        // two page pixels, and the slider steps in twos. It is not written
        // into the stored mask, so filling twice does not compound it.
        val extraCells = maskDilation / 2
        val mask = if (extraCells > 0) TextMask.dilate(base, extraCells) else base
        val overlay = inpaint().inpaint(
            InpaintEngine.Request(
                source = source,
                mask = mask,
                maskScale = TextMask.SCALE,
                boxes = boxes,
                panels = panels,
                keepInsideBoxes = fromMask,
            ),
            onProgress = { fraction -> onProgress("Inpainting ${pluralize(targets.size, "text box", "text boxes")}", fraction) },
        )
        if (mask !== base) mask.recycle()
        base.recycle()
        if (overlay == null) {
            onProgress("Nothing to remove in ${pluralize(targets.size, "text box", "text boxes")}", 1f)
            return page
        }
        return compositeOverlay(projectId, page, overlay).withCleanupBoxes(ids)
    }

    suspend fun inpaintPage(
        projectId: String,
        page: Page,
        /** Fill-time mask growth, in page pixels; the settings value otherwise. */
        maskDilation: Int = settings.maskDilation,
        onProgress: (Float) -> Unit = {},
    ): Page {
        applyThreading()
        val source = projects.pageBitmap(projectId, page) ?: return page
        val stored = projects.maskBitmap(projectId, page)
        // No stored mask: a page imported without one (a .khr project, an
        // archive whose masks were dropped) used to reach the engine with
        // every box as a hole, which paints each rectangle over the artwork.
        // Rebuild the lettering from the boxes instead, and leave the page
        // alone when they hold no ink at all.
        val mask = stored ?: TextMask.build(
            page.width,
            page.height,
            planes = emptyList(),
            source = source,
            inkBoxes = page.text.map { it.detectionBox to it.angle },
        )?.also {
            PipelineLog.line(
                "inpaint: no stored mask for ${page.label}, rebuilt the ink mask",
            )
        }
        PipelineLog.line(
            "inpaint: mask " + (mask?.let { "${it.width}x${it.height}" } ?: "missing") +
                " for ${page.label}, ${page.text.size} box(es)",
        )
        if (mask == null) {
            // Nothing to erase: do not write an empty overlay over a page.
            PipelineLog.line("inpaint: nothing masked on ${page.label}, page left alone")
            return page
        }
        // Mask dilation belongs to the fill, not to the stored mask: a page
        // re-filled twice must not grow twice. One mask cell is two page pixels,
        // and the slider steps in twos.
        val extraCells = maskDilation / 2
        val effective = if (extraCells > 0) TextMask.dilate(mask, extraCells) else mask
        val bubbles = page.regions.filter { it.kind == RegionKind.BUBBLE }.map { it.polygon }
        val panels = page.regions.filter { it.kind == RegionKind.PANEL }.map { it.box }
        val boxes = maskFrames(page)
        val angles = page.text.map { it.angle }
        val overlay = inpaint().inpaint(
            InpaintEngine.Request(
                source = source,
                mask = effective,
                maskScale = TextMask.SCALE,
                boxes = boxes,
                panels = panels,
                keepInsideBoxes = true,
            ),
            onProgress,
        )
        if (effective !== mask) effective.recycle()
        mask.recycle()
        if (overlay == null) {
            // Every mask cell was outside the boxes (or gone): leave the page
            // as it is. Replacing a good overlay with a transparent one is not
            // "untouched", it is losing the previous fill.
            PipelineLog.line("inpaint: nothing left to fill on ${page.label}, page left alone")
            return page
        }
        // A page-level inpaint rebuilds the overlay from scratch; keeping the
        // old one would preserve whatever wrong fill we are re-running to fix.
        return replaceOverlay(projectId, page, overlay).withCleanupBoxes()
    }

    /**
     * Remembers the boxes a fill covered, so deleting the layer can clear the
     * overlay there later (1.200). The fill is built from the hidden detector
     * box ([detectionBox]), which also survives a crop of the visible frame.
     * [ids] limits the stamp to the boxes a text-box-scope fill targeted; null
     * means the whole page.
     */
    private fun Page.withCleanupBoxes(ids: Set<String>? = null): Page =
        copy(
            text = text.map { layer ->
                if (ids == null || layer.id in ids) {
                    layer.copy(cleanupBoxes = (layer.cleanupBoxes + layer.detectionBox).distinct())
                } else {
                    layer
                }
            },
        )

    /** Manual removal: paints the strokes into a mask and inpaints just that. */
    suspend fun removeRegion(
        projectId: String,
        page: Page,
        mask: Bitmap,
    ): Page {
        applyThreading()
        val source = projects.pageBitmap(projectId, page) ?: return page
        // What the page looks like now, cleanup included: a patch beside an
        // earlier fill then continues that fill instead of the original
        // lettering underneath it (1.363). Text is left out, as it always was.
        val base = withContext(Threading.cpu) { cleanPage(projectId, page, source) }
        val overlay = try {
            inpaint().inpaint(
                InpaintEngine.Request(
                    source = base,
                    mask = mask,
                    maskScale = TextMask.SCALE,
                ),
            )
        } finally {
            if (base !== source) base.recycle()
            mask.recycle()
        }
        if (overlay == null) return page
        return compositeOverlay(projectId, page, overlay)
    }

    /**
     * [source] with the page's cleanup overlay drawn over it and no text: the
     * page as it looks now. A manual fill should continue from this rather than
     * from the original artwork, or a patch beside a cleaned area reconstructs
     * the lettering that is already gone (1.363).
     */
    private fun cleanPage(projectId: String, page: Page, source: Bitmap): Bitmap {
        val cleanup = projects.cleanupBitmap(projectId, page) ?: return source
        val composed = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(composed)
        canvas.drawColor(Color.WHITE)
        PageRenderer.draw(
            canvas = canvas,
            context = context,
            page = page.copy(text = emptyList()),
            source = source,
            cleanup = cleanup,
            fontStack = settings.fonts(),
            defaults = settings.textDefaults(),
        )
        return composed
    }

    private fun replaceOverlay(projectId: String, page: Page, overlay: Bitmap): Page {
        // The previous overlay is *not* deleted: undo points at it, and a file
        // that vanishes turns "undo the fill" into "undo every fill". Orphans
        // are swept when the project is next opened.
        val file = projects.newCleanupFile(projectId, page.id)
        val written = runCatching {
            file.outputStream().use { overlay.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.getOrDefault(false)
        overlay.recycle()
        if (!written) {
            file.delete()
            error(
                "The inpainted artwork could not be saved to **${literalText(file.name)}**. Check free space " +
                    "and try again.",
            )
        }
        projects.invalidate(page)
        return page.copy(
            cleanupFile = file.name,
            cleanupCleared = emptyList(),
            status = PageStatus.CLEANED,
        )
    }

    private fun compositeOverlay(projectId: String, page: Page, overlay: Bitmap): Page {
        val existing = projects.cleanupBitmap(projectId, page)?.copy(Bitmap.Config.ARGB_8888, true)
            ?: Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(existing)
        // The old fill in a deleted box is hidden by rectangle, not gone from
        // the file. The new overlay is written from this copy, so erase the
        // rectangles here or the fill would return with the new list (1.206).
        CleanupOverlay.erase(canvas, page.cleanupCleared)
        canvas.drawBitmap(overlay, 0f, 0f, Paint())
        overlay.recycle()
        val file = projects.newCleanupFile(projectId, page.id)
        val written = runCatching {
            file.outputStream().use { existing.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.getOrDefault(false)
        existing.recycle()
        if (!written) {
            file.delete()
            error(
                "The inpainted artwork could not be saved to **${literalText(file.name)}**. Check free space " +
                    "and try again.",
            )
        }
        projects.invalidate(page)
        // A fresh name makes the canvas reload the overlay immediately. The
        // overlay it replaced stays on disk because undo points at it; the
        // project sweep removes it once nothing refers to it.
        return page.copy(
            cleanupFile = file.name,
            cleanupCleared = emptyList(),
            status = PageStatus.CLEANED,
        )
    }

    fun close() {
        detector?.close()
        textMasker?.close()
        ocr?.close()
        inpaint?.close()
        detector = null
        detectorKey = null
        textMasker = null
        textMaskerKey = null
        ocr = null
        ocrKey = null
        inpaint = null
        inpaintKey = null
    }

    companion object {
        /**
         * Segments per translation request. The provider answered 11 segments in
         * 6 s and 25 in 33 s; 179 in one request (a whole chapter) ran past the
         * 90 s read timeout, so the batch is split and each call stays well
         * inside it.
         */
        
/**
 * A chunk that fails on the network gets two more tries before the batch
 * stops: three attempts, two seconds then four.
 */
private const val TRANSLATE_ATTEMPTS = 3
private const val TRANSLATE_RETRY_MS = 2_000L

        fun maskFromStrokes(width: Int, height: Int, strokes: List<Pair<Box, Float>>): Bitmap {
            val scale = TextMask.SCALE
            val mask = Bitmap.createBitmap(
                (width * scale).toInt().coerceAtLeast(1),
                (height * scale).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
            val canvas = Canvas(mask)
            canvas.drawColor(Color.BLACK)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            for ((box, radius) in strokes) {
                val left = box.left * scale
                val top = box.top * scale
                val right = box.right * scale
                val bottom = box.bottom * scale
                canvas.drawRoundRect(left, top, right, bottom, radius * scale, radius * scale, paint)
            }
            return mask
        }
    }
}
