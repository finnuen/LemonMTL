package lemon.mtl.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import java.io.File
import org.tensorflow.lite.Interpreter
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
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Koharu's layout model: RF-DETR Seg 2XL, exported at 528x528.
 *
 * The desktop checkpoint runs at 1152 and sees a whole page at roughly native
 * size. The exported TFLite graph is fixed at 528, which squashes a phone-sized
 * page to under half resolution and loses small text. To get that back the page
 * is also run in overlapping tiles: a 2x3 grid on a portrait page lifts the
 * effective scale from 0.47/0.33 to about 0.85/0.9, close to the desktop, and
 * the text boxes from every pass are merged.
 *
 * Bubbles and panels are taken from the whole-page pass only, so a bubble that
 * crosses a tile seam stays one region.
 */
class TfliteDetector(
    private val context: Context,
    private val model: File,
    private val textThreshold: Float,
    private val bubbleThreshold: Float,
    private val panelThreshold: Float,
    private val threads: Int,
    private val allowGpu: Boolean,
) : Detector {

    /** A crop of the page that is resized to the model input. */
    private data class Pass(val left: Int, val top: Int, val width: Int, val height: Int) {
        val isFull: Boolean get() = left == 0 && top == 0
    }

    private data class Hit(
        val label: Int,
        val score: Float,
        val box: Box,
        val mask: FloatArray?,
        val pass: Pass,
    )

    private var interpreter: Interpreter? = null
    private var delegate: org.tensorflow.lite.gpu.GpuDelegate? = null
    private var inputBuffer: ByteBuffer? = null

    private var boxesOut = Array(1) { Array(QUERIES) { FloatArray(4) } }
    private var logitsOut = Array(1) { Array(QUERIES) { FloatArray(CLASSES) } }
    private var masksOut = Array(1) { Array(MASK_SIDE) { Array(MASK_SIDE) { FloatArray(QUERIES) } } }

    private fun engine(): Interpreter {
        interpreter?.let { return it }
        val opened = ModelLoader.open(context, model, threads, allowGpu, "layout_detection")
        inputBuffer = ByteBuffer.allocateDirect(1 * SIZE * SIZE * 3 * 4).order(ByteOrder.nativeOrder())
        boxesOut = Array(1) { Array(QUERIES) { FloatArray(4) } }
        logitsOut = Array(1) { Array(QUERIES) { FloatArray(CLASSES) } }
        masksOut = Array(1) { Array(MASK_SIDE) { Array(MASK_SIDE) { FloatArray(QUERIES) } } }
        interpreter = opened.interpreter
        delegate = opened.delegate
        return opened.interpreter
    }

    override fun detect(source: Bitmap): Detection {
        val started = System.currentTimeMillis()
        engine()
        val passes = passesFor(source)
        val hits = ArrayList<Hit>(passes.size * 24)
        val passTimings = StringBuilder()
        for (pass in passes) {
            val passStarted = System.currentTimeMillis()
            hits += runPass(source, pass)
            passTimings.append(pass.width).append('x').append(pass.height)
                .append(':').append(System.currentTimeMillis() - passStarted).append(' ')
        }

        // Text: every pass contributes, and a box found partially by one pass
        // and fully by another is merged into the union. Bubbles are taken from
        // every pass too: a small balloon the whole-page pass misses is still
        // caught by the tile that saw it at full scale. Panels and
        // onomatopoeia stay with the whole-page pass.
        val fullHits = hits.filter { it.pass.isFull }
        val texts = mergeText(hits.filter { it.label == CLASS_TEXT })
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
            val direction = if (box.height >= box.width * 1.15f) WritingMode.VERTICAL else WritingMode.HORIZONTAL
            layers += TextLayer(
                id = newId("tx"),
                regionId = region.id,
                box = box,
                typography = TypographySampler.sample(source, box),
                role = TextRole.DIALOGUE,
                direction = direction,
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
                it.label == CLASS_TEXT && it.mask != null && (!tiled || !it.pass.isFull)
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
        )
        val maskMillis = System.currentTimeMillis() - maskStarted
        val millis = System.currentTimeMillis() - started
        PipelineLog.line(
            "layout passes=${passes.size} [$passTimings] text=${layers.size} " +
                "bubbles=${bubbleRegions.size} panels=${panels.size} ono=${onomatopoeia.size} " +
                "mask=${maskMillis}ms total=${millis}ms",
        )
        return Detection(
            regions = regions,
            texts = linked,
            mask = mask,
            maskScale = TextMask.SCALE,
            millis = millis,
        )
    }

    // ---- passes ------------------------------------------------------------

    private fun passesFor(source: Bitmap): List<Pass> {
        val width = source.width
        val height = source.height
        val full = Pass(0, 0, width, height)
        if (max(width, height) < TILE_TRIGGER) return listOf(full)

        var columns = (width / TARGET_TILE).let { if (it * TARGET_TILE < width) it + 1 else it }
            .coerceIn(1, 3)
        var rows = (height / TARGET_TILE).let { if (it * TARGET_TILE < height) it + 1 else it }
            .coerceIn(1, 3)
        while (columns * rows > MAX_TILES) {
            if (rows > columns) rows-- else columns--
        }
        if (columns * rows <= 1) return listOf(full)

        val overlapX = width / 10
        val overlapY = height / 10
        val tileWidth = min(width, width / columns + overlapX)
        val tileHeight = min(height, height / rows + overlapY)
        val xs = (0 until columns).map { index ->
            if (index == columns - 1) width - tileWidth else index * (width - tileWidth) / (columns - 1)
        }.distinct()
        val ys = (0 until rows).map { index ->
            if (index == rows - 1) height - tileHeight else index * (height - tileHeight) / (rows - 1)
        }.distinct()
        val passes = ArrayList<Pass>()
        passes += full
        for (y in ys) for (x in xs) passes += Pass(x, y, tileWidth, tileHeight)
        return passes
    }

    private fun runPass(source: Bitmap, pass: Pass): List<Hit> {
        val crop = if (pass.isFull && pass.width == source.width && pass.height == source.height) {
            source
        } else {
            Bitmap.createBitmap(source, pass.left, pass.top, pass.width, pass.height)
        }
        val scaled = Bitmap.createScaledBitmap(crop, SIZE, SIZE, true)
        if (crop !== source && crop !== scaled) crop.recycle()
        val pixels = IntArray(SIZE * SIZE)
        scaled.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        if (scaled !== source) scaled.recycle()

        val buffer = inputBuffer!!.also { it.rewind() }
        for (index in 0 until SIZE * SIZE) {
            val color = pixels[index]
            buffer.putFloat(((Color.red(color) / 255f) - 0.485f) / 0.229f)
            buffer.putFloat(((Color.green(color) / 255f) - 0.456f) / 0.224f)
            buffer.putFloat(((Color.blue(color) / 255f) - 0.406f) / 0.225f)
        }
        buffer.rewind()

        engine().runForMultipleInputsOutputs(
            arrayOf<Any>(buffer),
            hashMapOf<Int, Any>(0 to boxesOut, 1 to logitsOut, 2 to masksOut),
        )
        // The first inference completed; the GPU delegate did not crash the
        // process. Safe on CPU too (the pending flag is simply absent).
        Hardware.runOk("layout_detection")

        // Desktop takes the best 160 of the 300x5 query/class pairs first, then
        // applies the per-class threshold. Doing it in that order keeps a weak
        // text query from being crowded out by background/panel scores.
        val scores = FloatArray(QUERIES * CLASSES)
        for (query in 0 until QUERIES) {
            for (label in 0 until CLASSES) {
                scores[query * CLASSES + label] = sigmoid(logitsOut[0][query][label])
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
            val raw = boxesOut[0][query]
            val box = Box(
                (pass.left + raw[0] * pass.width - raw[2] * pass.width / 2f).coerceIn(0f, source.width.toFloat()),
                (pass.top + raw[1] * pass.height - raw[3] * pass.height / 2f).coerceIn(0f, source.height.toFloat()),
                (pass.left + raw[0] * pass.width + raw[2] * pass.width / 2f).coerceIn(0f, source.width.toFloat()),
                (pass.top + raw[1] * pass.height + raw[3] * pass.height / 2f).coerceIn(0f, source.height.toFloat()),
            )
            if (box.width < 2f || box.height < 2f) continue
            if (label != CLASS_TEXT && !pass.isFull) continue
            val mask = if (label == CLASS_TEXT || label == CLASS_BUBBLE) planeOf(query) else null
            hits += Hit(label, score, box, mask, pass)
        }
        return hits
    }

    private fun planeOf(query: Int): FloatArray {
        val plane = FloatArray(MASK_SIDE * MASK_SIDE)
        for (y in 0 until MASK_SIDE) {
            for (x in 0 until MASK_SIDE) {
                plane[y * MASK_SIDE + x] = masksOut[0][y][x][query]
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
        return merged.sortedWith(compareBy<Hit> { it.box.top }.thenByDescending { it.box.left })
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
    private fun suppress(hits: List<Hit>): List<Hit> {        val accepted = ArrayList<Hit>(hits.size)
        for (hit in hits.sortedByDescending { it.score }) {
            if (accepted.any { it.label == hit.label && Polygons.iou(it.box, hit.box) >= NMS_IOU }) continue
            accepted += hit
            if (accepted.size >= NUM_SELECT) break
        }
        return accepted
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
        // The interpreter must close before the delegate: the other order is a
        // native use-after-free.
        runCatching { interpreter?.close() }
        runCatching { delegate?.close() }
        interpreter = null
        delegate = null
        inputBuffer = null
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

        /** Pages smaller than this are run whole; tiling adds nothing. */
        const val TILE_TRIGGER = 900
        /** A tile aims at this many page pixels per model pixel (528/700 ~ 0.75). */
        const val TARGET_TILE = 700
        /** Six tiles plus the whole page is the ceiling: seven inferences. */
        const val MAX_TILES = 6
    }
}
