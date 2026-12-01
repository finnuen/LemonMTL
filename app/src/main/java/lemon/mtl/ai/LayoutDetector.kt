package lemon.mtl.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.app.ActivityManager
import kotlinx.coroutines.CancellationException
import org.tensorflow.lite.Interpreter
import lemon.mtl.domain.Rotation
import lemon.mtl.domain.unionBoxIndices
import lemon.mtl.model.Box
import lemon.mtl.model.Pt
import lemon.mtl.model.Region
import lemon.mtl.model.RegionKind
import lemon.mtl.model.TextLayer
import lemon.mtl.model.TextRole
import lemon.mtl.model.Typography
import lemon.mtl.model.WritingMode
import lemon.mtl.model.newId
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
/**
 * Koharu's layout model: RF-DETR Seg 2XL, exported at 528×528.
 *
 * The desktop checkpoint runs at 1152 and sees a whole page at roughly native
 * size. The exported TFLite graph is fixed at 528, which squashes a phone-sized
 * page to under half resolution and loses small text. To get that back the page
 * is also run in overlapping tiles: a 2×3 grid on a portrait page lifts the
 * effective scale from 0.47/0.33 to about 0.85/0.9, close to the desktop, and
 * the text boxes from every pass are merged.
 *
 * Text and bubbles come from every pass: a small balloon the whole-page pass
 * misses is still caught by the tile that saw it at full scale, and the merge
 * keeps a bubble crossing a seam as one region. Panels and onomatopoeia come
 * from the whole-page pass only, where a clipped copy cannot slip in.
 */
