package lemon.mtl.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import lemon.mtl.model.Box
import lemon.mtl.model.ModelLibrary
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
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Koharu's layout model: RF-DETR Seg 2XL, the ONNX export at 1152×1152.
 *
 * The desktop checkpoint runs at 1152 and sees a whole page at roughly native
 * size, so the ONNX graph needs one pass: no tiling, no merge seams. The model
 * also emits 288×288 instance masks instead of the old 132-cell TFLite masks,
 * which makes the inpainting mask follow the lettering more closely.
 *
 * The graph is chosen in Settings → Pipeline (FP16 or FP32); both have the same
 * outputs (`dets`, `labels`, `masks`).
 */
class LayoutDetector(
    private val context: Context,
    private val spec: ModelLibrary.ModelSpec,
    private val textThreshold: Float,
    private val bubbleThreshold: Float,
    private val panelThreshold: Float,
    private val threads: Int,
    private val hardware: Boolean,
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

    private var holder: Hardware.Holder? = null
    private var inputNames: List<String> = emptyList()
    private var outputNames: List<String> = emptyList()
    /** The FP16 RF-DETR graph takes and returns IEEE half tensors. */
    private var half = false

    private fun engine(): Hardware.Holder {
        holder?.let { return it }
        val model = ModelLibrary.file(spec, spec.files.first())
            ?: error("${spec.display} is not downloaded")
        val created = Hardware.Holder(context, model, "layout_detection", threads, hardware)
        holder = created
        // Reading the names once avoids depending on the graph's output order.
        val session = created.session().session
        inputNames = session.inputNames.toList()
        outputNames = session.outputNames.toList()
        half = (session.inputInfo.values.firstOrNull()?.info as? TensorInfo)?.type == OnnxJavaType.FLOAT16
        return created
    }

    override fun detect(source: Bitmap): Detection {
        val started = System.currentTimeMillis()
        val engine = engine()
        val pass = Pass(0, 0, source.width, source.height)
        val inferStarted = System.currentTimeMillis()
        val hits = runModel(source, pass, engine)
        val inferMs = System.currentTimeMillis() - inferStarted

        // One pass at the model's native resolution: no tile merging is needed.
        val fullHits = hits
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
        // The ONNX model emits 288x288 instance masks, so the whole page is one
        // plane set and every text plane contributes; only the lettering is
        // masked, not the balloon interior.
        val planes = hits
            .filter { it.label == CLASS_TEXT && it.mask != null }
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
            "layout onnx=${spec.display} backend=${engine.backend} infer=${inferMs}ms " +
                "text=${layers.size} bubbles=${bubbleRegions.size} panels=${panels.size} " +
                "ono=${onomatopoeia.size} mask=${maskMillis}ms total=${millis}ms",
        )
        return Detection(
            regions = regions,
            texts = linked,
            mask = mask,
            maskScale = TextMask.SCALE,
            millis = millis,
        )
    }

    // ---- inference ---------------------------------------------------------

    /**
     * One forward pass at 1152. Outputs are `dets` [1,300,4] in normalized
     * cx/cy/w/h, `labels` [1,300,5] as logits, and `masks` [1,300,288,288] as
     * logits. Only the planes of the selected queries are copied out of the
     * 100 MB mask tensor, so the post-processing never holds a boxed copy.
     */
    private fun runModel(source: Bitmap, pass: Pass, engine: Hardware.Holder): List<Hit> {
        val scaled = Bitmap.createScaledBitmap(source, SIZE, SIZE, true)
        val pixels = IntArray(SIZE * SIZE)
        scaled.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        if (scaled !== source) scaled.recycle()

        val plane = SIZE * SIZE
        val input = FloatArray(3 * plane)
        for (index in 0 until plane) {
            val color = pixels[index]
            input[index] = ((Color.red(color) / 255f) - 0.485f) / 0.229f
            input[plane + index] = ((Color.green(color) / 255f) - 0.456f) / 0.224f
            input[2 * plane + index] = ((Color.blue(color) / 255f) - 0.406f) / 0.225f
        }

        val env = OrtEnvironment.getEnvironment()
        return engine.run(validate = { hits -> hits.all { it.score.isFinite() } }) { session ->
            val shape = longArrayOf(1, 3, SIZE.toLong(), SIZE.toLong())
            val tensor = if (half) {
                val halves = ShortArray(input.size) { toHalf(input[it]) }
                OnnxTensor.createTensor(
                    env,
                    ShortBuffer.wrap(halves),
                    shape,
                    OnnxJavaType.FLOAT16,
                )
            } else {
                OnnxTensor.createTensor(env, FloatBuffer.wrap(input), shape)
            }
            tensor.use {
                val inputName = session.inputNames.firstOrNull() ?: "input"
                session.run(mapOf(inputName to tensor)).use { output ->
                    val dets = output.get("dets").get() as OnnxTensor
                    val labels = output.get("labels").get() as OnnxTensor
                    val masks = output.get("masks").get() as OnnxTensor

                    val detsAt: (Int) -> Float
                    val labelsAt: (Int) -> Float
                    val masksAt: (Int) -> Float
                    if (half) {
                        val d = dets.shortBuffer
                        val l = labels.shortBuffer
                        val m = masks.shortBuffer
                        detsAt = { fromHalf(d.get(it)) }
                        labelsAt = { fromHalf(l.get(it)) }
                        masksAt = { fromHalf(m.get(it)) }
                    } else {
                        val d = dets.floatBuffer
                        val l = labels.floatBuffer
                        val m = masks.floatBuffer
                        detsAt = { d.get(it) }
                        labelsAt = { l.get(it) }
                        masksAt = { m.get(it) }
                    }

                    val scores = FloatArray(QUERIES * CLASSES)
                    for (index in scores.indices) {
                        scores[index] = sigmoid(labelsAt(index))
                    }
                    // Desktop takes the best 160 query/class pairs first, then
                    // applies the per-class threshold.
                    val ranked = scores.indices.sortedByDescending { scores[it] }.take(NUM_SELECT)
                    val hits = ArrayList<Hit>(ranked.size)
                    for (index in ranked) {
                        val query = index / CLASSES
                        val label = index % CLASSES
                        if (label == CLASS_BACKGROUND) continue
                        val score = scores[index]
                        if (score <= thresholdFor(label)) continue
                        val base = query * 4
                        val cx = detsAt(base)
                        val cy = detsAt(base + 1)
                        val w = detsAt(base + 2)
                        val h = detsAt(base + 3)
                        val box = Box(
                            (pass.left + cx * pass.width - w * pass.width / 2f)
                                .coerceIn(0f, source.width.toFloat()),
                            (pass.top + cy * pass.height - h * pass.height / 2f)
                                .coerceIn(0f, source.height.toFloat()),
                            (pass.left + cx * pass.width + w * pass.width / 2f)
                                .coerceIn(0f, source.width.toFloat()),
                            (pass.top + cy * pass.height + h * pass.height / 2f)
                                .coerceIn(0f, source.height.toFloat()),
                        )
                        if (box.width < 2f || box.height < 2f) continue
                        val mask = if (label == CLASS_TEXT || label == CLASS_BUBBLE) {
                            val offset = query * MASK_SIDE * MASK_SIDE
                            FloatArray(MASK_SIDE * MASK_SIDE) { masksAt(offset + it) }
                        } else {
                            null
                        }
                        hits += Hit(label, score, box, mask, pass)
                    }
                    hits
                }
            }
        }
    }

    /** IEEE half, enough for normalized pixels and logits. */
    private fun toHalf(value: Float): Short {
        val bits = java.lang.Float.floatToIntBits(value)
        val sign = (bits ushr 16) and 0x8000
        val exponent = ((bits ushr 23) and 0xFF) - 127 + 15
        val mantissa = bits and 0x7FFFFF
        return when {
            exponent <= 0 -> sign.toShort()
            exponent >= 31 -> (sign or 0x7C00).toShort()
            else -> (sign or (exponent shl 10) or (mantissa ushr 13)).toShort()
        }
    }

    private fun fromHalf(value: Short): Float {
        val bits = value.toInt() and 0xFFFF
        val sign = (bits and 0x8000) shl 16
        val exponent = (bits ushr 10) and 0x1F
        val mantissa = bits and 0x3FF
        val out = when {
            exponent == 0 -> sign
            exponent == 31 -> sign or 0x7F800000 or (mantissa shl 13)
            else -> sign or ((exponent - 15 + 127) shl 23) or (mantissa shl 13)
        }
        return java.lang.Float.intBitsToFloat(out)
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
        holder?.close()
        holder = null
    }

    private companion object {
        const val SIZE = 1152
        const val QUERIES = 300
        const val CLASSES = 5
        const val MASK_SIDE = 288
        const val NUM_SELECT = 160

        const val CLASS_TEXT = 0
        const val CLASS_ONO = 1
        const val CLASS_BUBBLE = 2
        const val CLASS_PANEL = 3
        const val CLASS_BACKGROUND = 4

        /** Desktop's threshold for onomatopoeia; the app does not expose it. */
        const val ONOMATOPOEIA_THRESHOLD = 0.2f
        const val NMS_IOU = 0.5f
    }
}

