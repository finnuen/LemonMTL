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
import lemon.mtl.model.ModelLibrary
import lemon.mtl.model.Pt
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Neural inpainting through ONNX Runtime, one selected engine at a time.
 *
 * LaMa is the 512×512 four-channel export (`masked RGB + mask`); AOT-GAN is the
 * three-channel export with a separate mask input. Both keep the existing
 * per-region square crop at one model pixel per page pixel where it fits. The
 * smart flat-fill pre-filter is a setting: with it on, solid balloons and boxes
 * are filled from their median colour before the model sees them, which is what
 * keeps narration on a white margin clean; with it off, every masked region is
 * reconstructed.
 *
 * The mask is the text lettering itself (the detector's instance masks, or the
 * ink inside a user-drawn box), not the text boxes.
 */
class InpaintEngine(
    private val context: Context,
    private val spec: ModelLibrary.ModelSpec,
    private val threads: Int,
    private val hardware: Boolean,
    private val smartFlatFill: Boolean,
) {

    private var holder: Hardware.Holder? = null

    /** Both current engines are exported at 512×512. */
    private val tile = 512

    private fun engine(): Hardware.Holder {
        holder?.let { return it }
        val model = ModelLibrary.file(spec, spec.files.first())
            ?: error("${spec.display} is not downloaded")
        val created = Hardware.Holder(context, model, "lama_inpaint", threads, hardware)
        holder = created
        PipelineLog.line("inpaint: ${spec.display} backend=${created.backend}")
        return created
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
                fillUniformBubbles(sourcePixels, maskBits, width, height, request.bubbles, overlayPixels)
                // A box sitting on a flat background is filled with that
                // background outright. This is what keeps narration on a white
                // margin clean even when the lettering mask misses a fragment:
                // no model, no residue.
                fillFlatBoxes(sourcePixels, maskBits, width, height, request.boxes, overlayPixels)
            }

            // The mask is lettering, so a bare connected-component pass would
            // cut it into single glyphs and run LaMa once per glyph. The text
            // boxes group the glyphs into the regions a reader sees, and the
            // union keeps every masked pixel inside some region.
            val regionBits = BooleanArray(maskBits.size)
            for (box in request.boxes) paintBox(regionBits, width, height, box, padding = 2)
            for (index in maskBits.indices) if (maskBits[index]) regionBits[index] = true

            val regions = components(regionBits, width, height)
            if (regions.isEmpty()) {
                overlay.recycle()
                PipelineLog.line("inpaint: nothing to fill")
                onProgress(1f)
                return@withContext Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            }

            var done = 0
            val total = regions.size
            for (region in regions) {
                val coreWidth = region.right - region.left
                val coreHeight = region.bottom - region.top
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
                "inpaint ${spec.display} ${width}x$height regions=$total tile=$tile in " +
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
     * Runs the selected model on a square page-space crop of [side] pixels and
     * returns the tile-sized result. Sampling outside the page repeats the edge
     * pixel, the same way the desktop pads its crops. LaMa takes the masked RGB
     * and mask as four channels; AOT-GAN takes the RGB crop and a separate mask.
     */
    private fun runTile(
        engine: Hardware.Holder,
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        side: Int,
    ): IntArray {
        val plane = tile * tile
        val image = FloatArray(3 * plane)
        val mask = FloatArray(plane)
        for (ty in 0 until tile) {
            val sy = (top + ty.toFloat() * side / tile).toInt().coerceIn(0, height - 1)
            for (tx in 0 until tile) {
                val sx = (left + tx.toFloat() * side / tile).toInt().coerceIn(0, width - 1)
                val index = ty * tile + tx
                val masked = maskBits[sy * width + sx]
                if (masked) {
                    mask[index] = 1f
                } else {
                    val color = sourcePixels[sy * width + sx]
                    image[index] = Color.red(color) / 255f
                    image[plane + index] = Color.green(color) / 255f
                    image[2 * plane + index] = Color.blue(color) / 255f
                }
            }
        }

        val env = OrtEnvironment.getEnvironment()
        val result = IntArray(plane)
        val lama = spec.kind == "lama"
        engine.run(validate = { pixels: IntArray -> validPixels(pixels) }) { session ->
            if (lama) {
                val input = FloatArray(4 * plane)
                System.arraycopy(image, 0, input, 0, 3 * plane)
                System.arraycopy(mask, 0, input, 3 * plane, plane)
                OnnxTensor.createTensor(
                    env,
                    FloatBuffer.wrap(input),
                    longArrayOf(1, 4, tile.toLong(), tile.toLong()),
                ).use { tensor ->
                    session.run(mapOf("input" to tensor)).use { output ->
                        val values = (output.get(0) as OnnxTensor).floatBuffer
                        writePixels(values, plane, result)
                    }
                }
            } else {
                OnnxTensor.createTensor(
                    env,
                    FloatBuffer.wrap(image),
                    longArrayOf(1, 3, tile.toLong(), tile.toLong()),
                ).use { imageTensor ->
                    OnnxTensor.createTensor(
                        env,
                        FloatBuffer.wrap(mask),
                        longArrayOf(1, 1, tile.toLong(), tile.toLong()),
                    ).use { maskTensor ->
                        session.run(mapOf("image" to imageTensor, "mask" to maskTensor)).use { output ->
                            val values = (output.get("inpainted").get() as OnnxTensor).floatBuffer
                            writePixels(values, plane, result)
                        }
                    }
                }
            }
            result
        }
        return result
    }

    /** Reads an NCHW [1,3,512,512] output into packed ARGB. */
    private fun writePixels(values: FloatBuffer, plane: Int, result: IntArray) {
        for (y in 0 until tile) {
            val row = y * tile
            for (x in 0 until tile) {
                val index = row + x
                val r = (values.get(index).coerceIn(0f, 1f) * 255f).toInt()
                val g = (values.get(plane + index).coerceIn(0f, 1f) * 255f).toInt()
                val b = (values.get(2 * plane + index).coerceIn(0f, 1f) * 255f).toInt()
                result[index] = Color.rgb(r, g, b)
            }
        }
    }

    /** A NaNs/all-zero tensor is what a broken NNAPI driver returns. */
    private fun validPixels(pixels: IntArray): Boolean {
        var coloured = 0
        val step = (pixels.size / 64).coerceAtLeast(1)
        var index = 0
        while (index < pixels.size) {
            val pixel = pixels[index]
            val r = Color.red(pixel)
            val g = Color.green(pixel)
            val b = Color.blue(pixel)
            if (r > 2 || g > 2 || b > 2) coloured++
            index += step
        }
        return coloured > 0
    }

    /**
     * Uniform balloon interiors need no inference. The desktop's test is used
     * verbatim: sample the unmasked pixels inside the balloon that sit at least
     * 3 px from its edge, take the per-channel median and standard deviation,
     * and fill only when the widest channel deviation is under 7 (10 when the
     * channels are uneven). Anything else is left to LaMa.
     */
    private fun fillUniformBubbles(
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        bubbles: List<List<Pt>>,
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
                    if (Polygons.edgeDistanceSquared(polygon, px, py) < FLAT_FILL_EDGE_MARGIN * FLAT_FILL_EDGE_MARGIN) continue
                    val color = sourcePixels[y * width + x]
                    reds += Color.red(color)
                    greens += Color.green(color)
                    blues += Color.blue(color)
                }
            }
            if (reds.size < UNIFORM_MIN_PIXELS) continue

            reds.sort()
            greens.sort()
            blues.sort()
            val middle = reds.size / 2
            val medianRed = reds[middle]
            val medianGreen = greens[middle]
            val medianBlue = blues[middle]
            val deviations = doubleArrayOf(
                standardDeviation(reds, medianRed.toDouble()),
                standardDeviation(greens, medianGreen.toDouble()),
                standardDeviation(blues, medianBlue.toDouble()),
            )
            val meanDeviation = deviations.average()
            val spread = sqrt(deviations.sumOf { (it - meanDeviation) * (it - meanDeviation) } / deviations.size)
            val threshold = if (spread > 1.0) 7.0 else 10.0
            val worst = deviations.maxOrNull() ?: 0.0
            if (worst >= threshold) {
                PipelineLog.line(
                    "inpaint: balloon not flat (sigma " + "%.1f".format(worst) + "), using ${spec.display}",
                )
                continue
            }

            val fill = Color.rgb(medianRed, medianGreen, medianBlue)
            var filled = 0
            for (y in top until bottom) {
                for (x in left until right) {
                    val index = y * width + x
                    if (!maskBits[index]) continue
                    if (!Polygons.contains(polygon, x + 0.5f, y + 0.5f)) continue
                    overlayPixels[index] = fill or (0xFF shl 24)
                    maskBits[index] = false
                    filled++
                }
            }
            if (filled > 0) {
                PipelineLog.line(
                    "inpaint: flat-filled $filled px with #" + String.format("%06X", fill and 0xFFFFFF),
                )
            }
        }
    }

    private fun standardDeviation(values: List<Int>, mean: Double): Double {
        if (values.isEmpty()) return 0.0
        var sum = 0.0
        for (value in values) {
            val delta = value - mean
            sum += delta * delta
        }
        return sqrt(sum / values.size)
    }

    /**
     * Fills a textbox that sits on a flat background with that background.
     *
     * Narration on a white margin is the case that never came out clean: the
     * lettering mask misses the odd stroke fragment, and whatever the model
     * produced around it left black specks on the page. When the ring just
     * outside the box is one colour (max sigma under [FLAT_BOX_SIGMA]), there is
     * nothing to reconstruct — the box is filled with the ring's median and the
     * mask entry is dropped so LaMa never sees it.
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

            val reds = ArrayList<Int>(128)
            val greens = ArrayList<Int>(128)
            val blues = ArrayList<Int>(128)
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
                    reds += Color.red(color)
                    greens += Color.green(color)
                    blues += Color.blue(color)
                }
            }
            if (reds.size < 40) continue
            reds.sort()
            greens.sort()
            blues.sort()
            val middle = reds.size / 2
            val medianRed = reds[middle]
            val medianGreen = greens[middle]
            val medianBlue = blues[middle]
            val worst = maxOf(
                standardDeviation(reds, medianRed.toDouble()),
                standardDeviation(greens, medianGreen.toDouble()),
                standardDeviation(blues, medianBlue.toDouble()),
            )
            if (worst >= FLAT_BOX_SIGMA) continue

            val fill = Color.rgb(medianRed, medianGreen, medianBlue) or (0xFF shl 24)
            for (y in top until bottom) {
                val row = y * width
                for (x in left until right) {
                    overlayPixels[row + x] = fill
                    maskBits[row + x] = false
                }
            }
            PipelineLog.line(
                "inpaint: flat box ${boxWidth}x$boxHeight filled with #" +
                    String.format("%06X", fill and 0xFFFFFF),
            )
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
        holder?.close()
        holder = null
    }

    private companion object {
        const val UNIFORM_MIN_PIXELS = 16
        /** Desktop keeps the flat-fill samples 3 px inside the balloon edge. */
        const val FLAT_FILL_EDGE_MARGIN = 3f
        /** Widest per-channel sigma a box's ring may have to count as flat. */
        const val FLAT_BOX_SIGMA = 8.0
        /** How far outside the box the background ring is sampled, in pixels. */
        const val FLAT_BOX_RING = 6
    }
}