class LayoutDetector(
    private val context: Context,
    private val textThreshold: Float,
    private val bubbleThreshold: Float,
    private val panelThreshold: Float,
    private val threads: Int,
    /**
     * Whether a box whose ink cannot be separated is masked as its whole
     * rectangle. Only true when the smart fill will paint that box; see
     * [TextMask.build].
     */
    private val maskDenseBoxes: Boolean = true,
) : PageDetector {

    override val name: String = "Koharu Layout RF-DETR Seg 2XL"

    private data class Hit(
        val label: Int,
        val score: Float,
        val box: Box,
        val mask: FloatArray?,
        val pass: TilePass,
        /** The text's rotation in the page, degrees; 0 for a straight pass. */
        val angle: Float = 0f,
    )

    private val runners = ArrayList<Runner>()

    /**
     * One model instance, its own input buffer and output arrays. Passes run on
     * separate runners so the seven inferences overlap; the model's tensors are
     * not safe to share between threads.
     */
    private inner class Runner(threads: Int) {
        val interpreter = ModelLoader.open(context, "layout.tflite", threads)
        val inputBuffer = ByteBuffer.allocateDirect(1 * SIZE * SIZE * 3 * 4)
            .order(ByteOrder.nativeOrder())
        val boxesOut = Array(1) { Array(QUERIES) { FloatArray(4) } }
        val logitsOut = Array(1) { Array(QUERIES) { FloatArray(CLASSES) } }
        val masksOut = Array(1) { Array(MASK_SIDE) { Array(MASK_SIDE) { FloatArray(QUERIES) } } }

        fun close() {
            runCatching { interpreter.close() }
        }
    }

    /** Model instances the free memory can hold: each costs its mapped weights and workspace. */
    private fun memoryRunnerCap(): Int {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return 2
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        if (info.lowMemory) return 1
        val available = info.availMem / (1024 * 1024)
        return when {
            available >= 2000 -> 4
            available >= 1200 -> 3
            else -> 2
        }
    }

    /**
     * A runner pool sized to the device. On a High setting with six or more
     * cores, four runners two threads each overlap the seven passes (two waves);
     * below that the configured thread count is kept. The free-memory cap can
     * lower the count, and the runners are opened together because opening four
     * interpreters in a row cost seconds the page did not need.
     */
    private fun runnersFor(passCount: Int, onLoading: (Int, Int) -> Unit = { _, _ -> }): List<Runner> {
        if (runners.isNotEmpty()) return runners
        val cores = Threading.cores
        // High threading buys a wider burst: a phone with eight cores runs four
        // models two threads each, which halves the waves. Medium and below keep
        // the configured count, so a battery-saving setting still applies.
        val budget = if (threads >= 5) minOf(cores, 8) else threads
        var count: Int
        var perRunner: Int
        when {
            budget >= 6 -> {
                count = minOf(passCount, MAX_RUNNERS)
                perRunner = 2
            }

            budget == 5 -> {
                count = minOf(passCount, MAX_RUNNERS)
                perRunner = 1
            }

            else -> {
                count = minOf(passCount, maxOf(1, budget), MAX_RUNNERS)
                perRunner = 1
            }
        }
        // Four model instances are comfortable on a phone with memory to spare
        // and were enough to get the emulator killed, so the free-memory cap is
        // the difference between a parallel detection and a dead process.
        val memoryCap = memoryRunnerCap()
        count = minOf(count, memoryCap).coerceAtLeast(1)
        // On a four-core device, two passes two threads each beat four passes
        // one thread each in the measured emulator run.
        if (budget == 4 && count > 2) {
            count = 2
            perRunner = 2
        }
        // Opening four interpreters one after another costs a few seconds the
        // page did not need; they are independent, so they load together.
        val created = java.util.Collections.synchronizedList(ArrayList<Runner>(count))
        val setup = java.util.concurrent.Executors.newFixedThreadPool(count)
        val tasks = (0 until count).map {
            setup.submit {
                try {
                    created += Runner(perRunner)
                } catch (error: Throwable) {
                    PipelineLog.line("detection: one runner failed; ${error.message}")
                } finally {
                    onLoading(created.size, count)
                }
            }
        }
        tasks.forEach { runCatching { it.get() } }
        setup.shutdown()
        if (created.isEmpty()) created += Runner(maxOf(1, threads))
        runners += created
        PipelineLog.line(
            "detection: ${created.size} runner(s) x $perRunner thread(s) on $cores core(s), " +
                "budget $budget, memory cap $memoryCap",
        )
        return runners
    }

    /**
     * Runs the whole-page pass and the tiles, reporting progress as each pass
     * completes. The passes run on a pool, so the callback is serialised: it
     * can arrive from any worker and the caller updates shared UI state.
     */
    override fun detect(
        source: Bitmap,
        isCancelled: () -> Boolean,
        onProgress: (DetectPhase, Int, Int) -> Unit,
        maskOnly: Boolean,
    ): DetectionResult {
        val started = System.currentTimeMillis()
        // A run stopped between pages must not open a 131 MB model for passes
        // nobody will see, and a stop during the passes must not let the page
        // commit: throwing CancellationException keeps the previous boxes.
        if (isCancelled()) throw CancellationException("Detection stopped")
        val passes = passesFor(source)
        val progressLock = Any()
        val pool = runnersFor(passes.size) { opened, total ->
            synchronized(progressLock) { onProgress(DetectPhase.LOADING, opened, total) }
        }
        val hits = java.util.Collections.synchronizedList(ArrayList<Hit>(passes.size * 24))
        val timings = LongArray(passes.size)
        // The two turned passes belong to the same bar, or it sat at 100 %
        // while they ran.
        val totalPasses = passes.size + ANGLED_PASSES.size
        val queue = java.util.concurrent.ArrayBlockingQueue<Runner>(pool.size).apply {
            addAll(pool)
        }
        val completed = java.util.concurrent.atomic.AtomicInteger(0)
        val executor = java.util.concurrent.Executors.newFixedThreadPool(pool.size)
        try {
            val futures = passes.mapIndexed { index, pass ->
                executor.submit {
                    val runner = queue.take()
                    val passStarted = System.currentTimeMillis()
                    try {
                        // A stop takes the passes that have not begun; the one
                        // already running is a native call that cannot be cut.
                        if (isCancelled()) return@submit
                        val found = runPass(runner, source, pass)
                        hits.addAll(found)
                        timings[index] = System.currentTimeMillis() - passStarted
                    } finally {
                        queue.put(runner)
                        val done = completed.incrementAndGet()
                        if (!isCancelled()) {
                            synchronized(progressLock) {
                                onProgress(DetectPhase.PASSES, done, totalPasses)
                            }
                        }
                    }
                }
            }
            futures.forEach { it.get() }
        } finally {
            executor.shutdown()
        }
        // A page whose text is turned (a diagonal caption, a slanted banner) is
        // read at a quarter turn by the model's usual orientation. Two whole
        // passes on the page turned +30 and -30 degrees catch text within about
        // 30 degrees either way; their boxes are mapped back and their angle is
        // stored, so OCR and filling can follow the turn.
        if (!isCancelled()) {
            val angledRunner = queue.take()
            try {
                for ((index, degrees) in ANGLED_PASSES.withIndex()) {
                    if (isCancelled()) break
                    hits += angledTextHits(angledRunner, source, degrees)
                    if (!isCancelled()) {
                        synchronized(progressLock) {
                            onProgress(DetectPhase.PASSES, passes.size + index + 1, totalPasses)
                        }
                    }
                }
            } finally {
                queue.put(angledRunner)
            }
        }
        if (isCancelled()) throw CancellationException("Detection stopped")
        val passTimings = StringBuilder()
        for (index in passes.indices) {
            val pass = passes[index]
            passTimings.append(pass.width).append('x').append(pass.height)
                .append(':').append(timings[index]).append(' ')
        }

        // Text: every pass contributes, and a box found partially by one pass
        // and fully by another is merged into the union. Bubbles come from
        // every pass for the same reason; panels and onomatopoeia come only
        // from the whole-page pass, so a clipped copy from a tile cannot slip
        // into the full-page set.
        val fullHits = hits.filter { it.pass.full }
        // Straight boxes first; a turned box is only kept when it is a text the
        // straight passes did not already find, so the extra passes cannot add
        // duplicates of upright lettering.
        val straightTexts = mergeText(hits.filter { it.label == CLASS_TEXT && it.angle == 0f })
        val angledTexts = suppressAngled(
            hits.filter { it.label == CLASS_TEXT && it.angle != 0f },
            straightTexts,
        )
        val texts = mergeText(straightTexts + angledTexts)
        val bubbles = suppressBubbles(hits.filter { it.label == CLASS_BUBBLE })
        val panels = suppress(fullHits.filter { it.label == CLASS_PANEL })
        val onomatopoeia = suppress(fullHits.filter { it.label == CLASS_ONO })
        val nonText = (bubbles + panels + onomatopoeia).sortedWith(
            compareBy<Hit> { it.box.top }.thenByDescending { it.box.left },
        )

        val regions = ArrayList<Region>(nonText.size + texts.size)
        for (hit in nonText) {
            when (hit.label) {
                CLASS_BUBBLE -> regions += Region(
                    id = newId("rg"),
                    kind = RegionKind.BUBBLE,
                    box = hit.box,
                    polygon = contourOf(hit, source.width, source.height),
                    score = hit.score,
                )

                CLASS_PANEL -> regions += Region(
                    id = newId("rg"),
                    kind = RegionKind.PANEL,
                    box = hit.box,
                    score = hit.score,
                )

                else -> regions += Region(
                    id = newId("rg"),
                    kind = RegionKind.ONOMATOPOEIA,
                    box = hit.box,
                    score = hit.score,
                )
            }
        }

        val layers = ArrayList<TextLayer>(texts.size)
        for (hit in texts) {
            val box = hit.box
            if (box.width < 2f || box.height < 2f) continue
            val region = Region(
                id = newId("rg"),
                kind = RegionKind.TEXT,
                box = box,
                score = hit.score,
            )
            regions += region
            val direction = when {
                // A turned box was upright in its own frame; the mapped AABB's
                // shape says nothing about whether the text runs in columns.
                hit.angle != 0f -> WritingMode.HORIZONTAL
                box.height >= box.width * 1.15f -> WritingMode.VERTICAL
                else -> WritingMode.HORIZONTAL
            }
            layers += TextLayer(
                id = newId("tx"),
                regionId = region.id,
                box = box,
                typography = TypographySampler.sample(source, box),
                role = TextRole.DIALOGUE,
                direction = direction,
                angle = hit.angle,
            )
        }

        // Link each text layer to the bubble that contains it: the smallest
        // balloon whose box holds the text centre wins, matching koharu's
        // "smallest qualifying container" rule.
        val bubbleRegions = regions.filter { it.kind == RegionKind.BUBBLE }
        val linked = layers.map { layer ->
            val containing = bubbleRegions.filter { it.box.contains(layer.box.centerX, layer.box.centerY) }
            val bubble = containing.minByOrNull { it.box.width * it.box.height }
                ?: bubbleRegions.maxByOrNull { Polygons.iou(it.box, layer.box) }
                    ?.takeIf { Polygons.iou(it.box, layer.box) >= 0.3f }
            if (bubble != null) layer.copy(bubbleId = bubble.id) else layer
        }

        // The inpainting mask is the union of the text instance masks, not the
        // text boxes: the balloons' own outlines and the artwork around the
        // lettering must survive. Tile passes give a finer mask than the
        // whole-page pass (5 px per cell instead of 8.5), so the coarse masks
        // are only used when the page was not tiled.
        val tiled = passes.size > 1
        val planes = hits
            .filter {
                it.label == CLASS_TEXT && it.mask != null && it.angle == 0f &&
                    (!tiled || !it.pass.full)
            }
            .map {
                TextMask.Plane(
                    values = it.mask!!,
                    side = MASK_SIDE,
                    left = it.pass.left,
                    top = it.pass.top,
                    width = it.pass.width,
                    height = it.pass.height,
                    box = it.box,
                )
            }
        val maskStarted = System.currentTimeMillis()
        val mask = TextMask.build(
            source.width,
            source.height,
            planes,
            bubbleRegions.map { it.box to it.polygon },
            source = source,
            // Turned text has no instance plane in page space; its lettering is
            // masked from the ink inside its own turned box instead.
            inkBoxes = layers
                .filter { it.angle != 0f }
                .map { it.box to it.angle },
            denseBoxesAsBlocks = maskDenseBoxes,
        )
        val maskMillis = System.currentTimeMillis() - maskStarted
        val millis = System.currentTimeMillis() - started
        if (maskOnly) {
            // Segmentation only: the caller wants the mask, so the regions,
            // the layers and their sampled typography are not built.
            PipelineLog.line(
                "layout masks-only passes=${passes.size} [$passTimings] " +
                    "mask=${maskMillis}ms total=${millis}ms",
            )
            return DetectionResult(
                regions = emptyList(),
                texts = emptyList(),
                mask = mask,
                maskScale = TextMask.SCALE,
                millis = millis,
            )
        }
        PipelineLog.line(
            "layout passes=${passes.size} [$passTimings] text=${layers.size} " +
                "bubbles=${bubbleRegions.size} panels=${panels.size} ono=${onomatopoeia.size} " +
                "mask=${maskMillis}ms total=${millis}ms",
        )
        return DetectionResult(
            regions = regions,
            texts = linked,
            mask = mask,
            maskScale = TextMask.SCALE,
            millis = millis,
        )
    }

    // ---- passes ------------------------------------------------------------

    private fun passesFor(source: Bitmap): List<TilePass> =
        LayoutTiling.passes(source.width, source.height)

    /**
     * One whole-page pass on the page turned by [degrees], with each text box
     * mapped back and its angle set. Only text is taken: a bubble or panel seen
     * at a turn adds nothing the straight passes did not already have.
     */
    private fun angledTextHits(runner: Runner, source: Bitmap, degrees: Float): List<Hit> {
        val width = source.width
        val height = source.height
        val rotated = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(rotated)
        canvas.translate(width / 2f, height / 2f)
        canvas.rotate(degrees)
        canvas.translate(-width / 2f, -height / 2f)
        canvas.drawBitmap(source, 0f, 0f, null)
        val pass = TilePass(0, 0, width, height, full = true)
        val found = runPass(runner, rotated, pass)
        rotated.recycle()
        val cx = width / 2f
        val cy = height / 2f
        return found.filter { it.label == CLASS_TEXT && it.score >= ANGLED_TEXT_SCORE }.map { hit ->
            var left = Float.MAX_VALUE
            var top = Float.MAX_VALUE
            var right = -Float.MAX_VALUE
            var bottom = -Float.MAX_VALUE
            for ((x, y) in listOf(
                hit.box.left to hit.box.top,
                hit.box.right to hit.box.top,
                hit.box.right to hit.box.bottom,
                hit.box.left to hit.box.bottom,
            )) {
                val point = Rotation.point(x, y, cx, cy, -degrees)
                if (point.x < left) left = point.x
                if (point.x > right) right = point.x
                if (point.y < top) top = point.y
                if (point.y > bottom) bottom = point.y
            }
            val box = Box(
                left.coerceIn(0f, width.toFloat()),
                top.coerceIn(0f, height.toFloat()),
                right.coerceIn(0f, width.toFloat()),
                bottom.coerceIn(0f, height.toFloat()),
            )
            hit.copy(box = box, mask = null, angle = -degrees)
        }.filter { it.box.width >= 8f && it.box.height >= 8f }
    }

    private fun runPass(runner: Runner, source: Bitmap, pass: TilePass): List<Hit> {
        val crop = if (pass.full && pass.width == source.width && pass.height == source.height) {
            source
        } else {
            Bitmap.createBitmap(source, pass.left, pass.top, pass.width, pass.height)
        }
        val scaled = Bitmap.createScaledBitmap(crop, SIZE, SIZE, true)
        if (crop !== source && crop !== scaled) crop.recycle()
        val pixels = IntArray(SIZE * SIZE)
        scaled.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        if (scaled !== source) scaled.recycle()

        val buffer = runner.inputBuffer.also { it.rewind() }
        for (index in 0 until SIZE * SIZE) {
            val color = pixels[index]
            buffer.putFloat(((Color.red(color) / 255f) - 0.485f) / 0.229f)
            buffer.putFloat(((Color.green(color) / 255f) - 0.456f) / 0.224f)
            buffer.putFloat(((Color.blue(color) / 255f) - 0.406f) / 0.225f)
        }
        buffer.rewind()

        runner.interpreter.runForMultipleInputsOutputs(
            arrayOf<Any>(buffer),
            hashMapOf<Int, Any>(0 to runner.boxesOut, 1 to runner.logitsOut, 2 to runner.masksOut),
        )

        // Desktop takes the best 160 of the 300x5 query/class pairs first, then
        // applies the per-class threshold. Doing it in that order keeps a weak
        // text query from being crowded out by background/panel scores.
        val scores = FloatArray(QUERIES * CLASSES)
        for (query in 0 until QUERIES) {
            for (label in 0 until CLASSES) {
                scores[query * CLASSES + label] = sigmoid(runner.logitsOut[0][query][label])
            }
        }
        val ranked = scores.indices.sortedByDescending { scores[it] }.take(NUM_SELECT)

        val hits = ArrayList<Hit>(ranked.size)
        for (index in ranked) {
            val query = index / CLASSES
            val label = index % CLASSES
            if (label == CLASS_BACKGROUND) continue
            val score = scores[index]
            if (score <= thresholdFor(label)) continue
            val raw = runner.boxesOut[0][query]
            val box = Box(
                (pass.left + raw[0] * pass.width - raw[2] * pass.width / 2f).coerceIn(0f, source.width.toFloat()),
                (pass.top + raw[1] * pass.height - raw[3] * pass.height / 2f).coerceIn(0f, source.height.toFloat()),
                (pass.left + raw[0] * pass.width + raw[2] * pass.width / 2f).coerceIn(0f, source.width.toFloat()),
                (pass.top + raw[1] * pass.height + raw[3] * pass.height / 2f).coerceIn(0f, source.height.toFloat()),
            )
            if (box.width < 2f || box.height < 2f) continue
            if (label != CLASS_TEXT && !pass.full) continue
            val mask = if (label == CLASS_TEXT || label == CLASS_BUBBLE) planeOf(runner, query) else null
            hits += Hit(label, score, box, mask, pass)
        }
        return hits
    }

    private fun planeOf(runner: Runner, query: Int): FloatArray {
        val plane = FloatArray(MASK_SIDE * MASK_SIDE)
        for (y in 0 until MASK_SIDE) {
            for (x in 0 until MASK_SIDE) {
                plane[y * MASK_SIDE + x] = runner.masksOut[0][y][x][query]
            }
        }
        return plane
    }

    /**
     * Text boxes from every pass, merged when they overlap: the whole-page pass
     * gives a partial sentence, the tile that saw it fully gives the rest, and
     * the union is the box worth reading. The union may not balloon past 1.5x
     * the larger box, so two neighbouring bubbles cannot chain into one.
     */
    private fun mergeText(hits: List<Hit>): List<Hit> {
        val sorted = hits.sortedByDescending { it.score }
        val merged = ArrayList<Hit>()
        for (hit in sorted) {
            var target = -1
            for (index in merged.indices) {
                val other = merged[index].box
                val intersection = intersectionArea(other, hit.box)
                if (intersection <= 0f) continue
                val union = Polygons.area(other) + Polygons.area(hit.box) - intersection
                val iou = if (union <= 0f) 0f else intersection / union
                val containment = intersection / min(Polygons.area(other), Polygons.area(hit.box))
                if (iou < 0.35f && containment < 0.6f) continue
                val grown = other.union(hit.box)
                if (Polygons.area(grown) > Polygons.area(other) * 1.8f + 128f) continue
                target = index
                break
            }
            if (target < 0) {
                merged += hit
            } else {
                val previous = merged[target]
                merged[target] = previous.copy(
                    box = previous.box.union(hit.box),
                    score = max(previous.score, hit.score),
                )
            }
        }
        // A pass that sees two close lines as one instance reports their union
        // as a third box next to the two real ones; drop it.
        val unions = unionBoxIndices(merged.map { it.box })
        val kept = if (unions.isEmpty()) merged else merged.filterIndexed { index, _ -> index !in unions }
        return kept.sortedWith(compareBy<Hit> { it.box.top }.thenByDescending { it.box.left })
    }

    /**
     * Bubble NMS across passes. A balloon seen by two passes comes back as two
     * boxes; the larger one wins, because a box clipped by a tile edge is the
     * one to drop.
     */
    private fun suppressBubbles(hits: List<Hit>): List<Hit> {
        val accepted = ArrayList<Hit>()
        for (hit in hits.sortedByDescending { it.score }) {
            val duplicate = accepted.indexOfFirst { other ->
                val intersection = intersectionArea(other.box, hit.box)
                if (intersection <= 0f) return@indexOfFirst false
                val smaller = min(Polygons.area(other.box), Polygons.area(hit.box))
                Polygons.iou(other.box, hit.box) >= NMS_IOU || intersection / smaller >= 0.6f
            }
            if (duplicate < 0) {
                accepted += hit
            } else if (Polygons.area(hit.box) > Polygons.area(accepted[duplicate].box)) {
                accepted[duplicate] = hit
            }
            if (accepted.size >= NUM_SELECT) break
        }
        return accepted
    }

    /** Per-class greedy NMS at 0.5, as the desktop detector does. */
    private fun suppress(hits: List<Hit>): List<Hit> {
        val accepted = ArrayList<Hit>(hits.size)
        for (hit in hits.sortedByDescending { it.score }) {
            if (accepted.any { it.label == hit.label && Polygons.iou(it.box, hit.box) >= NMS_IOU }) continue
            accepted += hit
            if (accepted.size >= NUM_SELECT) break
        }
        return accepted
    }

    /**
     * Turned-text hits that are not already covered by a straight box, and not
     * duplicates of each other. The ±30 passes see upright lettering at an
     * angle too, so without this every text box would gain a second copy.
     */
    private fun suppressAngled(angled: List<Hit>, straight: List<Hit>): List<Hit> {
        if (angled.isEmpty()) return emptyList()
        val kept = ArrayList<Hit>(angled.size)
        for (hit in angled.sortedByDescending { it.score }) {
            val area = Polygons.area(hit.box)
            if (area <= 0f) continue
            val known = straight.any { other ->
                val intersection = intersectionArea(hit.box, other.box)
                intersection > 0f &&
                    intersection / min(area, Polygons.area(other.box)) >= 0.35f
            }
            if (known) continue
            val duplicate = kept.any { other ->
                val intersection = intersectionArea(hit.box, other.box)
                val smaller = min(area, Polygons.area(other.box))
                intersection > 0f &&
                    (Polygons.iou(hit.box, other.box) >= 0.45f || intersection / smaller >= 0.7f)
            }
            if (!duplicate) kept += hit
        }
        return kept
    }

    private fun intersectionArea(a: Box, b: Box): Float {
        val left = max(a.left, b.left)
        val top = max(a.top, b.top)
        val right = min(a.right, b.right)
        val bottom = min(a.bottom, b.bottom)
        return max(0f, right - left) * max(0f, bottom - top)
    }

    private fun contourOf(hit: Hit, width: Int, height: Int): List<Pt> {
        val plane = hit.mask ?: return emptyList()
        val normalised = Polygons.largestContour(plane, MASK_SIDE)
        return normalised.map {
            Pt(
                (hit.pass.left + it.x * hit.pass.width).coerceIn(0f, width.toFloat()),
                (hit.pass.top + it.y * hit.pass.height).coerceIn(0f, height.toFloat()),
            )
        }
    }

    private fun thresholdFor(label: Int): Float = when (label) {
        CLASS_TEXT -> textThreshold
        CLASS_BUBBLE -> bubbleThreshold
        CLASS_PANEL -> panelThreshold
        else -> ONOMATOPOEIA_THRESHOLD
    }

    private fun sigmoid(value: Float): Float = 1f / (1f + exp(-value))

    override fun close() {
        for (runner in runners) runner.close()
        runners.clear()
    }

    private companion object {
        const val SIZE = 528
        const val QUERIES = 300
        const val CLASSES = 5
        const val MASK_SIDE = 132
        const val NUM_SELECT = 160

        const val CLASS_TEXT = 0
        const val CLASS_ONO = 1
        const val CLASS_BUBBLE = 2
        const val CLASS_PANEL = 3
        const val CLASS_BACKGROUND = 4

        /** Desktop's threshold for onomatopoeia; the app does not expose it. */
        const val ONOMATOPOEIA_THRESHOLD = 0.2f
        const val NMS_IOU = 0.5f

        /** Model instances the passes may run on at once. */
        const val MAX_RUNNERS = 4
    }
}