/** Builds the page-sized text mask that inpainting consumes. */
object TextMask {
    const val SCALE = 0.5f

    /** Ink is a cell whose 3x3 average luma is this far from the box background. */
    private const val INK_DELTA = 26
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
    ): Bitmap? {
        if (planes.isEmpty()) return null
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
            // Balloon lettering is masked as strokes, not as the instance
            // block: the white inside the balloon has to stay as context, or
            // LaMa fills the hole with the hatching around it. Text outside a
            // balloon keeps the instance block as well as the ink, because a
            // mask that stops at the strokes leaves the anti-aliased fragments
            // behind on a white margin.
            if (source != null && pagePixels != null) {
                val inked = stampBoxInk(
                    pagePixels,
                    source.width,
                    source.height,
                    plane.box,
                    bits,
                    width,
                    height,
                    backgroundFromRing = true,
                )
                if (inked && bubbleIndex != null) {
                    stamped = true
                    continue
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
        if (!stamped) return null

        // A light close only. The desktop can dilate its glyph-tight masks by
        // ~9 px because the balloon line is still far away; these instance
        // masks are block-shaped at 132 cells, so a 10 px dilation ran over the
        // balloon outline and the fill erased it. Four page pixels closes the
        // gaps between strokes and stops short of the line.
        var current = bits
        current = morph(current, width, height, 3, dilate = true)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height)
        for (index in current.indices) {
            pixels[index] = if (current[index]) Color.WHITE else Color.BLACK
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return bitmap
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
    fun ink(source: Bitmap, boxes: List<Box>): Bitmap? {
        if (boxes.isEmpty()) return null
        val width = (source.width * SCALE).roundToInt().coerceAtLeast(1)
        val height = (source.height * SCALE).roundToInt().coerceAtLeast(1)
        val pixels = IntArray(source.width * source.height)
        source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        val bits = BooleanArray(width * height)
        var found = false
        for (box in boxes) {
            if (stampBoxInk(pixels, source.width, source.height, box, bits, width, height)) found = true
        }
        if (!found) return null
        return toMaskBitmap(bits, width, height)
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
    ): Boolean {
        val left = (box.left * SCALE).roundToInt().coerceIn(0, width - 1)
        val top = (box.top * SCALE).roundToInt().coerceIn(0, height - 1)
        val right = (box.right * SCALE).roundToInt().coerceIn(left + 1, width)
        val bottom = (box.bottom * SCALE).roundToInt().coerceIn(top + 1, height)
        val boxWidth = right - left
        val boxHeight = bottom - top
        if (boxWidth < 4 || boxHeight < 4) return false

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
        if (border.size < 8) return false
        border.sort()
        val background = border[border.size / 2]

        val ink = BooleanArray(boxWidth * boxHeight)
        var inkCount = 0
        for (index in luma.indices) {
            if (kotlin.math.abs(luma[index] - background) > INK_DELTA) {
                ink[index] = true
                inkCount++
            }
        }
        val fraction = inkCount.toDouble() / (boxWidth * boxHeight)
        // A blank patch of tone lights up all over; real lettering is a small
        // part of its box.
        if (fraction < 0.005 || fraction > 0.5) return false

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
        return stamped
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
