package lemon.mtl.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import lemon.mtl.model.Box
import lemon.mtl.model.Pt
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * LaMa inpainting through ONNX Runtime.
 *
 * The bundled model is `lama_512_int8.onnx`, a fixed 512x512 export of the same
 * LaMa network the desktop runs at native crop sizes. The previous TFLite export
 * was locked to 128x128, which is why any fill that was not a flat balloon came
 * out as a white smear: a 300 px balloon was reconstructed from 128 px of
 * detail. At 512 the network continues screentone and gradients.
 *
 * The mask is the text lettering itself (the detector's instance masks, or the
 * ink inside a user-drawn box), not the text boxes. Flat balloons and boxes on
 * a plain background are filled from that background without the model — the
 * "smart flat-fill" setting — and only what is left goes through LaMa. Each
 * connected region is cropped square and fed at one model pixel per page pixel
 * where it fits; only masked pixels are written back.
 */
class InpaintEngine(
    private val context: Context,
    private val threads: Int,
    private val smartFlatFill: Boolean,
) {

    private var environment: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var inputName: String = "input"

    /** The export is fixed at 512x512. */
    private val tile = 512

    private fun engine(): OrtSession {
        session?.let { return it }
        val model = modelFile()
        val env = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(threads.coerceAtLeast(1))
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        val started = System.currentTimeMillis()
        val opened = env.createSession(model.absolutePath, options)
        environment = env
        session = opened
        inputName = opened.inputNames.firstOrNull() ?: "input"
        PipelineLog.line(
            "inpaint: onnx ${model.length() / (1024 * 1024)}MB ready in " +
                "${System.currentTimeMillis() - started}ms, input=$inputName",
        )
        return opened
    }

    /**
     * ORT loads from a path, so the asset is copied once into filesDir. The
     * length check makes an updated asset replace the cached copy.
     */
    private fun modelFile(): File {
        val target = File(context.filesDir, "models/$MODEL_NAME")
        val expected = runCatching {
            context.assets.openFd("models/$MODEL_NAME").use { it.declaredLength }
        }.getOrNull() ?: -1L
        if (target.exists() && expected > 0 && target.length() == expected) return target
        target.parentFile?.mkdirs()
        context.assets.open("models/$MODEL_NAME").use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }

    data class Request(
        val source: Bitmap,
        val mask: Bitmap?,
        val maskScale: Float,
        val boxes: List<Box> = emptyList(),
        val bubbles: List<List<Pt>> = emptyList(),
    )

    suspend fun inpaint(request: Request, onProgress: (Float) -> Unit = {}): Bitmap =
        withContext(Dispatchers.Default) {
            val started = System.currentTimeMillis()
            val engine = engine()
            val width = request.source.width
            val height = request.source.height
            val sourcePixels = IntArray(width * height)
            request.source.getPixels(sourcePixels, 0, width, 0, 0, width, height)

            val maskPixels = maskPixels(request)
            val maskWidth = request.mask?.width ?: (width * request.maskScale).toInt().coerceAtLeast(1)
            val maskHeight = request.mask?.height ?: (height * request.maskScale).toInt().coerceAtLeast(1)
            val scaleX = maskWidth.toFloat() / width
            val scaleY = maskHeight.toFloat() / height
            val maskBits = BooleanArray(width * height)
            for (y in 0 until height) {
                val my = (y * scaleY).toInt().coerceIn(0, maskHeight - 1)
                for (x in 0 until width) {
                    val mx = (x * scaleX).toInt().coerceIn(0, maskWidth - 1)
                    maskBits[y * width + x] = Color.red(maskPixels[my * maskWidth + mx]) >= 127
                }
            }
            if (request.mask == null) {
                // Manual removal without a stored mask: paint the boxes directly.
                for (box in request.boxes) paintBox(maskBits, width, height, box, padding = 0)
            }

            val overlay = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val overlayPixels = IntArray(width * height)

            if (smartFlatFill) {
                fillUniformBubbles(
                    sourcePixels,
                    maskBits,
                    width,
                    height,
                    request.bubbles,
                    request.boxes,
                    overlayPixels,
                )
                // A box sitting on a flat background is filled with that
                // background outright. This is what keeps narration on a white
                // margin clean even when the lettering mask misses a fragment:
                // no model, no residue, and LaMa never runs on it.
                fillFlatBoxes(sourcePixels, maskBits, width, height, request.boxes, overlayPixels)
            }

            // The mask is lettering, so a bare connected-component pass would
            // cut it into single glyphs and run LaMa once per glyph. The text
            // boxes group the glyphs into the regions a reader sees, and the
            // union keeps every masked pixel inside some region. A box the
            // smart fill already cleared has no mask left, so it contributes no
            // region and LaMa is never invoked for it.
            val regionBits = BooleanArray(maskBits.size)
            for (box in request.boxes) {
                if (hasMask(maskBits, width, height, box, FLAT_BOX_PAD)) {
                    paintBox(regionBits, width, height, box, padding = 2)
                }
            }
            for (index in maskBits.indices) if (maskBits[index]) regionBits[index] = true

            val regions = components(regionBits, width, height)
            var specks = 0
            val forModel = ArrayList<Component>(regions.size)
            for (region in regions) {
                // A handful of missed pixels is not worth a 512x512 inference:
                // a local background fill removes them and the model is kept for
                // lettering that actually has something to reconstruct.
                if (region.count <= SPECK_PIXELS &&
                    fillSpeck(sourcePixels, maskBits, width, height, region, overlayPixels)
                ) {
                    specks++
                } else {
                    forModel += region
                }
            }
            if (specks > 0) PipelineLog.line("inpaint: $specks speck(s) filled locally")
            if (forModel.isEmpty()) {
                // The smart fill's pixels live in overlayPixels; returning a
                // fresh bitmap here would throw them away.
                overlay.setPixels(overlayPixels, 0, width, 0, 0, width, height)
                PipelineLog.line("inpaint: nothing left for LaMa")
                onProgress(1f)
                return@withContext overlay
            }
            PipelineLog.line("inpaint: ${forModel.size} region(s) left for LaMa")

            var done = 0
            val total = forModel.size
            for (region in forModel) {
                val coreWidth = region.right - region.left
                val coreHeight = region.bottom - region.top
                PipelineLog.line(
                    "inpaint: region ${done + 1}/$total ${coreWidth}x$coreHeight at " +
                        "${region.left},${region.top} (${region.count} px)",
                )
                // A square crop at one pixel per model pixel keeps the artwork
                // around the lettering intact; a region bigger than the model
                // is the only case that has to be scaled.
                val side = max(tile, max(coreWidth, coreHeight))
                val left = ((region.left + region.right) / 2) - side / 2
                val top = ((region.top + region.bottom) / 2) - side / 2

                val filled = runTile(engine, sourcePixels, maskBits, width, height, left, top, side)
                for (y in region.top until region.bottom) {
                    for (x in region.left until region.right) {
                        val index = y * width + x
                        if (!maskBits[index]) continue
                        val tx = ((x - left) * tile / side).coerceIn(0, tile - 1)
                        val ty = ((y - top) * tile / side).coerceIn(0, tile - 1)
                        overlayPixels[index] = filled[ty * tile + tx] or (0xFF shl 24)
                    }
                }
                done++
                onProgress(done.toFloat() / total)
            }

            overlay.setPixels(overlayPixels, 0, width, 0, 0, width, height)
            PipelineLog.line(
                "inpaint ${width}x$height regions=$total tile=$tile in " +
                    "${System.currentTimeMillis() - started}ms",
            )
            onProgress(1f)
            overlay
        }

    private fun paintBox(bits: BooleanArray, width: Int, height: Int, box: Box, padding: Int) {
        val left = (box.left.toInt() - padding).coerceIn(0, width - 1)
        val top = (box.top.toInt() - padding).coerceIn(0, height - 1)
        val right = (box.right.toInt() + padding).coerceIn(left + 1, width)
        val bottom = (box.bottom.toInt() + padding).coerceIn(top + 1, height)
        for (y in top until bottom) {
            val row = y * width
            for (x in left until right) bits[row + x] = true
        }
    }

    private fun maskPixels(request: Request): IntArray {
        val mask = request.mask
        if (mask != null) {
            val pixels = IntArray(mask.width * mask.height)
            mask.getPixels(pixels, 0, mask.width, 0, 0, mask.width, mask.height)
            return pixels
        }
        val width = (request.source.width * request.maskScale).toInt().coerceAtLeast(1)
        val height = (request.source.height * request.maskScale).toInt().coerceAtLeast(1)
        return IntArray(width * height) { Color.BLACK }
    }

    /**
     * Runs the model on a square page-space crop of [side] pixels and returns
     * the tile-sized result. Sampling outside the page repeats the edge pixel,
     * the same way the desktop pads its crops; masked pixels are zeroed in the
     * image channels, as the ONNX export expects.
     */
    private fun runTile(
        engine: OrtSession,
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        side: Int,
    ): IntArray {
        val plane = tile * tile
        val input = FloatArray(4 * plane)
        for (ty in 0 until tile) {
            val sy = (top + ty.toFloat() * side / tile).toInt().coerceIn(0, height - 1)
            for (tx in 0 until tile) {
                val sx = (left + tx.toFloat() * side / tile).toInt().coerceIn(0, width - 1)
                val index = ty * tile + tx
                val masked = maskBits[sy * width + sx]
                if (masked) {
                    input[index] = 0f
                    input[plane + index] = 0f
                    input[2 * plane + index] = 0f
                    input[3 * plane + index] = 1f
                } else {
                    val color = sourcePixels[sy * width + sx]
                    input[index] = Color.red(color) / 255f
                    input[plane + index] = Color.green(color) / 255f
                    input[2 * plane + index] = Color.blue(color) / 255f
                    input[3 * plane + index] = 0f
                }
            }
        }

        val env = environment ?: OrtEnvironment.getEnvironment()
        val result = IntArray(plane)
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 4, tile.toLong(), tile.toLong()))
            .use { tensor ->
                engine.run(mapOf(inputName to tensor)).use { output ->
                    @Suppress("UNCHECKED_CAST")
                    val values = output[0].value as Array<Array<Array<FloatArray>>>
                    val red = values[0][0]
                    val green = values[0][1]
                    val blue = values[0][2]
                    for (y in 0 until tile) {
                        val row = y * tile
                        for (x in 0 until tile) {
                            val r = (red[y][x].coerceIn(0f, 1f) * 255f).toInt()
                            val g = (green[y][x].coerceIn(0f, 1f) * 255f).toInt()
                            val b = (blue[y][x].coerceIn(0f, 1f) * 255f).toInt()
                            result[row + x] = Color.rgb(r, g, b)
                        }
                    }
                }
            }
        return result
    }

    /**
     * Uniform balloon interiors need no inference.
     *
     * The test is robust rather than a plain standard deviation: the mask often
     * misses the odd stroke, so the sample contains a little lettering. The
     * median is then the background and the median absolute deviation (MAD)
     * stays at zero; a screentone or a gradient raises the MAD. When the balloon
     * is flat its text boxes are filled whole (plus a 2 px pad), so a fragment
     * the mask missed is removed too, and the mask entries are dropped so LaMa
     * never runs for that bubble. This is what makes a page of flat balloons
     * finish in milliseconds instead of one 512x512 inference per balloon.
     */
    private fun fillUniformBubbles(
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        bubbles: List<List<Pt>>,
        boxes: List<Box>,
        overlayPixels: IntArray,
    ) {
        for (polygon in bubbles) {
            if (polygon.size < 3) continue
            val bounds = Polygons.bounds(polygon).clampTo(width, height)
            val left = bounds.left.toInt().coerceIn(0, width - 1)
            val top = bounds.top.toInt().coerceIn(0, height - 1)
            val right = bounds.right.toInt().coerceIn(left + 1, width)
            val bottom = bounds.bottom.toInt().coerceIn(top + 1, height)

            val reds = ArrayList<Int>(256)
            val greens = ArrayList<Int>(256)
            val blues = ArrayList<Int>(256)
            for (y in top until bottom) {
                for (x in left until right) {
                    if (maskBits[y * width + x]) continue
                    val px = x + 0.5f
                    val py = y + 0.5f
                    if (!Polygons.contains(polygon, px, py)) continue
                    if (Polygons.edgeDistanceSquared(polygon, px, py) <
                        FLAT_FILL_EDGE_MARGIN * FLAT_FILL_EDGE_MARGIN
                    ) {
                        continue
                    }
                    val color = sourcePixels[y * width + x]
                    reds += Color.red(color)
                    greens += Color.green(color)
                    blues += Color.blue(color)
                }
            }
            if (reds.size < UNIFORM_MIN_PIXELS) continue

            val stats = robustFill(reds, greens, blues)
            val fill = stats.fill
            val mad = stats.mad
            val spread = stats.spread
            if (fill == null) {
                PipelineLog.line(
                    "inpaint: balloon not flat (MAD " + "%.1f".format(mad) +
                        ", p90 " + "%.1f".format(spread) + "), using LaMa",
                )
                continue
            }

            var filled = 0
            var boxCount = 0
            for (box in boxes) {
                if (!Polygons.contains(polygon, box.centerX, box.centerY)) continue
                filled += fillBox(overlayPixels, maskBits, width, height, box, FLAT_BOX_PAD, fill)
                boxCount++
            }
            for (y in top until bottom) {
                for (x in left until right) {
                    val index = y * width + x
                    if (!maskBits[index]) continue
                    if (!Polygons.contains(polygon, x + 0.5f, y + 0.5f)) continue
                    overlayPixels[index] = fill
                    maskBits[index] = false
                    filled++
                }
            }
            if (filled > 0) {
                PipelineLog.line(
                    "inpaint: balloon flat (MAD " + "%.1f".format(mad) + "), filled $filled px, " +
                        "$boxCount box(es) with #" + String.format("%06X", fill and 0xFFFFFF),
                )
            }
        }
    }

    private data class FlatStats(val median: Int, val fill: Int?, val mad: Double, val spread: Double)

    /**
     * The median colour of a sample, and how flat it is.
     *
     * The mask routinely misses a few stroke pixels, so the test cannot be a
     * plain standard deviation: outliers move a sigma but leave the median
     * alone. MAD (median absolute deviation) ignores them, but on its own it
     * would call a light screentone flat when the dots cover under half the
     * sample. The 90th percentile of the deviations is the second half of the
     * test: one paper colour with a little noise passes, a dot pattern does
     * not, because its dots sit in the tail.
     */
    private fun robustFill(
        reds: MutableList<Int>,
        greens: MutableList<Int>,
        blues: MutableList<Int>,
    ): FlatStats {
        if (reds.isEmpty()) return FlatStats(Color.BLACK, null, 0.0, 0.0)
        reds.sort()
        greens.sort()
        blues.sort()
        val middle = reds.size / 2
        val red = reds[middle]
        val green = greens[middle]
        val blue = blues[middle]
        val median = Color.rgb(red, green, blue) or (0xFF shl 24)
        if (reds.size < UNIFORM_MIN_PIXELS) return FlatStats(median, null, 0.0, 0.0)
        val mad = maxOf(mad(reds), mad(greens), mad(blues))
        val spread = maxOf(spread90(reds), spread90(greens), spread90(blues))
        val fill = if (mad < FLAT_MAD && spread < FLAT_SPREAD) median else null
        return FlatStats(median, fill, mad, spread)
    }

    private fun mad(sorted: List<Int>): Double {
        if (sorted.isEmpty()) return 0.0
        val median = sorted[sorted.size / 2]
        val deviations = IntArray(sorted.size) { abs(sorted[it] - median) }.also { it.sort() }
        return deviations[deviations.size / 2].toDouble()
    }

    /** The 90th percentile of the distance from the median. */
    private fun spread90(sorted: List<Int>): Double {
        if (sorted.isEmpty()) return 0.0
        val median = sorted[sorted.size / 2]
        val deviations = IntArray(sorted.size) { abs(sorted[it] - median) }.also { it.sort() }
        return deviations[(deviations.size * 9) / 10].toDouble()
    }

    /**
     * Fills a tiny leftover fragment from the colours around it.
     *
     * A mask fragment of a few dozen pixels is usually the scrap of a stroke a
     * box's clip missed. Sending it through LaMa costs a whole 512x512 pass for
     * a smudge, and one such fragment per text box was what kept a page of
     * flat-filled balloons slow. The ring just outside the fragment gives the
     * background colour; only the masked pixels are painted, so artwork the
     * fragment touches keeps its shape.
     */
    private fun fillSpeck(
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        region: Component,
        overlayPixels: IntArray,
    ): Boolean {
        val reds = ArrayList<Int>(64)
        val greens = ArrayList<Int>(64)
        val blues = ArrayList<Int>(64)
        val margin = SPECK_RING
        for (y in (region.top - margin) until (region.bottom + margin)) {
            if (y !in 0 until height) continue
            for (x in (region.left - margin) until (region.right + margin)) {
                if (x !in 0 until width) continue
                val index = y * width + x
                if (maskBits[index]) continue
                val color = sourcePixels[index]
                reds += Color.red(color)
                greens += Color.green(color)
                blues += Color.blue(color)
            }
        }
        if (reds.size < 8) return false
        val fill = robustFill(reds, greens, blues).median
        for (y in region.top until region.bottom) {
            val row = y * width
            for (x in region.left until region.right) {
                val index = row + x
                if (!maskBits[index]) continue
                overlayPixels[index] = fill
                maskBits[index] = false
            }
        }
        return true
    }

    /** Fills a whole box plus [padding] and clears its mask; returns the pixel count. */
    private fun fillBox(
        overlayPixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        box: Box,
        padding: Int,
        fill: Int,
        margin: Int = FLAT_BOX_MARGIN,
    ): Int {
        val left = (box.left.toInt() - padding).coerceIn(0, width - 1)
        val top = (box.top.toInt() - padding).coerceIn(0, height - 1)
        val right = (box.right.toInt() + padding).coerceIn(left + 1, width)
        val bottom = (box.bottom.toInt() + padding).coerceIn(top + 1, height)
        var count = 0
        for (y in top until bottom) {
            val row = y * width
            for (x in left until right) {
                overlayPixels[row + x] = fill
                maskBits[row + x] = false
                count++
            }
        }
        // The lettering mask is dilated and clipped, so a thin rim of it can sit
        // just outside the box. Left there it becomes a connected region of its
        // own and LaMa runs once per rim — the leftover that made a page of
        // flat-filled balloons take minutes. Paint what is masked in the margin
        // and drop it instead.
        if (margin <= 0) return count
        val outerLeft = (left - margin).coerceIn(0, width - 1)
        val outerTop = (top - margin).coerceIn(0, height - 1)
        val outerRight = (right + margin).coerceIn(left + 1, width)
        val outerBottom = (bottom + margin).coerceIn(top + 1, height)
        for (y in outerTop until outerBottom) {
            val row = y * width
            for (x in outerLeft until outerRight) {
                if (x in left until right && y in top until bottom) continue
                val index = row + x
                if (!maskBits[index]) continue
                overlayPixels[index] = fill
                maskBits[index] = false
                count++
            }
        }
        return count
    }

    /** True when any mask pixel is inside the box (with [padding]). */
    private fun hasMask(
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        box: Box,
        padding: Int,
    ): Boolean {
        val left = (box.left.toInt() - padding).coerceIn(0, width - 1)
        val top = (box.top.toInt() - padding).coerceIn(0, height - 1)
        val right = (box.right.toInt() + padding).coerceIn(left + 1, width)
        val bottom = (box.bottom.toInt() + padding).coerceIn(top + 1, height)
        for (y in top until bottom) {
            val row = y * width
            for (x in left until right) if (maskBits[row + x]) return true
        }
        return false
    }

    /**
     * Fills a textbox that sits on a flat background with that background.
     *
     * Narration on a white margin is the case that never came out clean: the
     * lettering mask misses the odd stroke fragment, and whatever the model
     * produced around it left black specks on the page. The ring just outside
     * the box is tried first; if the ring catches a balloon outline, the inside
     * of the box is tried with the same robust MAD test. A flat box is filled
     * whole plus a 2 px pad and its mask is dropped, so no region survives for
     * LaMa.
     */
    private fun fillFlatBoxes(
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        boxes: List<Box>,
        overlayPixels: IntArray,
    ) {
        for (box in boxes) {
            val left = box.left.toInt().coerceIn(0, width - 1)
            val top = box.top.toInt().coerceIn(0, height - 1)
            val right = box.right.toInt().coerceIn(left + 1, width)
            val bottom = box.bottom.toInt().coerceIn(top + 1, height)
            val boxWidth = right - left
            val boxHeight = bottom - top
            if (boxWidth < 8 || boxHeight < 8) continue

            val ringReds = ArrayList<Int>(128)
            val ringGreens = ArrayList<Int>(128)
            val ringBlues = ArrayList<Int>(128)
            val margin = FLAT_BOX_RING
            for (y in (top - margin) until (bottom + margin)) {
                if (y !in 0 until height) continue
                val dy = if (y < top) top - y else if (y >= bottom) y - bottom + 1 else 0
                for (x in (left - margin) until (right + margin)) {
                    if (x !in 0 until width) continue
                    val inside = x >= left && x < right && y >= top && y < bottom
                    if (inside) continue
                    val dx = if (x < left) left - x else if (x >= right) x - right + 1 else 0
                    if (dx > margin || dy > margin) continue
                    val color = sourcePixels[y * width + x]
                    ringReds += Color.red(color)
                    ringGreens += Color.green(color)
                    ringBlues += Color.blue(color)
                }
            }
            val ring = robustFill(ringReds, ringGreens, ringBlues)
            if (ring.fill != null) {
                fillBox(overlayPixels, maskBits, width, height, box, FLAT_BOX_PAD, ring.fill)
                PipelineLog.line(
                    "inpaint: flat box ${boxWidth}x$boxHeight (ring MAD " +
                        "%.1f".format(ring.mad) + ") filled with #" +
                        String.format("%06X", ring.fill and 0xFFFFFF),
                )
                continue
            }

            // The ring may include the balloon outline; the inside of the box is
            // still mostly one background colour with the lettering as outliers,
            // so the sample skips the masked (ink) pixels.
            val insideReds = ArrayList<Int>(boxWidth * boxHeight)
            val insideGreens = ArrayList<Int>(boxWidth * boxHeight)
            val insideBlues = ArrayList<Int>(boxWidth * boxHeight)
            for (y in top until bottom) {
                val row = y * width
                for (x in left until right) {
                    if (maskBits[row + x]) continue
                    val color = sourcePixels[row + x]
                    insideReds += Color.red(color)
                    insideGreens += Color.green(color)
                    insideBlues += Color.blue(color)
                }
            }
            val inside = robustFill(insideReds, insideGreens, insideBlues)
            if (inside.fill != null) {
                fillBox(overlayPixels, maskBits, width, height, box, FLAT_BOX_PAD, inside.fill)
                PipelineLog.line(
                    "inpaint: flat box ${boxWidth}x$boxHeight (inside MAD " +
                        "%.1f".format(inside.mad) + ") filled with #" +
                        String.format("%06X", inside.fill and 0xFFFFFF),
                )
            }
        }
    }

    private data class Component(val left: Int, val top: Int, val right: Int, val bottom: Int, val count: Int)

    private fun components(maskBits: BooleanArray, width: Int, height: Int): List<Component> {
        val visited = BooleanArray(maskBits.size)
        var maskCount = 0
        for (bit in maskBits) if (bit) maskCount++
        val stack = IntArray(maskCount.coerceAtLeast(1))
        val result = ArrayList<Component>()
        for (start in maskBits.indices) {
            if (!maskBits[start] || visited[start]) continue
            var top = 0
            stack[top++] = start
            visited[start] = true
            var minX = Int.MAX_VALUE
            var minY = Int.MAX_VALUE
            var maxX = Int.MIN_VALUE
            var maxY = Int.MIN_VALUE
            var count = 0
            while (top > 0) {
                val index = stack[--top]
                count++
                val x = index % width
                val y = index / width
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny !in 0 until height) continue
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        if (nx !in 0 until width) continue
                        val next = ny * width + nx
                        if (maskBits[next] && !visited[next]) {
                            visited[next] = true
                            stack[top++] = next
                        }
                    }
                }
            }
            if (count >= 8) result += Component(minX, minY, maxX + 1, maxY + 1, count)
        }
        return result
    }

    fun close() {
        runCatching { session?.close() }
        session = null
        environment = null
    }

    private companion object {
        const val MODEL_NAME = "lama_512_int8.onnx"
        const val UNIFORM_MIN_PIXELS = 16
        /** Desktop keeps the flat-fill samples 3 px inside the balloon edge. */
        const val FLAT_FILL_EDGE_MARGIN = 3f
        /**
         * Widest per-channel median absolute deviation a sample may have and
         * still count as flat. MAD is used instead of sigma because the mask
         * routinely misses a few stroke pixels: those outliers move a sigma but
         * leave the median and its deviation at zero.
         */
        const val FLAT_MAD = 6.0
        /** 90th-percentile deviation a flat sample must stay under. */
        const val FLAT_SPREAD = 14.0
        /** A flat box is filled this many pixels beyond its edge. */
        const val FLAT_BOX_PAD = 2
        /**
         * Mask pixels this far outside a flat-filled box belong to that box's
         * lettering and are painted over with the same fill instead of being
         * left as a region for LaMa.
         */
        const val FLAT_BOX_MARGIN = 8
        /** A leftover region at or below this many pixels is filled locally. */
        const val SPECK_PIXELS = 400
        /** How far around a speck its background colour is sampled. */
        const val SPECK_RING = 6
        /** How far outside the box the background ring is sampled, in pixels. */
        const val FLAT_BOX_RING = 6
    }
}