/** The page is turned this far for the diagonal-text passes. */
private val ANGLED_PASSES = listOf(-30f, 30f)

/**
 * A turned pass is a second chance at any page, so it takes a confident hit
 * only: at the ordinary text threshold it added a 0.26 box over artwork on
 * 18.jpg, which no straight pass had claimed.
 */
private const val ANGLED_TEXT_SCORE = 0.4f

/** Builds the page-sized text mask that inpainting consumes. */
object TextMask {
    const val SCALE = 0.5f

    /** Ink is a cell whose 3x3 average luma is this far from the box background. */
    private const val INK_DELTA = 26
    /** `stampBoxInk` found strokes and wrote them into the mask. */
    private const val INK_STAMPED = 1
    /** The box has no strokes of its own; the model's instance plane is the mask. */
    private const val INK_NONE = 0
    /** The ink test cannot separate the lettering: mask the box, fill it with paper. */
    private const val INK_INDISTINCT = 2
    /** How far the local paper search looks, in half-scale cells (16 page px). */
    private const val INK_WINDOW = 8
    /** A cell this dark can be part of a drawn line. */
    private const val LINE_LUMA = 160
    /**
     * A dark run this long along one axis, no thicker than [LINE_THICK] across,
     * is a drawn line. It has to be long: a panel rule or a frame border runs
     * for hundreds of pixels, while a kanji stroke is 40-60 px, so a shorter
     * threshold punched glyph strokes out of the mask and left the lettering
     * behind (the "LaMa-only got worse" report). At 24 the filter cleared 501
     * cells on 18.jpg; at 64 only the frame segments it was written for.
     */
    private const val LINE_RUN = 64
    private const val LINE_THICK = 4
    /**
     * The most of a box that may count as ink. It rejects a blank patch of tone,
     * which would otherwise light up all over — but the limit is 0.7, not 0.5:
     * 18.jpg's 踏む box holds two dense elements (the two glyphs and the arrow
     * under them), and above half the box the test gave up and the model's
     * 132-cell *block* was used instead, which painted a white rectangle over
     * the dotted tone. The component filters below (dots, long lines) are what
     * keep real texture out.
     */
    private const val INK_MAX_FRACTION = 0.7
    /** Components smaller than this are screentone dots, not strokes. */
    private const val MIN_STROKE_CELLS = 4
    private const val MIN_STROKE_SPAN = 2

