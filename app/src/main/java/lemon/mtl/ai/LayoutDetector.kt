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
import lemon.mtl.domain.DEFAULT_UNION_COVERAGE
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
    /** Share of a combined box the smaller pieces must fill for removal. */
    private val combinedBoxCoverage: Float = DEFAULT_UNION_COVERAGE,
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
        val setup = java.util.concurrent.Executors.newFixedThreadPool(
            count,
            Threading.priorityFactory("lemon-detect-open"),
        )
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
        val executor = java.util.concurrent.Executors.newFixedThreadPool(
            pool.size,
            Threading.priorityFactory("lemon-detect-pass"),
        )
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
        )
        val maskMillis = System.currentTimeMillis() - maskStarted
        val millis = System.currentTimeMillis() - started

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
        val unions = unionBoxIndices(merged.map { it.box }, combinedBoxCoverage)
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
