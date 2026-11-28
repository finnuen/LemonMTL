package lemon.mtl.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import lemon.mtl.data.ProjectRepository
import lemon.mtl.data.SettingsRepository
import lemon.mtl.model.Box
import lemon.mtl.model.ModelLibrary
import lemon.mtl.model.Page
import lemon.mtl.model.PageStatus
import lemon.mtl.model.Project
import lemon.mtl.model.RegionKind
import lemon.mtl.model.Stage
import lemon.mtl.model.TextLayer
import lemon.mtl.model.WritingMode
import lemon.mtl.model.withDefaults

/**
 * Runs koharu's four stages over the selected pages.
 *
 * Order and skip rules follow the desktop pipeline: detection feeds OCR and
 * inpainting, translation needs OCR text, a page that already has text regions
 * is not re-detected, and a page that already has a cleanup layer is not
 * re-inpainted.
 */
class Pipeline(
    private val context: Context,
    private val projects: ProjectRepository,
    private val settings: SettingsRepository,
) {

    data class Progress(
        val pageIndex: Int,
        val pageCount: Int,
        val stage: Stage,
        val message: String,
        val fraction: Float,
    )

    private var detector: Detector? = null
    private var detectorThresholds: String? = null
    private var ocr: OcrEngine? = null
    private var inpaint: InpaintEngine? = null
    /** Thread count / model / acceleration the cached engines were opened with. */
    private var engineThreads = -1
    private var engineKey = ""

    /**
     * Threading, the selected models and the acceleration choice are read when
     * a run starts. A change closes the cached engines so they reopen with the
     * new setting; nothing is closed while the pipeline is using it.
     */
    private fun applyThreading() {
        val threads = Threading.threadsFor(settings.threadMode())
        val key = listOf(
            settings.detectionModel,
            settings.ocrModel,
            settings.inpaintModel,
            settings.hardwareAcceleration,
            settings.smartFlatFill.toString(),
        ).joinToString("|")
        if (threads == engineThreads && key == engineKey) return
        if (threads != engineThreads) {
            PipelineLog.line("threading: ${settings.threadMode()} -> $threads thread(s)")
        }
        if (key != engineKey) {
            PipelineLog.line(
                "models: detection=${settings.detectionModel} ocr=${settings.ocrModel} " +
                    "inpaint=${settings.inpaintModel} hw=${settings.hardwareAcceleration}",
            )
        }
        detector?.close()
        ocr?.close()
        inpaint?.close()
        detector = null
        detectorThresholds = null
        ocr = null
        inpaint = null
        engineThreads = threads
        engineKey = key
    }

    private fun detectionSpec(): ModelLibrary.ModelSpec =
        ModelLibrary.spec(settings.detectionModel)
            ?: ModelLibrary.forStage("detection").firstOrNull()
            ?: error("No detection model is configured")

    private fun ocrSpec(): ModelLibrary.ModelSpec =
        ModelLibrary.spec(settings.ocrModel)
            ?: ModelLibrary.forStage("ocr").firstOrNull()
            ?: error("No OCR model is configured")

    private fun inpaintSpec(): ModelLibrary.ModelSpec =
        ModelLibrary.spec(settings.inpaintModel)
            ?: ModelLibrary.forStage("inpainting").firstOrNull()
            ?: error("No inpainting model is configured")

    /**
     * Detection thresholds are read from Settings each run; a changed slider
     * rebuilds the detector instead of silently keeping the old ones.
     */
    private fun detector(): Detector {
        val key = "${settings.textThreshold}/${settings.bubbleThreshold}/${settings.panelThreshold}"
        val current = detector
        if (current != null && detectorThresholds == key) return current
        current?.close()
        val spec = detectionSpec()
        val created: Detector = if (spec.kind == "rfdetr_tflite") {
            val model = ModelLibrary.file(spec, spec.files.first())
                ?: error("${spec.display} is not downloaded")
            TfliteDetector(
                context,
                model,
                settings.textThreshold,
                settings.bubbleThreshold,
                settings.panelThreshold,
                engineThreads,
                settings.hardwareAcceleration == "auto",
            )
        } else {
            LayoutDetector(
                context,
                spec,
                settings.textThreshold,
                settings.bubbleThreshold,
                settings.panelThreshold,
                engineThreads,
                settings.hardwareAcceleration == "auto",
            )
        }
        detector = created
        detectorThresholds = key
        return created
    }

    private fun ocr(): OcrEngine = ocr ?: OcrEngine(
        context,
        ocrSpec(),
        engineThreads,
        settings.hardwareAcceleration == "auto",
    ).also { ocr = it }

    private fun inpaint(): InpaintEngine = inpaint ?: InpaintEngine(
        context,
        inpaintSpec(),
        engineThreads,
        settings.hardwareAcceleration == "auto",
        settings.smartFlatFill,
    ).also { inpaint = it }

    suspend fun run(
        project: Project,
        pages: List<Page>,
        stages: Set<Stage>,
        textIds: Set<String>? = null,
        onProgress: (Progress) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        onPageUpdated: (Page) -> Unit = {},
    ): Project = withContext(Dispatchers.Default) {
        applyThreading()
        var current = project
        val ordered = pages.sortedBy { page -> project.pages.indexOfFirst { it.id == page.id } }
        for ((index, page) in ordered.withIndex()) {
            if (isCancelled()) break
            var working = current.pages.first { it.id == page.id }

            if (Stage.DETECTION in stages) {
                onProgress(Progress(index, ordered.size, Stage.DETECTION, "Detecting ${working.label}", 0f))
                // A re-run replaces the previous analysis: the old boxes, the
                // cleanup overlay that belonged to them and the mask all go.
                // The files stay on disk because undo can point at them again;
                // the project sweep removes whatever is no longer referenced.
                working = working.copy(
                    regions = emptyList(),
                    text = emptyList(),
                    cleanupFile = null,
                    maskFile = null,
                    status = PageStatus.PENDING,
                )
                current = replace(current, working)
                projects.save(current)
                onPageUpdated(working)

                working = detect(project.id, working)
                current = replace(current, working)
                projects.save(current)
                onPageUpdated(working)
            }

            if (Stage.OCR in stages) {
                val targets = working.text.filter { it.visible && (textIds == null || it.id in textIds) }
                if (targets.isNotEmpty()) {
                    // Re-reading invalidates both the old source and the
                    // translation that was made from it. Only the textboxes
                    // this run targets are blanked, so a single-box re-read
                    // leaves the rest of the page alone.
                    working = working.copy(
                        text = working.text.map {
                            if (textIds == null || it.id in textIds) it.copy(source = "", translation = "") else it
                        },
                    )
                    current = replace(current, working)
                    onPageUpdated(working)

                    working = recognize(project.id, working, textIds) { fraction, message ->
                        onProgress(Progress(index, ordered.size, Stage.OCR, message, fraction))
                    }
                    current = replace(current, working)
                    projects.save(current)
                    onPageUpdated(working)
                }
            }

            if (Stage.INPAINTING in stages) {
                if (textIds != null) {
                    // Per-textbox: only the boxes this run targets are filled,
                    // and the result is composited onto the existing overlay.
                    working = inpaintLayers(project.id, working, textIds) { message, fraction ->
                        onProgress(Progress(index, ordered.size, Stage.INPAINTING, message, fraction))
                    }
                } else {
                    // Always a fresh overlay: compositing onto the old one kept
                    // the previous (possibly wrong) fills and made a re-run a no-op.
                    onProgress(Progress(index, ordered.size, Stage.INPAINTING, "Inpainting ${working.label}", 0f))
                    working = inpaintPage(project.id, working) { fraction ->
                        onProgress(Progress(index, ordered.size, Stage.INPAINTING, "Inpainting ${working.label}", fraction))
                    }
                }
                current = replace(current, working)
                projects.save(current)
                onPageUpdated(working)
            }
        }

        // Translation waits until every page has its OCR text, then goes out as
        // one request for the whole batch. A provider counts requests, not
        // segments, so a free tier with a few requests a minute should not
        // spend one per page on a chapter.
        if (Stage.TRANSLATION in stages && !isCancelled()) {
            val targets = ordered.mapNotNull { page -> current.pages.firstOrNull { it.id == page.id } }
                .filter { page ->
                    page.text.any { it.source.isNotBlank() && (textIds == null || it.id in textIds) }
                }
            if (targets.isNotEmpty()) {
                val label = if (targets.size == 1) {
                    "Translating ${targets.first().label}"
                } else {
                    "Translating ${targets.size} pages"
                }
                onProgress(Progress(0, targets.size, Stage.TRANSLATION, label, 0f))
                current = translatePages(project.id, current, targets, textIds)
                projects.save(current)
                for (page in targets) {
                    current.pages.firstOrNull { it.id == page.id }?.let(onPageUpdated)
                }
            }
        }
        current
    }

    private fun replace(project: Project, page: Page): Project =
        project.copy(pages = project.pages.map { if (it.id == page.id) page else it })

    private fun detect(projectId: String, page: Page): Page {
        val source = projects.pageBitmap(projectId, page) ?: return page
        val result = detector().detect(source)
        val maskName = result.mask?.let { bitmap ->
            val file = projects.newMaskFile(projectId, page.id)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            file.name
        }
        // Sampled ink can be grey or half-tone; the app defaults replace it for
        // new text unless the user turned them off.
        val defaults = settings.textDefaults()
        val texts = result.texts.map { it.copy(typography = it.typography.withDefaults(defaults)) }
        return page.copy(
            regions = result.regions,
            text = texts,
            maskFile = maskName,
            status = PageStatus.DETECTED,
        )
    }

    private suspend fun recognize(
        projectId: String,
        page: Page,
        ids: Set<String>? = null,
        onProgress: (Float, String) -> Unit,
    ): Page {
        val source = projects.pageBitmap(projectId, page) ?: return page
        val targets = page.text.filter { ids == null || it.id in ids }
        val updated = HashMap<String, TextLayer>(targets.size)
        for ((index, layer) in targets.withIndex()) {
            onProgress(index.toFloat() / targets.size, "Reading ${page.label} (${index + 1}/${targets.size})")
            val result = runCatching { ocr().recognize(source, layer.box) }
                .onFailure { PipelineLog.line("ocr ${layer.id} failed: ${it.message}") }
                .getOrNull()
            val text = result?.text.orEmpty()
            val direction = when {
                layer.direction != WritingMode.AUTO -> layer.direction
                layer.box.height >= layer.box.width * 1.15f -> WritingMode.VERTICAL
                else -> WritingMode.HORIZONTAL
            }
            updated[layer.id] = layer.copy(source = text, direction = direction)
        }
        return page.copy(
            text = page.text.map { updated[it.id] ?: it },
            status = PageStatus.READ,
        )
    }

    /**
     * Translates every targeted segment in [pages] as one request and writes
     * the answers back in the same order.
     *
     * The queue is built page by page in project order and consumed the same
     * way, so a provider that returns a reordered or short array cannot move a
     * translation onto another box. The page image is only attached for a
     * one-page batch: the translator takes a single image, and the prompt only
     * promises one when it is passed.
     */
    private suspend fun translatePages(
        projectId: String,
        project: Project,
        pages: List<Page>,
        ids: Set<String>? = null,
    ): Project {
        val provider = Provider.from(settings.providerId)
        val translator = Translation.create(
            provider,
            settings.key(provider.id),
            settings.model(provider.id),
            settings.base(provider.id),
        )
        val ordered = pages.sortedBy { candidate ->
            project.pages.indexOfFirst { page -> page.id == candidate.id }
        }
        val sources = ArrayList<Pair<String, String>>()
        for (page in ordered) {
            for (layer in page.text) {
                if (layer.source.isNotBlank() && (ids == null || layer.id in ids)) {
                    sources += page.id to layer.source
                }
            }
        }
        if (sources.isEmpty()) return project
        PipelineLog.line("translate: ${sources.size} segment(s) from ${ordered.size} page(s) in one request")

        val pageImage = if (settings.sendPageImage && ordered.size == 1) {
            projects.pageBitmap(projectId, ordered.first())
        } else {
            null
        }
        val translations = translator.translate(
            texts = sources.map { it.second },
            sourceLanguage = settings.sourceLanguage,
            targetLanguage = settings.targetLanguage,
            instructions = settings.instructions,
            page = pageImage,
            reasoning = settings.reasoning(provider.id),
        )

        var cursor = 0
        var updated = project
        for (page in ordered) {
            val text = page.text.map { layer ->
                if (layer.source.isBlank() || (ids != null && layer.id !in ids)) {
                    layer
                } else {
                    val translated = translations.getOrNull(cursor) ?: layer.source
                    cursor++
                    layer.copy(translation = translated)
                }
            }
            updated = replace(updated, page.copy(text = text, status = PageStatus.TRANSLATED))
        }
        return updated
    }

    /**
     * Fills just the given textboxes and lays the result over the existing
     * cleanup overlay. A full-page inpaint replaces the overlay outright; this
     * one must only touch the boxes it was given.
     *
     * A textbox has no instance mask of its own, so masking the whole box (as
     * this used to) erased the artwork around the lettering — a white
     * rectangle. The mask is built from the ink inside the boxes, and a box
     * with no lettering is left alone.
     */
    private suspend fun inpaintLayers(
        projectId: String,
        page: Page,
        ids: Set<String>,
        onProgress: (String, Float) -> Unit,
    ): Page {
        val targets = page.text.filter { it.id in ids }
        if (targets.isEmpty()) return page
        applyThreading()
        val source = projects.pageBitmap(projectId, page) ?: return page
        val bubbles = page.regions.filter { it.kind == RegionKind.BUBBLE }.map { it.polygon }
        val boxes = targets.map { it.box }
        val ink = TextMask.ink(source, boxes)
        if (ink == null) {
            PipelineLog.line("inpaint: no lettering in ${targets.size} textbox(es), skipped")
            onProgress("Nothing to remove in ${targets.size} textbox(es)", 1f)
            return page
        }
        val overlay = inpaint().inpaint(
            InpaintEngine.Request(
                source = source,
                mask = ink,
                maskScale = TextMask.SCALE,
                boxes = boxes,
                bubbles = bubbles,
            ),
            onProgress = { fraction -> onProgress("Inpainting ${targets.size} textbox(es)", fraction) },
        )
        return compositeOverlay(projectId, page, overlay)
    }

    suspend fun inpaintPage(
        projectId: String,
        page: Page,
        onProgress: (Float) -> Unit = {},
    ): Page {
        applyThreading()
        val source = projects.pageBitmap(projectId, page) ?: return page
        val mask = projects.maskFile(projectId, page)?.takeIf { it.isFile }
            ?.let { BitmapFactory.decodeFile(it.absolutePath) }
        val bubbles = page.regions.filter { it.kind == RegionKind.BUBBLE }.map { it.polygon }
        val overlay = inpaint().inpaint(
            InpaintEngine.Request(
                source = source,
                mask = mask,
                maskScale = TextMask.SCALE,
                boxes = page.text.map { it.box },
                bubbles = bubbles,
            ),
            onProgress,
        )
        mask?.recycle()
        // A page-level inpaint rebuilds the overlay from scratch; keeping the
        // old one would preserve whatever wrong fill we are re-running to fix.
        return replaceOverlay(projectId, page, overlay)
    }

    /** Manual removal: paints the strokes into a mask and inpaints just that. */
    suspend fun removeRegion(
        projectId: String,
        page: Page,
        mask: Bitmap,
    ): Page {
        applyThreading()
        val source = projects.pageBitmap(projectId, page) ?: return page
        val overlay = inpaint().inpaint(
            InpaintEngine.Request(
                source = source,
                mask = mask,
                maskScale = TextMask.SCALE,
            ),
        )
        mask.recycle()
        return compositeOverlay(projectId, page, overlay)
    }

    private fun replaceOverlay(projectId: String, page: Page, overlay: Bitmap): Page {
        // The previous overlay is *not* deleted: undo points at it, and a file
        // that vanishes turns "undo the fill" into "undo every fill". Orphans
        // are swept when the project is next opened.
        val file = projects.newCleanupFile(projectId, page.id)
        file.outputStream().use { overlay.compress(Bitmap.CompressFormat.PNG, 100, it) }
        overlay.recycle()
        projects.invalidate(page)
        return page.copy(cleanupFile = file.name, status = PageStatus.CLEANED)
    }

    private fun compositeOverlay(projectId: String, page: Page, overlay: Bitmap): Page {
        val existing = projects.cleanupBitmap(projectId, page)?.copy(Bitmap.Config.ARGB_8888, true)
            ?: Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(existing)
        canvas.drawBitmap(overlay, 0f, 0f, Paint())
        overlay.recycle()
        val file = projects.newCleanupFile(projectId, page.id)
        file.outputStream().use { existing.compress(Bitmap.CompressFormat.PNG, 100, it) }
        existing.recycle()
        projects.invalidate(page)
        // A fresh name makes the canvas reload the overlay immediately. The
        // overlay it replaced stays on disk because undo points at it; the
        // project sweep removes it once nothing refers to it.
        return page.copy(cleanupFile = file.name, status = PageStatus.CLEANED)
    }

    fun close() {
        detector?.close()
        ocr?.close()
        inpaint?.close()
        detector = null
        detectorThresholds = null
        ocr = null
        inpaint = null
    }

    companion object {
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