    /**
     * One text instance mask: a [side] x [side] logit plane covering the pass
     * crop [left],[top],[width],[height] in page pixels, for the text whose
     * box is [box].
     */
    data class Plane(
        val values: FloatArray,
        val side: Int,
        val left: Int,
        val top: Int,
        val width: Int,
        val height: Int,
        val box: Box,
    )

    /**
     * Stamps every text instance mask at half page scale and closes it: the
     * mask follows the lettering instead of its bounding box, so the balloon
     * outline and the artwork beside the text are left for LaMa to read.
     *
     * A mask that belongs to a balloon is clipped to the balloon's polygon,
     * a couple of pixels inside its outline. Without that clip the coarse
     * instance mask ran over the balloon line and the fill erased it.
     */
    fun build(
        pageWidth: Int,
        pageHeight: Int,
        planes: List<Plane>,
        bubbles: List<Pair<Box, List<Pt>>> = emptyList(),
        source: Bitmap? = null,
        /** Turned text without an instance plane: ink inside (box, angle). */
        inkBoxes: List<Pair<Box, Float>> = emptyList(),
        /**
         * Mask a dense box as its whole rectangle. That is only right when a
         * fill will paint the box — the smart fill's paper pass — because the
         * mask is what the model has to rebuild: a solid block hands LaMa a
         * rectangle to invent, while the glyph plane gives it strokes to
         * continue. With the smart fill off this stays false and the mask is
         * the model's plane, which is what made LaMa-only fills clean.
         */
        denseBoxesAsBlocks: Boolean = true,
    ): Bitmap? {
        if (planes.isEmpty() && inkBoxes.isEmpty()) return null
        val width = (pageWidth * SCALE).roundToInt().coerceAtLeast(1)
        val height = (pageHeight * SCALE).roundToInt().coerceAtLeast(1)
        val bits = BooleanArray(width * height)
        var stamped = false
        val bubbleMasks = HashMap<Int, BooleanArray?>()
        val margin = max(1.5f, (max(pageWidth, pageHeight) / 1024f) * 3f)
        val pagePixels = source?.let { bitmap ->
            IntArray(bitmap.width * bitmap.height).also {
                bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            }
        }

        for (plane in planes) {
            val bubbleIndex = bubbles.indices
                .filter { bubbles[it].first.contains(plane.box.centerX, plane.box.centerY) }
                .minByOrNull { Polygons.area(bubbles[it].first) }
            // Lettering is masked as strokes wherever the strokes can be read,
            // not as the instance block. The block is the model's coarse text
            // region at 132 cells, and it swallows whatever shares the box: on
            // 18.jpg it covered the arrow under 踏む and filled it white, and a
            // block that reached a balloon's line erased the line. Strokes leave
            // the artwork and the white inside a balloon as context, which is
            // also what keeps LaMa from filling the hole with hatching. The
            // instance block stays as the fallback for a box whose ink cannot be
            // separated from its background (a busy or noisy patch).
            if (source != null && pagePixels != null) {
                when (stampBoxInk(
                    pagePixels,
                    source.width,
                    source.height,
                    plane.box,
                    bits,
                    width,
                    height,
                    backgroundFromRing = true,
                )) {
                    INK_STAMPED -> {
                        stamped = true
                        continue
                    }

                    INK_INDISTINCT -> {
                        // The lettering fills the box and no background can be
                        // read out of it. Mask the box itself only when a fill
                        // will paint it; otherwise the model would be handed a
                        // rectangle to invent, which is what wrecked a LaMa-only
                        // pass. The thin-line pass below keeps a frame either way.
                        if (denseBoxesAsBlocks) {
                            stampBoxRect(bits, width, height, plane.box)
                            stamped = true
                            continue
                        }
                        Unit
                    }

                    // A box with no strokes of its own keeps the model's plane,
                    // which is glyph-shaped and already where the lettering is.
                    else -> Unit
                }
            }
            val clip = bubbleIndex?.let { index ->
                bubbleMasks.getOrPut(index) {
                    clipMask(
                        bubbles[index].second,
                        width,
                        height,
                        margin,
                        pageWidth,
                        pageHeight,
                    )
                }
            }
            // Bilinear like the desktop's mask projection: block-stamping each
            // mask cell made the mask chunky, and its extra width ate the thin
            // balloon outlines the fill is supposed to leave alone.
            val destLeft = (plane.left * SCALE).toInt().coerceAtLeast(0)
            val destTop = (plane.top * SCALE).toInt().coerceAtLeast(0)
            val destRight = ((plane.left + plane.width) * SCALE).toInt().coerceAtMost(width)
            val destBottom = ((plane.top + plane.height) * SCALE).toInt().coerceAtMost(height)
            if (destRight <= destLeft || destBottom <= destTop) continue
            val stepX = plane.side.toFloat() / (plane.width * SCALE)
            val stepY = plane.side.toFloat() / (plane.height * SCALE)
            for (y in destTop until destBottom) {
                val py = (y + 0.5f - plane.top * SCALE) * stepY - 0.5f
                val row = y * width
                for (x in destLeft until destRight) {
                    if (clip != null && !clip[row + x]) continue
                    val px = (x + 0.5f - plane.left * SCALE) * stepX - 0.5f
                    if (sample(plane.values, plane.side, px, py) > 0f) {
                        bits[row + x] = true
                        stamped = true
                    }
                }
            }
        }
        if (source != null && pagePixels != null && inkBoxes.isNotEmpty()) {
            for ((box, angle) in inkBoxes) {
                val inked = if (angle == 0f) {
                    // A box in this list was detected, not drawn, so it hugs its
                    // lettering: its own border is ink and the ring just outside
                    // it is the page's background. Reading the border instead
                    // inverts the test and masks the box's outside.
                    stampBoxInk(
                        pagePixels,
                        source.width,
                        source.height,
                        box,
                        bits,
                        width,
                        height,
                        backgroundFromRing = true,
                    )
                } else {
                    stampRotatedBoxInk(
                        pagePixels,
                        source.width,
                        source.height,
                        box,
                        angle,
                        bits,
                        width,
                        height,
                    )
                }
                // A turned box has no instance plane at all: nothing to fall
                // back to, so an inseparable one is left alone rather than
                // masked as a straight rectangle.
                if (inked == INK_STAMPED) stamped = true
            }
        }
        if (!stamped) return null

        // A light close only. The desktop can dilate its glyph-tight masks by
        // ~9 px because the balloon line is still far away; these instance
        // masks are block-shaped at 132 cells, so a 10 px dilation ran over the
        // balloon outline and the fill erased it. Four page pixels closes the
        // gaps between strokes and stops short of the line.
        var current = bits
        current = morph(current, width, height, 3, dilate = true)
        // Dilation can bridge lettering into a panel border or an inset frame
        // the text touches, and then the fill paints that line out. On 18.jpg
        // the label inside the right-hand inset sits on its top border, which
        // came back with a gap. A drawn line is dark and thin: long along its
        // own axis, a few cells across. Clearing those cells from the mask
        // leaves the line, whatever the mask claimed.
        if (source != null && pagePixels != null) {
            current = withoutThinLines(current, pagePixels, source.width, source.height, width, height)
        }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height)
        for (index in current.indices) {
            pixels[index] = if (current[index]) Color.WHITE else Color.BLACK
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return bitmap
    }

    /**
     * Cells that belong to a drawn line, cleared from the mask.
     *
     * A line is dark, long along one axis and thin across it. The mask is
     * dilated before this runs, so lettering that touches a frame or a panel
     * rule can drag the line into the mask; painting that segment leaves a gap
     * in the frame (18.jpg's right-hand inset lost its top border where the
     * label sat on it). Clearing the cells from the mask leaves the line
     * standing and keeps it away from LaMa.
     */
    private fun withoutThinLines(
        bits: BooleanArray,
        pagePixels: IntArray,
        sourceWidth: Int,
        sourceHeight: Int,
        width: Int,
        height: Int,
    ): BooleanArray {
        // Runs are measured at page resolution: a panel border or a frame is
        // 3-4 px thick, while a glyph stroke is 6-10 px, and at half scale the
        // two overlap. A cell of the mask is on a line when the page pixel at
        // its centre is dark, at least LINE_RUN long along one axis and no more
        // than LINE_THICK across the other.
        val pageSize = sourceWidth * sourceHeight
        val dark = BooleanArray(pageSize)
        for (index in 0 until pageSize) {
            val color = pagePixels[index]
            val luma = (Color.red(color) * 54 + Color.green(color) * 183 + Color.blue(color) * 19) shr 8
            if (luma <= LINE_LUMA) dark[index] = true
        }
        val horizontal = IntArray(pageSize)
        val vertical = IntArray(pageSize)
        for (y in 0 until sourceHeight) {
            var run = 0
            for (x in 0 until sourceWidth) {
                val index = y * sourceWidth + x
                run = if (dark[index]) run + 1 else 0
                horizontal[index] = run
            }
            run = 0
            for (x in sourceWidth - 1 downTo 0) {
                val index = y * sourceWidth + x
                run = if (dark[index]) run + 1 else 0
                horizontal[index] += run - 1
            }
        }
        for (x in 0 until sourceWidth) {
            var run = 0
            for (y in 0 until sourceHeight) {
                val index = y * sourceWidth + x
                run = if (dark[index]) run + 1 else 0
                vertical[index] = run
            }
            run = 0
            for (y in sourceHeight - 1 downTo 0) {
                val index = y * sourceWidth + x
                run = if (dark[index]) run + 1 else 0
                vertical[index] += run - 1
            }
        }
        var cleared = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                val cell = y * width + x
                if (!bits[cell]) continue
                val px = ((x + 0.5f) / SCALE).toInt().coerceIn(0, sourceWidth - 1)
                val py = ((y + 0.5f) / SCALE).toInt().coerceIn(0, sourceHeight - 1)
                val index = py * sourceWidth + px
                if (!dark[index]) continue
                val across = horizontal[index]
                val down = vertical[index]
                val line = (across >= LINE_RUN && down <= LINE_THICK) ||
                    (down >= LINE_RUN && across <= LINE_THICK)
                if (line) {
                    bits[cell] = false
                    cleared++
                }
            }
        }
        if (cleared > 0) {
            PipelineLog.line("text mask: $cleared cell(s) of drawn line kept out")
        }
        return bits
    }

    /** Cells strictly inside the polygon, at least [margin] page px from its edge. */
    private fun clipMask(
        polygon: List<Pt>,
        width: Int,
        height: Int,
        margin: Float,
        pageWidth: Int,
        pageHeight: Int,
    ): BooleanArray? {
        if (polygon.size < 3) return null
        val bounds = Polygons.bounds(polygon).clampTo(pageWidth, pageHeight)
        val left = ((bounds.left * SCALE).toInt() - 1).coerceAtLeast(0)
        val top = ((bounds.top * SCALE).toInt() - 1).coerceAtLeast(0)
        val right = ((bounds.right * SCALE).toInt() + 2).coerceAtMost(width)
        val bottom = ((bounds.bottom * SCALE).toInt() + 2).coerceAtMost(height)
        if (right <= left || bottom <= top) return null
        val mask = BooleanArray(width * height)
        val marginSquared = margin * margin
        for (y in top until bottom) {
            for (x in left until right) {
                val px = (x + 0.5f) / SCALE
                val py = (y + 0.5f) / SCALE
                if (!Polygons.contains(polygon, px, py)) continue
                if (Polygons.edgeDistanceSquared(polygon, px, py) < marginSquared) continue
                mask[y * width + x] = true
            }
        }
        return mask
    }

    /** Bilinear sample of a mask plane; edges clamp. */
    private fun sample(values: FloatArray, side: Int, x: Float, y: Float): Float {
        val cx = x.coerceIn(0f, (side - 1).toFloat())
        val cy = y.coerceIn(0f, (side - 1).toFloat())
        val x0 = cx.toInt()
        val y0 = cy.toInt()
        val x1 = (x0 + 1).coerceAtMost(side - 1)
        val y1 = (y0 + 1).coerceAtMost(side - 1)
        val fx = cx - x0
        val fy = cy - y0
        val top = values[y0 * side + x0] * (1 - fx) + values[y0 * side + x1] * fx
        val bottom = values[y1 * side + x0] * (1 - fx) + values[y1 * side + x1] * fx
        return top * (1 - fy) + bottom * fy
    }

    /**
     * Ink mask inside the given boxes, at half page scale.
     *
     * A box the user drew has no instance mask, and masking the whole box
     * erased the artwork around the lettering (the white rectangle). The local
     * background is the median of the box border; a cell is ink when its 3x3
     * average is far from that, and only components large enough to be strokes
     * survive, so screentone dots are ignored. A box with no strokes yields
     * null, and the caller then leaves the page alone.
     */
    fun ink(source: Bitmap, boxes: List<Box>, angles: List<Float> = emptyList()): Bitmap? {
        if (boxes.isEmpty()) return null
        val width = (source.width * SCALE).roundToInt().coerceAtLeast(1)
        val height = (source.height * SCALE).roundToInt().coerceAtLeast(1)
        val pixels = IntArray(source.width * source.height)
        source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        val bits = BooleanArray(width * height)
        var found = false
        for ((index, box) in boxes.withIndex()) {
            val angle = angles.getOrElse(index) { 0f }
            val stamped = if (angle == 0f) {
                stampBoxInk(pixels, source.width, source.height, box, bits, width, height)
            } else {
                stampRotatedBoxInk(
                    pixels,
                    source.width,
                    source.height,
                    box,
                    angle,
                    bits,
                    width,
                    height,
                )
            }
            if (stamped == INK_STAMPED) found = true
        }
        if (!found) return null
        return toMaskBitmap(bits, width, height)
    }

    /**
     * Ink inside a box drawn at [angle]: the box is sampled in its own turned
     * frame, so the strokes of a 45-degree box are masked where they are and the
     * fill follows the box instead of its axis-aligned bounds (which painted a
     * straight white rectangle).
     */
    private fun stampRotatedBoxInk(
        pixels: IntArray,
        sourceWidth: Int,
        sourceHeight: Int,
        box: Box,
        angle: Float,
        bits: BooleanArray,
        width: Int,
        height: Int,
    ): Int {
        val cx = box.centerX
        val cy = box.centerY
        val corners = listOf(
            Rotation.point(box.left, box.top, cx, cy, angle),
            Rotation.point(box.right, box.top, cx, cy, angle),
            Rotation.point(box.right, box.bottom, cx, cy, angle),
            Rotation.point(box.left, box.bottom, cx, cy, angle),
        )
        val left = (corners.minOf { it.x } * SCALE).toInt().coerceIn(0, width - 1)
        val top = (corners.minOf { it.y } * SCALE).toInt().coerceIn(0, height - 1)
        val right = (corners.maxOf { it.x } * SCALE).toInt().coerceIn(left + 1, width)
        val bottom = (corners.maxOf { it.y } * SCALE).toInt().coerceIn(top + 1, height)
        val bw = right - left
        val bh = bottom - top
        if (bw < 4 || bh < 4) return INK_NONE

        val inside = BooleanArray(bw * bh)
        val luma = IntArray(bw * bh)
        val border = ArrayList<Int>((bw + bh) * 2)
        var insideCount = 0
        val ringPage = 6f
        for (y in 0 until bh) {
            for (x in 0 until bw) {
                val cell = y * bw + x
                // Cell centre in page pixels, mapped back into the box's frame.
                val pageX = (left + x + 0.5f) / SCALE
                val pageY = (top + y + 0.5f) / SCALE
                val local = Rotation.point(pageX, pageY, cx, cy, -angle)
                val inBox = local.x >= box.left && local.x < box.right &&
                    local.y >= box.top && local.y < box.bottom
                inside[cell] = inBox
                luma[cell] = averageLuma(pixels, sourceWidth, sourceHeight, left + x, top + y)
                if (inBox) {
                    insideCount++
                } else {
                    // Just outside the turned box: the balloon's paper, not the
                    // artwork in the corners of the bounding rectangle.
                    val outX = max(box.left - local.x, local.x - box.right)
                    val outY = max(box.top - local.y, local.y - box.bottom)
                    val out = max(outX, outY)
                    if (out > 0f && out <= ringPage) border += luma[cell]
                }
            }
        }
        if (insideCount < 4 || border.size < 8) return INK_NONE
        border.sort()
        val background = border[border.size / 2]

        var ink = BooleanArray(bw * bh)
        var inkCount = 0
        for (cell in inside.indices) {
            if (!inside[cell]) continue
            if (abs(luma[cell] - background) > INK_DELTA) {
                ink[cell] = true
                inkCount++
            }
        }
        var fraction = inkCount.toDouble() / insideCount
        if (fraction > INK_MAX_FRACTION) {
            val retry = inkAgainstPaper(luma, inside, localPaper(luma, bw, bh))
            val retryFraction = share(retry, inside)
            if (retryFraction < fraction) {
                ink = retry
                fraction = retryFraction
            }
        }
        if (fraction < 0.005 || fraction > INK_MAX_FRACTION) return INK_INDISTINCT

        // Dots are noise, strokes are large: keep only big components, as the
        // axis-aligned path does.
        val keep = BooleanArray(ink.size)
        val visited = BooleanArray(ink.size)
        val stack = IntArray(ink.size)
        for (start in ink.indices) {
            if (!ink[start] || visited[start]) continue
            var topStack = 0
            stack[topStack++] = start
            visited[start] = true
            val members = ArrayList<Int>()
            var minX = Int.MAX_VALUE
            var minY = Int.MAX_VALUE
            var maxX = Int.MIN_VALUE
            var maxY = Int.MIN_VALUE
            while (topStack > 0) {
                val cell = stack[--topStack]
                members += cell
                val x = cell % bw
                val y = cell / bw
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny !in 0 until bh) continue
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        if (nx !in 0 until bw) continue
                        val next = ny * bw + nx
                        if (ink[next] && !visited[next]) {
                            visited[next] = true
                            stack[topStack++] = next
                        }
                    }
                }
            }
            val span = maxOf(maxX - minX + 1, maxY - minY + 1)
            if (members.size < MIN_STROKE_CELLS || span < MIN_STROKE_SPAN) continue
            // The same 2.5 rule as the upright path: a long, thin component is a
            // drawn line, not lettering.
            val shorter = minOf(maxX - minX + 1, maxY - minY + 1)
            if (span >= 40 && span * 2 >= shorter * 5) continue
            for (cell in members) keep[cell] = true
        }

        var stamped = false
        for (y in 0 until bh) {
            for (x in 0 until bw) {
                val cell = y * bw + x
                if (!keep[cell]) continue
                bits[(top + y) * width + left + x] = true
                stamped = true
            }
        }
        return if (stamped) INK_STAMPED else INK_NONE
    }

    private fun toMaskBitmap(bits: BooleanArray, width: Int, height: Int): Bitmap {
        // Two half-scale pixels (4 page px) closes the gaps between strokes and
        // covers their anti-aliasing without reaching the balloon line.
        val current = morph(bits, width, height, 3, dilate = true)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val buffer = IntArray(width * height)
        for (index in current.indices) {
            buffer[index] = if (current[index]) Color.WHITE else Color.BLACK
        }
        bitmap.setPixels(buffer, 0, width, 0, 0, width, height)
        return bitmap
    }

    /**
     * Stamps the ink inside one box into [bits]; true when strokes were found.
     * A blank patch of tone lights up all over, so a box whose "ink" covers
     * most of its area is rejected, and only stroke-sized components survive.
     */
    private fun stampBoxInk(
        pixels: IntArray,
        sourceWidth: Int,
        sourceHeight: Int,
        box: Box,
        bits: BooleanArray,
        width: Int,
        height: Int,
        backgroundFromRing: Boolean = false,
    ): Int {
        val left = (box.left * SCALE).roundToInt().coerceIn(0, width - 1)
        val top = (box.top * SCALE).roundToInt().coerceIn(0, height - 1)
        val right = (box.right * SCALE).roundToInt().coerceIn(left + 1, width)
        val bottom = (box.bottom * SCALE).roundToInt().coerceIn(top + 1, height)
        val boxWidth = right - left
        val boxHeight = bottom - top
        if (boxWidth < 4 || boxHeight < 4) return INK_NONE

        val luma = IntArray(boxWidth * boxHeight) { index ->
            val x = left + index % boxWidth
            val y = top + index / boxWidth
            averageLuma(pixels, sourceWidth, sourceHeight, x, y)
        }

        // Background: normally the median of the box border. A detected box
        // hugs its lettering, so its border is ink and the test would invert;
        // for those the ring just outside the box is used instead (the white
        // inside the balloon).
        val border = ArrayList<Int>((boxWidth + boxHeight) * 2)
        if (backgroundFromRing) {
            val margin = 3
            for (y in (top - margin) until (bottom + margin)) {
                for (x in (left - margin) until (right + margin)) {
                    val inside = x >= left && x < right && y >= top && y < bottom
                    if (inside) continue
                    if (x !in 0 until width || y !in 0 until height) continue
                    border += averageLuma(pixels, sourceWidth, sourceHeight, x, y)
                }
            }
        } else {
            for (x in 0 until boxWidth) {
                border += luma[x]
                border += luma[(boxHeight - 1) * boxWidth + x]
            }
            for (y in 0 until boxHeight) {
                border += luma[y * boxWidth]
                border += luma[y * boxWidth + boxWidth - 1]
            }
        }
        if (border.size < 8) return INK_NONE
        border.sort()
        val background = border[border.size / 2]

        var ink = inkAgainst(luma, null, background)
        var fraction = share(ink, null)
        var how = "border"
        // One background cannot serve a box whose lettering straddles two of
        // them: 18.jpg's inset label sits on screentone at the top and plain
        // paper below, so the median ring value lands between the two and flags
        // the paper as ink too (70.9 %). The second attempt reads the paper per
        // cell — the brightest luma in a window wider than a stroke — and keeps
        // what is darker than that, which is the lettering on either ground.
        if (fraction > INK_MAX_FRACTION) {
            val retry = inkAgainstPaper(luma, null, localPaper(luma, boxWidth, boxHeight))
            val retryFraction = share(retry, null)
            PipelineLog.line(
                "text mask: box ${box.left.toInt()},${box.top.toInt()} " +
                    "one background gives " + "%.1f".format(fraction * 100) +
                    "%, the paper " + "%.1f".format(retryFraction * 100) + "%",
            )
            if (retryFraction < fraction) {
                ink = retry
                fraction = retryFraction
                how = "local paper"
            }
        }
        // A blank patch of tone lights up all over, so an ink fraction that high
        // is not lettering; see INK_MAX_FRACTION for why the limit is 0.7.
        if (fraction < 0.005 || fraction > INK_MAX_FRACTION) {
            PipelineLog.line(
                "text mask: box ${box.left.toInt()},${box.top.toInt()} " +
                    "rejected (ink " + "%.1f".format(fraction * 100) + "%)",
            )
            return INK_INDISTINCT
        }
        if (how != "border") {
            PipelineLog.line(
                "text mask: box ${box.left.toInt()},${box.top.toInt()} " +
                    "ink " + "%.1f".format(fraction * 100) + "% from the " + how,
            )
        }

        // Dots are noise, strokes are large: keep only big components.
        val keep = BooleanArray(ink.size)
        val visited = BooleanArray(ink.size)
        val stack = IntArray(ink.size)
        for (start in ink.indices) {
            if (!ink[start] || visited[start]) continue
            var top = 0
            stack[top++] = start
            visited[start] = true
            val members = ArrayList<Int>()
            var minX = Int.MAX_VALUE
            var minY = Int.MAX_VALUE
            var maxX = Int.MIN_VALUE
            var maxY = Int.MIN_VALUE
            while (top > 0) {
                val index = stack[--top]
                members += index
                val x = index % boxWidth
                val y = index / boxWidth
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny !in 0 until boxHeight) continue
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        if (nx !in 0 until boxWidth) continue
                        val next = ny * boxWidth + nx
                        if (ink[next] && !visited[next]) {
                            visited[next] = true
                            stack[top++] = next
                        }
                    }
                }
            }
            val size = members.size
            val span = maxOf(maxX - minX + 1, maxY - minY + 1)
            if (size < MIN_STROKE_CELLS || span < MIN_STROKE_SPAN) continue
            // **A long component is not a line.** This used to drop any
            // component whose span was 2.5 times its short side and at least 40
            // cells, on the theory that only an arrow shaft or a panel rule is
            // that shape. A column of vertical lettering is exactly that shape
            // once the 3×3 average merges its glyphs: on 11.jpg it dropped two
            // whole columns of a balloon (13x51 and 14x64 cells) and a run of
            // hand lettering (85x13), so that page came out half erased no
            // matter which inpainter ran. Drawn lines are already kept out at
            // page resolution by `withoutThinLines`, which is the filter that
            // knows what a line looks like (long along one axis, 3-4 px
            // across). What this one did was throw away text.
            for (index in members) keep[index] = true
        }

        var stamped = false
        for (y in 0 until boxHeight) {
            for (x in 0 until boxWidth) {
                if (!keep[y * boxWidth + x]) continue
                bits[(top + y) * width + left + x] = true
                stamped = true
            }
        }
        if (!stamped) {
            PipelineLog.line(
                "text mask: box ${box.left.toInt()},${box.top.toInt()} " +
                    "kept no stroke (ink " + "%.1f".format(fraction * 100) + "%)",
            )
        }
        return if (stamped) INK_STAMPED else INK_NONE
    }

    /**
     * Ink for a whole box from one background value: anything far enough from
     * it either way, so white lettering on dark artwork is ink too.
     */
    private fun inkAgainst(luma: IntArray, inside: BooleanArray?, background: Int): BooleanArray {
        val ink = BooleanArray(luma.size)
        for (index in luma.indices) {
            if (inside != null && !inside[index]) continue
            if (abs(luma[index] - background) > INK_DELTA) ink[index] = true
        }
        return ink
    }

    /**
     * Ink for a whole box from a per-cell paper estimate: what is darker than
     * the paper around it. Used when a single background cannot separate the
     * lettering, which is what a box straddling screentone and plain paper
     * looks like — the screentone is ink to a paper value and the paper is ink
     * to a tone value, so no one value leaves only the glyphs.
     */
    private fun inkAgainstPaper(luma: IntArray, inside: BooleanArray?, paper: IntArray): BooleanArray {
        val ink = BooleanArray(luma.size)
        for (index in luma.indices) {
            if (inside != null && !inside[index]) continue
            if (paper[index] - luma[index] > INK_DELTA) ink[index] = true
        }
        return ink
    }

    /** The share of [inside] (the whole array when null) that [ink] lights up. */
    private fun share(ink: BooleanArray, inside: BooleanArray?): Double {
        var total = 0
        var hit = 0
        for (index in ink.indices) {
            if (inside != null && !inside[index]) continue
            total++
            if (ink[index]) hit++
        }
        return if (total == 0) 0.0 else hit.toDouble() / total
    }

    /**
     * The brightest luma within [INK_WINDOW] cells of each cell: the paper under
     * a glyph, found by looking further than a stroke is thick. A separable max
     * pass, so a page-sized box costs two sweeps rather than a window product.
     */
    private fun localPaper(luma: IntArray, width: Int, height: Int): IntArray {
        val horizontal = IntArray(luma.size)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                var best = 0
                val from = (x - INK_WINDOW).coerceAtLeast(0)
                val to = (x + INK_WINDOW).coerceAtMost(width - 1)
                for (nx in from..to) {
                    val value = luma[row + nx]
                    if (value > best) best = value
                }
                horizontal[row + x] = best
            }
        }
        val paper = IntArray(luma.size)
        for (y in 0 until height) {
            val from = (y - INK_WINDOW).coerceAtLeast(0)
            val to = (y + INK_WINDOW).coerceAtMost(height - 1)
            for (x in 0 until width) {
                var best = 0
                for (ny in from..to) {
                    val value = horizontal[ny * width + x]
                    if (value > best) best = value
                }
                paper[y * width + x] = best
            }
        }
        return paper
    }

    /** Stamps a box's whole rectangle into the mask, inset by one half-scale cell. */
    private fun stampBoxRect(bits: BooleanArray, width: Int, height: Int, box: Box) {
        val left = (box.left * SCALE).toInt().coerceIn(0, width - 1)
        val top = (box.top * SCALE).toInt().coerceIn(0, height - 1)
        val right = (box.right * SCALE).toInt().coerceIn(left + 1, width)
        val bottom = (box.bottom * SCALE).toInt().coerceIn(top + 1, height)
        for (y in (top + 1) until (bottom - 1)) {
            val row = y * width
            for (x in (left + 1) until (right - 1)) bits[row + x] = true
        }
    }

    /** 3x3 average luma at a half-scale cell, from the full-resolution page. */
    private fun averageLuma(pixels: IntArray, width: Int, height: Int, x: Int, y: Int): Int {
        val cx = ((x + 0.5f) / SCALE).toInt().coerceIn(0, width - 1)
        val cy = ((y + 0.5f) / SCALE).toInt().coerceIn(0, height - 1)
        var sum = 0
        for (dy in -1..1) {
            val py = (cy + dy).coerceIn(0, height - 1)
            for (dx in -1..1) {
                val px = (cx + dx).coerceIn(0, width - 1)
                val color = pixels[py * width + px]
                sum += (Color.red(color) * 54 + Color.green(color) * 183 + Color.blue(color) * 19) shr 8
            }
        }
        return sum / 9
    }

    /** Separable square morphology; fast enough for a half-scale page. */
    private fun morph(
        source: BooleanArray,
        width: Int,
        height: Int,
        radius: Int,
        dilate: Boolean,
    ): BooleanArray {
        val horizontal = BooleanArray(source.size)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                var value = !dilate
                var offset = x - radius
                while (offset <= x + radius) {
                    val ix = offset.coerceIn(0, width - 1)
                    val hit = source[row + ix]
                    if (dilate && hit) {
                        value = true
                        break
                    }
                    if (!dilate && !hit) {
                        value = false
                        break
                    }
                    offset++
                }
                horizontal[row + x] = value
            }
        }
        val vertical = BooleanArray(source.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var value = !dilate
                var offset = y - radius
                while (offset <= y + radius) {
                    val iy = offset.coerceIn(0, height - 1)
                    val hit = horizontal[iy * width + x]
                    if (dilate && hit) {
                        value = true
                        break
                    }
                    if (!dilate && !hit) {
                        value = false
                        break
                    }
                    offset++
                }
                vertical[y * width + x] = value
            }
        }
        return vertical
    }
}

/**
 * Samples the lettering colour and background of a text region so the
 * translation is drawn in the same ink as the original, like koharu's
 * typography inference (simplified: dominant fill cluster vs. border median).
 */
object TypographySampler {

    fun sample(source: Bitmap, box: Box): Typography {
        val left = box.left.toInt().coerceIn(0, source.width - 1)
        val top = box.top.toInt().coerceIn(0, source.height - 1)
        val right = box.right.toInt().coerceIn(left + 1, source.width)
        val bottom = box.bottom.toInt().coerceIn(top + 1, source.height)
        val width = right - left
        val height = bottom - top
        if (width <= 0 || height <= 0) return Typography()

        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, left, top, width, height)

        // Background: median of the border band.
        val border = ArrayList<Int>(width * 4 + height * 4)
        for (x in 0 until width) {
            border += pixels[x]
            border += pixels[(height - 1) * width + x]
        }
        for (y in 0 until height) {
            border += pixels[y * width]
            border += pixels[y * width + width - 1]
        }
        val background = medianColor(border)

        // Fill: the most common colour that is far enough from the background.
        val buckets = HashMap<Int, Int>()
        for (color in pixels) {
            if (distance(color, background) < 96 * 96) continue
            val key = (Color.red(color) shr 3 shl 10) or (Color.green(color) shr 3 shl 5) or (Color.blue(color) shr 3)
            buckets[key] = (buckets[key] ?: 0) + 1
        }
        val dominant = buckets.maxByOrNull { it.value }?.key
        val fill = if (dominant != null) {
            val red = ((dominant shr 10) and 31) shl 3
            val green = ((dominant shr 5) and 31) shl 3
            val blue = (dominant and 31) shl 3
            Color.rgb(red, green, blue)
        } else {
            // No contrasting cluster: use the extreme that is furthest from the
            // background, so white lettering on black still reads as white.
            if (luminance(background) > 128 * 256) Color.BLACK else Color.WHITE
        }

        val ink = snap(fill)
        return Typography(
            color = 0xFF000000L or (ink.toLong() and 0xFFFFFFL),
            strokeColor = 0xFFFFFFFF,
            strokeWidth = 0f,
            alignment = lemon.mtl.model.Align.CENTER,
            writingMode = WritingMode.AUTO,
            autoFit = true,
        )
    }

    private fun snap(color: Int): Int {
        val value = luminance(color)
        return when {
            value <= 64 * 256 -> Color.BLACK
            value >= 191 * 256 -> Color.WHITE
            else -> color
        }
    }

    private fun luminance(color: Int): Int =
        54 * Color.red(color) + 183 * Color.green(color) + 19 * Color.blue(color)

    private fun distance(a: Int, b: Int): Int {
        val dr = Color.red(a) - Color.red(b)
        val dg = Color.green(a) - Color.green(b)
        val db = Color.blue(a) - Color.blue(b)
        return dr * dr + dg * dg + db * db
    }

    private fun medianColor(colors: List<Int>): Int {
        if (colors.isEmpty()) return Color.WHITE
        val reds = IntArray(colors.size) { Color.red(colors[it]) }.also { it.sort() }
        val greens = IntArray(colors.size) { Color.green(colors[it]) }.also { it.sort() }
        val blues = IntArray(colors.size) { Color.blue(colors[it]) }.also { it.sort() }
        val middle = colors.size / 2
        return Color.rgb(reds[middle], greens[middle], blues[middle])
    }
}
