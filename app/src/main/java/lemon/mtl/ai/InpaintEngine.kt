package lemon.mtl.ai

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import lemon.mtl.domain.Rotation
import lemon.mtl.domain.MaskTrim
import lemon.mtl.model.Box
import lemon.mtl.model.ModelLibrary
import lemon.mtl.model.Pt
import java.io.File
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * LaMa inpainting through ONNX Runtime.
 *
 * The model is `lama_512_int8.onnx`, a fixed 512x512 export of the same
 * LaMa network the desktop runs at native crop sizes. The previous TFLite export
 * was locked to 128x128, which is why any fill that was not a flat balloon came
 * out as a white smear: a 300 px balloon was reconstructed from 128 px of
 * detail. At 512 the network continues screentone and gradients.
 *
 * The mask is the text lettering itself (the detector's instance masks, or the
 * ink inside a user-drawn box), not the text boxes. The fill tiers rebuild what
 * they can without the model — the "smart flat-fill" setting: a flat balloon or
 * box, a one-colour ring, a flat paper, or a plane fitted to the ring and
 * rebuilt by Telea — and only art, a line or screentone goes through LaMa.
 * The leftovers are grouped into crops whose union fits the model, so nearby
 * tone regions cost one pass rather than one each. Only masked pixels are
 * written back.
 */
class InpaintEngine(
    private val context: Context,
    private val threads: Int,
    private val smartFlatFill: Boolean,
    /** Which network fills what the flat passes cannot; see [StageModels]. */
    private val model: ModelChoice = StageModels.inpaint(""),
) {

    private var environment: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var inputName: String = "input"

    /** The export is fixed at 512x512. */
    private val tileSize = 512

    private fun engine(): OrtSession {
        session?.let { return it }
        val file = modelFile()
        val env = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(threads.coerceAtLeast(1))
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        val started = System.currentTimeMillis()
        val opened = env.createSession(file.absolutePath, options)
        environment = env
        session = opened
        inputName = opened.inputNames.firstOrNull() ?: "input"
        PipelineLog.line(
            "inpaint: ${model.name} ${file.length() / (1024 * 1024)}MB ready in " +
                "${System.currentTimeMillis() - started}ms, input=$inputName",
        )
        return opened
    }

    /**
     * ORT loads from a path, and every model is now a file ModelLibrary
     * downloaded — LaMa included, so the APK does not carry 59 MB that a user
     * may never fetch.
     */
    private fun modelFile(): File =
        ModelLibrary.fileFor(model.files.first())
            ?: error("${model.name} is not downloaded")

    data class Request(
        val source: Bitmap,
        val mask: Bitmap?,
        val maskScale: Float,
        val boxes: List<Box> = emptyList(),
        /** Rotation of each box in [boxes], degrees; missing entries are 0. */
        val angles: List<Float> = emptyList(),
        val bubbles: List<List<Pt>> = emptyList(),
        /** Panel boxes, so a fill ring never reads across a gutter. */
        val panels: List<Box> = emptyList(),
        /**
         * Drop stored-mask pixels that no box claims. A page-level inpaint sets
         * this: the mask is built once by detection and outlives the boxes, so
         * a deleted text box would otherwise still be erased. The brush paths
         * pass their own mask and leave this false.
         */
        val keepInsideBoxes: Boolean = false,
    )

    suspend fun inpaint(request: Request, onProgress: (Float) -> Unit = {}): Bitmap =
        withContext(Dispatchers.Default) {
            val started = System.currentTimeMillis()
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
            if (request.keepInsideBoxes) {
                // The stored mask is built by detection and outlives the boxes it
                // was built from. Deleting a text box leaves its lettering in the
                // mask, so a page-level inpaint used to erase boxes that are no
                // longer on the page (two of ten deleted, ten filled).
                val dropped = MaskTrim.keepInside(
                    maskBits,
                    width,
                    height,
                    request.boxes,
                    MASK_BOX_PAD,
                )
                if (dropped > 0) {
                    PipelineLog.line(
                        "inpaint: $dropped mask cell(s) dropped, ${request.boxes.size} box(es) left",
                    )
                }
            }

            val overlay = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val overlayPixels = IntArray(width * height)
            // Fills are written into a working copy as well as the overlay, so a
            // later ring or Telea reads the paper an earlier tier already
            // rebuilt instead of the lettering it replaced.
            val working = sourcePixels.copyOf()
            // The mask build and the fills are a real share of the stage: on a
            // tone page the tiers do most of the work and no tile is left, which
            // used to make the bar jump 0 -> 100.
            onProgress(0.03f)

            if (smartFlatFill) {
                // A brushed "remove" area goes through the same tiers as
                // lettering. On flat paper that is a median fill with no model
                // pass at all; anything on art or screentone still reaches
                // LaMa. 0.102 sends a painted area straight to the model, so
                // this is the one deliberate difference: a flat removal gets
                // the same colour either way, for less.
                fillUniformBubbles(
                    working,
                    maskBits,
                    width,
                    height,
                    request.bubbles,
                    request.boxes,
                    request.angles,
                    overlayPixels,
                )
                // A box sitting on a flat background is filled with that
                // background outright. This is what keeps narration on a white
                // margin clean even when the lettering mask misses a fragment:
                // no model, no residue, and LaMa never runs on it. Only inside
                // a balloon is the whole box painted; elsewhere just the masked
                // ink, so a box over artwork cannot become a plain rectangle.
                fillFlatBoxes(
                    working,
                    maskBits,
                    width,
                    height,
                    request.boxes,
                    request.angles,
                    request.bubbles,
                    overlayPixels,
                )
                // The remaining lettering gets 0.102's tiers: one colour,
                // piecewise paper, then a fitted plane and Telea before the
                // model. A smooth gradient no longer costs a 512x512 pass.
                onProgress(0.06f)
                fillTiers(
                    working,
                    maskBits,
                    width,
                    height,
                    request.boxes,
                    request.angles,
                    request.bubbles,
                    request.panels,
                    overlayPixels,
                ) { share ->
                    onProgress(0.06f + 0.36f * share)
                }
            }
            onProgress(0.44f)

            var labels = labelAll(maskBits, width, height)
            var specks = 0
            var remaining = 0
            for (component in labels.components) {
                // A handful of missed pixels is not worth a 512x512 inference:
                // a local background fill removes them and the model is kept for
                // lettering that actually has something to reconstruct.
                if (component.count <= SPECK_PIXELS &&
                    fillSpeck(
                        working,
                        maskBits,
                        labels.labels,
                        width,
                        height,
                        component,
                        overlayPixels,
                    )
                ) {
                    specks++
                } else {
                    remaining++
                }
            }
            if (specks > 0) PipelineLog.line("inpaint: $specks speck(s) filled locally")
            onProgress(0.5f)
            if (remaining == 0) {
                // The smart fill's pixels live in overlayPixels; returning a
                // fresh bitmap here would throw them away.
                overlay.setPixels(overlayPixels, 0, width, 0, 0, width, height)
                PipelineLog.line("inpaint: nothing left for LaMa")
                onProgress(1f)
                return@withContext overlay
            }

            // Re-label: a speck fill cleared its mask. Tiles group the leftovers
            // whose union fits the model, the way 0.102 merges its windows, so a
            // page of tone balloons costs a few passes rather than one per box.
            labels = labelAll(maskBits, width, height)
            val tiles = planTiles(labels.components, tileSize, request.panels)
            PipelineLog.line("inpaint: ${tiles.size} tile(s) for LaMa")
            val laMa = engine()
            var done = 0
            val total = tiles.size
            for (group in tiles) {
                val coreWidth = group.right - group.left
                val coreHeight = group.bottom - group.top
                PipelineLog.line(
                    "inpaint: tile ${done + 1}/$total ${coreWidth}x$coreHeight at " +
                        "${group.left},${group.top} (${group.labels.size} component(s))",
                )
                // A square crop at one pixel per model pixel keeps the artwork
                // around the lettering intact; a component bigger than the model
                // is the only case that has to be scaled.
                val side = max(tileSize, max(coreWidth, coreHeight))
                val left = ((group.left + group.right) / 2) - side / 2
                val top = ((group.top + group.bottom) / 2) - side / 2

                val tileLabels = BooleanArray(labels.components.size + 1)
                for (label in group.labels) tileLabels[label] = true
                val filled = runTile(
                    laMa,
                    working,
                    maskBits,
                    labels.labels,
                    tileLabels,
                    width,
                    height,
                    left,
                    top,
                    side,
                )
                for (y in group.top.coerceAtLeast(0) until group.bottom.coerceAtMost(height)) {
                    for (x in group.left.coerceAtLeast(0) until group.right.coerceAtMost(width)) {
                        val index = y * width + x
                        if (!maskBits[index]) continue
                        val label = labels.labels[index]
                        if (label !in 1..labels.components.size || !tileLabels[label]) continue
                        val tx = ((x - left) * tileSize / side).coerceIn(0, tileSize - 1)
                        val ty = ((y - top) * tileSize / side).coerceIn(0, tileSize - 1)
                        overlayPixels[index] = filled[ty * tileSize + tx] or (0xFF shl 24)
                    }
                }
                done++
                onProgress(0.5f + 0.5f * done / total)
            }

            overlay.setPixels(overlayPixels, 0, width, 0, 0, width, height)
            PipelineLog.line(
                "inpaint ${width}x$height tiles=$total tile=$tileSize in " +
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
        labels: IntArray,
        tileLabels: BooleanArray,
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        side: Int,
    ): IntArray {
        if (model.kind == ModelKind.MIGAN) {
            return runTileMigan(
                engine,
                sourcePixels,
                maskBits,
                labels,
                tileLabels,
                width,
                height,
                left,
                top,
                side,
            )
        }
        val plane = tileSize * tileSize
        val rgb = FloatArray(3 * plane)
        val hole = FloatArray(plane)
        for (ty in 0 until tileSize) {
            val sy = (top + ty.toFloat() * side / tileSize).toInt().coerceIn(0, height - 1)
            for (tx in 0 until tileSize) {
                val sx = (left + tx.toFloat() * side / tileSize).toInt().coerceIn(0, width - 1)
                val index = ty * tileSize + tx
                val sourceIndex = sy * width + sx
                val label = labels[sourceIndex]
                val masked = maskBits[sourceIndex] &&
                    label in 1..tileLabels.size - 1 && tileLabels[label]
                if (masked) hole[index] = 1f
                val color = sourcePixels[sourceIndex]
                rgb[index] = Color.red(color) / 255f
                rgb[plane + index] = Color.green(color) / 255f
                rgb[2 * plane + index] = Color.blue(color) / 255f
            }
        }

        val env = environment ?: OrtEnvironment.getEnvironment()
        val shape = longArrayOf(1, 3, tileSize.toLong(), tileSize.toLong())
        val result = IntArray(plane)
        // Read while the result is open: `value` hands back Java arrays, and
        // the native buffer is released with the result.
        fun decode(output: OrtSession.Result) {
            @Suppress("UNCHECKED_CAST")
            val values = output[0].value as Array<Array<Array<FloatArray>>>
            val red = values[0][0]
            val green = values[0][1]
            val blue = values[0][2]
            for (y in 0 until tileSize) {
                val row = y * tileSize
                for (x in 0 until tileSize) {
                    val r = (red[y][x].coerceIn(0f, 1f) * 255f).toInt()
                    val g = (green[y][x].coerceIn(0f, 1f) * 255f).toInt()
                    val b = (blue[y][x].coerceIn(0f, 1f) * 255f).toInt()
                    result[row + x] = Color.rgb(r, g, b)
                }
            }
        }

        if (model.kind == ModelKind.HAYAI_INPAINT) {
            // Hayai Inpaint Nano takes the crop and the hole separately, masks
            // the image itself, and composites the result: `img` in [0, 1] with
            // `hole_mask` 1 where the lettering is, `rgb_comp` out.
            val names = engine.inputNames.toList()
            val imgName = names.firstOrNull { it.contains("img", ignoreCase = true) } ?: names[0]
            val holeName = names.firstOrNull { it.contains("mask", ignoreCase = true) } ?: names[1]
            OnnxTensor.createTensor(env, FloatBuffer.wrap(rgb), shape).use { image ->
                OnnxTensor.createTensor(
                    env,
                    FloatBuffer.wrap(hole),
                    longArrayOf(1, 1, tileSize.toLong(), tileSize.toLong()),
                ).use { mask ->
                    engine.run(mapOf(imgName to image, holeName to mask)).use { output ->
                        decode(output)
                    }
                }
            }
        } else {
            // LaMa's export: four channels, the masked image zeroed and the hole.
            val input = FloatArray(4 * plane)
            for (index in 0 until plane) {
                val masked = hole[index] > 0.5f
                input[index] = if (masked) 0f else rgb[index]
                input[plane + index] = if (masked) 0f else rgb[plane + index]
                input[2 * plane + index] = if (masked) 0f else rgb[2 * plane + index]
                input[3 * plane + index] = hole[index]
            }
            OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(input),
                longArrayOf(1, 4, tileSize.toLong(), tileSize.toLong()),
            ).use { tensor ->
                engine.run(mapOf(inputName to tensor)).use { output ->
                    decode(output)
                }
            }
        }
        return result
    }
    /**
     * MI-GAN's tile: the crop and its keep-mask as two uint8 tensors, the way
     * the export asks for them — `image` [1,3,H,W] and `mask` [1,1,H,W] with
     * 255 = keep and 0 = fill, and a uint8 `result` that already carries the
     * unmasked pixels through. The output is pasted back only where the caller
     * owns the pixels, so a model that composites makes no difference.
     *
     * It is the reason this exists at all: on 18.jpg's inset label — a dense box
     * with nothing flat left to sample — LaMa returned a smear where MI-GAN
     * returns paper and keeps the frame line.
     */
    private fun runTileMigan(
        engine: OrtSession,
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        labels: IntArray,
        tileLabels: BooleanArray,
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        side: Int,
    ): IntArray {
        val plane = tileSize * tileSize
        val image = ByteArray(3 * plane)
        val keep = ByteArray(plane)
        for (ty in 0 until tileSize) {
            val sy = (top + ty.toFloat() * side / tileSize).toInt().coerceIn(0, height - 1)
            for (tx in 0 until tileSize) {
                val sx = (left + tx.toFloat() * side / tileSize).toInt().coerceIn(0, width - 1)
                val index = ty * tileSize + tx
                val sourceIndex = sy * width + sx
                val label = labels[sourceIndex]
                val masked = maskBits[sourceIndex] &&
                    label in 1..tileLabels.size - 1 && tileLabels[label]
                val color = sourcePixels[sourceIndex]
                image[index] = (Color.red(color) and 0xFF).toByte()
                image[plane + index] = (Color.green(color) and 0xFF).toByte()
                image[2 * plane + index] = (Color.blue(color) and 0xFF).toByte()
                keep[index] = if (masked) 0 else 0xFF.toByte()
            }
        }

        val env = environment ?: OrtEnvironment.getEnvironment()
        val shapeImage = longArrayOf(1, 3, tileSize.toLong(), tileSize.toLong())
        val shapeMask = longArrayOf(1, 1, tileSize.toLong(), tileSize.toLong())
        val result = IntArray(plane)
        val names = engine.inputNames.toList()
        OnnxTensor.createTensor(
            env,
            ByteBuffer.wrap(image),
            shapeImage,
            OnnxJavaType.UINT8,
        ).use { imageTensor ->
            OnnxTensor.createTensor(
                env,
                ByteBuffer.wrap(keep),
                shapeMask,
                OnnxJavaType.UINT8,
            ).use { maskTensor ->
                val inputs = HashMap<String, OnnxTensor>()
                inputs[names.firstOrNull { it.contains("image", true) } ?: names[0]] = imageTensor
                inputs[names.firstOrNull { it.contains("mask", true) } ?: names.getOrElse(1) { names[0] }] =
                    maskTensor
                engine.run(inputs).use { output ->
                    val bytes = (output[0] as OnnxTensor).byteBuffer
                    for (index in 0 until plane) {
                        val r = bytes.get(index).toInt() and 0xFF
                        val g = bytes.get(plane + index).toInt() and 0xFF
                        val b = bytes.get(2 * plane + index).toInt() and 0xFF
                        result[index] = Color.rgb(r, g, b)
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
     * is flat its text boxes' lettering is filled with that paper (the mask,
     * not the whole box), so a fragment the mask missed is removed too, and the
     * mask entries are dropped so LaMa never runs for that bubble. Artwork the
     * mask does not claim is left standing: nothing here paints a rectangle.
     * This is what makes a page of flat balloons finish in milliseconds instead
     * of one 512x512 inference per balloon.
     */
    private fun fillUniformBubbles(
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        bubbles: List<List<Pt>>,
        boxes: List<Box>,
        angles: List<Float>,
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
                        ", p90 " + "%.1f".format(spread) +
                        ", outliers " + "%.1f".format(stats.outliers * 100) + "%), using LaMa",
                )
                continue
            }

            var filled = 0
            var boxCount = 0
            for ((index, box) in boxes.withIndex()) {
                if (!Polygons.contains(polygon, box.centerX, box.centerY)) continue
                filled += fillBox(
                    sourcePixels,
                    overlayPixels,
                    maskBits,
                    width,
                    height,
                    box,
                    FLAT_BOX_PAD,
                    fill,
                    angle = angles.getOrElse(index) { 0f },
                    // The box may stick out of the balloon; painting its whole
                    // rectangle left a square patch over the outline and the art
                    // beside it, and inside a merged balloon it erased the line
                    // where the two meet. Only the lettering mask is painted.
                    clip = polygon,
                    onlyMasked = true,
                )
                boxCount++
            }
            for (y in top until bottom) {
                for (x in left until right) {
                    val index = y * width + x
                    if (!maskBits[index]) continue
                    if (!Polygons.contains(polygon, x + 0.5f, y + 0.5f)) continue
                    overlayPixels[index] = fill
                    sourcePixels[index] = fill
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

    private data class FlatStats(
        val median: Int,
        val fill: Int?,
        val mad: Double,
        val spread: Double,
        /** Share of the sample further than [FLAT_OUTLIER_DELTA] from the median. */
        val outliers: Double = 0.0,
    )

    /**
     * The median colour of a sample, and how flat it is.
     *
     * The mask routinely misses a few stroke pixels, so the test cannot be a
     * plain standard deviation: outliers move a sigma but leave the median
     * alone. MAD (median absolute deviation) ignores them, and the 90th
     * percentile of the deviations catches a dense tail. Neither sees a *sparse*
     * screentone, whose dots can be under a tenth of the sample; the outlier
     * share (pixels far from the median) is the third test, and it is the one
     * that stops a narration box over dotted tone being filled as paper.
     */
    private fun robustFill(
        reds: MutableList<Int>,
        greens: MutableList<Int>,
        blues: MutableList<Int>,
        outlierShare: Double = FLAT_OUTLIER_SHARE,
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
        // A sparse screentone is invisible to the median: its dots are a
        // minority, so MAD and the 90th percentile both read the paper. The
        // outlier share is the test that catches it — on 18.jpg a narration box
        // over the dotted tone passed the old two tests and was flat-filled
        // white, which is the "word over a background counted as a bubble"
        // report. More than a couple of percent of the sample off the median is
        // a texture, not paper.
        val outliers = outlierShare(reds, greens, blues, red, green, blue)
        val fill = if (mad < FLAT_MAD && spread < FLAT_SPREAD && outliers <= outlierShare) {
            median
        } else {
            null
        }
        return FlatStats(median, fill, mad, spread, outliers)
    }

    /** The share of a sample further than [FLAT_OUTLIER_DELTA] from the median. */
    private fun outlierShare(
        reds: List<Int>,
        greens: List<Int>,
        blues: List<Int>,
        red: Int,
        green: Int,
        blue: Int,
    ): Double {
        if (reds.isEmpty()) return 0.0
        var outliers = 0
        for (index in reds.indices) {
            val deviation = maxOf(
                abs(reds[index] - red),
                abs(greens[index] - green),
                abs(blues[index] - blue),
            )
            if (deviation > FLAT_OUTLIER_DELTA) outliers++
        }
        return outliers.toDouble() / reds.size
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
        labels: IntArray,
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
                if (!maskBits[index] || labels[index] != region.label) continue
                overlayPixels[index] = fill
                sourcePixels[index] = fill
                maskBits[index] = false
            }
        }
        return true
    }

    /** Fills a whole box plus [padding] and clears its mask; returns the pixel count. */
    private fun fillBox(
        sourcePixels: IntArray,
        overlayPixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        box: Box,
        padding: Int,
        fill: Int,
        margin: Int = FLAT_BOX_MARGIN,
        /** The box's rotation, degrees; the fill follows it instead of its AABB. */
        angle: Float = 0f,
        /** A balloon: only pixels inside it are painted. */
        clip: List<Pt>? = null,
        /** Paint only the masked pixels inside the box (artwork is left alone). */
        onlyMasked: Boolean = false,
    ): Int {
        val coreLeft = box.left - padding
        val coreTop = box.top - padding
        val coreRight = box.right + padding
        val coreBottom = box.bottom + padding
        val outerLeft = coreLeft - margin
        val outerTop = coreTop - margin
        val outerRight = coreRight + margin
        val outerBottom = coreBottom + margin
        val cx = box.centerX
        val cy = box.centerY
        // The axis-aligned bounds of the (possibly turned) outer rectangle.
        val corners = listOf(
            Rotation.point(outerLeft, outerTop, cx, cy, angle),
            Rotation.point(outerRight, outerTop, cx, cy, angle),
            Rotation.point(outerRight, outerBottom, cx, cy, angle),
            Rotation.point(outerLeft, outerBottom, cx, cy, angle),
        )
        val minX = corners.minOf { it.x }
        val minY = corners.minOf { it.y }
        val maxX = corners.maxOf { it.x }
        val maxY = corners.maxOf { it.y }
        if (maxX <= 0f || maxY <= 0f || minX >= width || minY >= height) return 0
        val x0 = minX.toInt().coerceIn(0, width - 1)
        val y0 = minY.toInt().coerceIn(0, height - 1)
        val x1 = (maxX.toInt() + 1).coerceIn(x0 + 1, width)
        val y1 = (maxY.toInt() + 1).coerceIn(y0 + 1, height)
        var count = 0
        for (y in y0 until y1) {
            val row = y * width
            for (x in x0 until x1) {
                val px = x + 0.5f
                val py = y + 0.5f
                if (clip != null) {
                    if (!Polygons.contains(clip, px, py)) continue
                    // Stay off the balloon's line: a fill that reached the
                    // polygon edge erased the outline, which is what made a
                    // bubble look like a white rectangle.
                    if (Polygons.edgeDistanceSquared(clip, px, py) < CLIP_EDGE * CLIP_EDGE) continue
                }
                val local = if (angle == 0f) Pt(px, py) else Rotation.point(px, py, cx, cy, -angle)
                val inCore = local.x >= coreLeft && local.x < coreRight &&
                    local.y >= coreTop && local.y < coreBottom
                val index = row + x
                if (inCore) {
                    if (onlyMasked && !maskBits[index]) continue
                    overlayPixels[index] = fill
                    sourcePixels[index] = fill
                    maskBits[index] = false
                    count++
                    continue
                }
                if (margin <= 0 || !maskBits[index]) continue
                val inOuter = local.x >= outerLeft && local.x < outerRight &&
                    local.y >= outerTop && local.y < outerBottom
                if (!inOuter) continue
                // The lettering mask is dilated and clipped, so a thin rim of it
                // can sit just outside the box. Left there it becomes a
                // connected region of its own and LaMa runs once per rim — the
                // leftover that made a page of flat-filled balloons take
                // minutes. Paint what is masked in the margin and drop it.
                overlayPixels[index] = fill
                sourcePixels[index] = fill
                maskBits[index] = false
                count++
            }
        }
        return count
    }

    /**
     * A flat-textured box: the lettering mask inside its balloon (clipped to
     * the outline), or only the masked ink outside one. Painting the whole
     * rectangle on artwork left a plain square over the page.
     */
    private fun fillFlatBox(
        sourcePixels: IntArray,
        overlayPixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        box: Box,
        bubble: List<Pt>?,
        fill: Int,
    ) {
        if (bubble != null) {
            fillBox(
                sourcePixels,
                overlayPixels,
                maskBits,
                width,
                height,
                box,
                FLAT_BOX_PAD,
                fill,
                clip = bubble,
                onlyMasked = true,
            )
        } else {
            fillBox(
                sourcePixels,
                overlayPixels,
                maskBits,
                width,
                height,
                box,
                1,
                fill,
                margin = 0,
                onlyMasked = true,
            )
        }
    }

    /**
     * Fills a textbox that sits on a flat background with that background.
     *
     * Narration on a white margin is the case that never came out clean: the
     * lettering mask misses the odd stroke fragment, and whatever the model
     * produced around it left black specks on the page. The ring just outside
     * the box is tried first; if the ring catches a balloon outline, the inside
     * of the box is tried with the same robust MAD test. The box's lettering
     * mask is painted with that paper and dropped, so no region survives for
     * LaMa — the rectangle is never painted, so the tone or art beside the
     * lettering stays.
     */
    private fun fillFlatBoxes(
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        boxes: List<Box>,
        angles: List<Float>,
        bubbles: List<List<Pt>>,
        overlayPixels: IntArray,
    ) {
        for ((index, box) in boxes.withIndex()) {
            val angle = angles.getOrElse(index) { 0f }
            // A rotated box is left to the ink mask and the tiers: its whole
            // rectangle would otherwise be painted straight across the page.
            if (angle != 0f) continue
            val bubble = bubbles.firstOrNull {
                it.size >= 3 && Polygons.contains(it, box.centerX, box.centerY)
            }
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
            val ring = robustFill(ringReds, ringGreens, ringBlues, FLAT_BOX_OUTLIER_SHARE)
            if (ring.fill != null) {
                fillFlatBox(
                    sourcePixels,
                    overlayPixels,
                    maskBits,
                    width,
                    height,
                    box,
                    bubble,
                    ring.fill,
                )
                PipelineLog.line(
                    "inpaint: flat box ${boxWidth}x$boxHeight (ring MAD " +
                        "%.1f".format(ring.mad) + ", out " +
                        "%.1f".format(ring.outliers * 100) + "%) filled with #" +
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
            val inside = robustFill(insideReds, insideGreens, insideBlues, FLAT_BOX_OUTLIER_SHARE)
            if (inside.fill != null) {
                fillFlatBox(
                    sourcePixels,
                    overlayPixels,
                    maskBits,
                    width,
                    height,
                    box,
                    bubble,
                    inside.fill,
                )
                PipelineLog.line(
                    "inpaint: flat box ${boxWidth}x$boxHeight (inside MAD " +
                        "%.1f".format(inside.mad) + ", out " +
                        "%.1f".format(inside.outliers * 100) + "%) filled with #" +
                        String.format("%06X", inside.fill and 0xFFFFFF),
                )
            } else {
                // Neither the ring nor the interior could be read as one colour.
                // A box whose mask covers most of it has no separable
                // background at all — the ink test could not find it — and a
                // model given a mostly-masked patch invents mush. What is left
                // to sample is the paper the lettering was printed on: the
                // brightest large cluster inside the box, which on a manga page
                // is white. That is what a cleaner paints, and it is a colour
                // the ring test rejected only because the box straddles two
                // backgrounds.
                val paper = brightCluster(sourcePixels, width, left, top, right, bottom)
                if (paper != null) {
                    fillFlatBox(
                        sourcePixels,
                        overlayPixels,
                        maskBits,
                        width,
                        height,
                        box,
                        bubble,
                        paper,
                    )
                    PipelineLog.line(
                        "inpaint: box ${boxWidth}x$boxHeight dense, paper #" +
                            String.format("%06X", paper and 0xFFFFFF) + " filled",
                    )
                } else {
                    PipelineLog.line(
                        "inpaint: box ${boxWidth}x$boxHeight not flat (ring out " +
                            "%.1f".format(ring.outliers * 100) + "%, inside out " +
                            "%.1f".format(inside.outliers * 100) + "%)",
                    )
                }
            }
        }
    }

    /**
     * The colour of the brightest large cluster inside a box: the paper under
     * dense lettering. The sample is the brightest [PAPER_SHARE] of the box's
     * pixels and it must pass the same outlier test the flat fills use, so a
     * box over dark artwork — where the brightest pixels are the lettering
     * itself — finds nothing and keeps its current route to the model.
     *
     * It also has to be a box that holds lettering at all: a quarter of its
     * pixels dark. Without that gate a smooth gradient's bright end reads as a
     * flat paper and the whole mask is painted one colour, which is the plane
     * fit's job (the gradient test caught exactly that).
     */
    private fun brightCluster(
        sourcePixels: IntArray,
        width: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): Int? {
        val count = (right - left) * (bottom - top)
        if (count < 32) return null
        val luma = IntArray(count)
        val colours = IntArray(count)
        var at = 0
        var dark = 0
        for (y in top until bottom) {
            val row = y * width
            for (x in left until right) {
                val colour = sourcePixels[row + x]
                colours[at] = colour
                val value = (Color.red(colour) * 54 + Color.green(colour) * 183 + Color.blue(colour) * 19) shr 8
                luma[at] = value
                if (value < LETTERING_LUMA) dark++
                at++
            }
        }
        if (dark * 4 < count) return null
        val order = (0 until count).sortedByDescending { luma[it] }
        val take = max(8, count * PAPER_SHARE / 100)
        val reds = ArrayList<Int>(take)
        val greens = ArrayList<Int>(take)
        val blues = ArrayList<Int>(take)
        for (index in 0 until take) {
            val colour = colours[order[index]]
            reds += Color.red(colour)
            greens += Color.green(colour)
            blues += Color.blue(colour)
        }
        return robustFill(reds, greens, blues, FLAT_BOX_OUTLIER_SHARE).fill
    }

    // ---- 0.102 fill tiers ------------------------------------------------

    private enum class Paper { Color, Smooth, Art, Unread }

    private data class Verdict(val paper: Paper, val color: Int = 0)

    /**
     * 0.102's fill tiers over whatever the flat-box and flat-balloon passes
     * left: a ring one colour fills the mask, a flat paper colour fills it, a
     * plane fitted to the ring and then Telea rebuilds a smooth gradient, and
     * only art, a line, screentone or a mask less than 90 % inside its balloon
     * reaches the model. Pieces are retried on their own ring, so a stray
     * fragment on other paper is not dragged into the model with its neighbour.
     */
    private fun fillTiers(
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        boxes: List<Box>,
        angles: List<Float>,
        bubbles: List<List<Pt>>,
        panels: List<Box>,
        overlayPixels: IntArray,
        onProgress: (Float) -> Unit = {},
    ) {
        val labels = labelAll(maskBits, width, height)
        var colors = 0
        var smooth = 0
        val total = labels.components.size.coerceAtLeast(1)
        for ((index, component) in labels.components.withIndex()) {
            onProgress(index.toFloat() / total)
            val pixels = pixelsOf(component, labels.labels, width)
            if (pixels.isEmpty()) continue
            val bubble = bubbleFor(pixels, bubbles, width)
            if (bubble != null && insideRatio(pixels, bubble, width) < TIER_INSIDE) continue
            val box = boxFor(pixels, boxes, width)
            val boxAngle = box?.let { angles.getOrElse(boxes.indexOf(it)) { 0f } } ?: 0f
            val panel = panelFor(pixels, panels, width)
            val ring = ringFor(pixels, maskBits, bubble, panel, width, height)
            if (ring.size < UNIFORM_MIN_PIXELS) continue
            val median = medianColor(ring, sourcePixels)
            if (allWithin(ring, sourcePixels, median, TIER_PLAIN)) {
                fillTier(
                    pixels,
                    box,
                    bubble,
                    boxAngle,
                    median,
                    sourcePixels,
                    maskBits,
                    width,
                    height,
                    overlayPixels,
                )
                colors++
                continue
            }
            when (val verdict = paper(ring, sourcePixels, width)) {
                is Verdict -> when (verdict.paper) {
                    Paper.Color -> {
                        fillTier(
                            pixels,
                            box,
                            bubble,
                            boxAngle,
                            verdict.color,
                            sourcePixels,
                            maskBits,
                            width,
                            height,
                            overlayPixels,
                        )
                        colors++
                    }

                    Paper.Smooth -> {
                        telea(
                            pixels,
                            sourcePixels,
                            maskBits,
                            width,
                            height,
                            overlayPixels,
                        )
                        smooth++
                    }

                    Paper.Art -> piecewise(
                        pixels,
                        bubble,
                        panel,
                        sourcePixels,
                        maskBits,
                        width,
                        height,
                        overlayPixels,
                    )

                    Paper.Unread -> Unit
                }
            }
        }
        if (colors > 0 || smooth > 0) {
            PipelineLog.line("inpaint: tiers filled $colors colour, $smooth smooth")
        }
    }

    /** Paints a component: its box whole inside a balloon, else only its mask. */
    private fun fillTier(
        pixels: IntArray,
        box: Box?,
        bubble: List<Pt>?,
        angle: Float,
        color: Int,
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        overlayPixels: IntArray,
    ) {
        if (box != null && bubble != null) {
            // A dialogue box is painted inside its balloon: the lettering mask
            // only, so a balloon line crossing the box (two balloons the model
            // merged into one region) is not painted over with the paper.
            fillBox(
                sourcePixels,
                overlayPixels,
                maskBits,
                width,
                height,
                box,
                FLAT_BOX_PAD,
                color,
                angle = angle,
                clip = bubble,
                onlyMasked = true,
            )
            return
        }
        for (index in pixels) {
            if (!maskBits[index]) continue
            overlayPixels[index] = color
            sourcePixels[index] = color
            maskBits[index] = false
        }
    }

    /**
     * Retries each connected piece of a component on its own ring. A piece on
     * plain paper fills; a piece on a smooth patch takes Telea; a piece that
     * meets a line or art stays for the model, without taking its neighbours
     * with it.
     */
    private fun piecewise(
        pixels: IntArray,
        bubble: List<Pt>?,
        panel: Box?,
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        overlayPixels: IntArray,
    ) {
        val left = (pixels.minOf { it % width }).coerceAtLeast(0)
        val right = (pixels.maxOf { it % width } + 1).coerceAtMost(width)
        val top = (pixels.minOf { it / width }).coerceAtLeast(0)
        val bottom = (pixels.maxOf { it / width } + 1).coerceAtMost(height)
        val bw = right - left
        val bh = bottom - top
        if (bw <= 0 || bh <= 0) return
        val local = BooleanArray(bw * bh)
        for (index in pixels) {
            val x = index % width - left
            val y = index / width - top
            if (x in 0 until bw && y in 0 until bh) local[y * bw + x] = true
        }
        val visited = BooleanArray(local.size)
        val stack = IntArray(local.size)
        for (start in local.indices) {
            if (!local[start] || visited[start]) continue
            var topStack = 0
            stack[topStack++] = start
            visited[start] = true
            val piece = ArrayList<Int>()
            while (topStack > 0) {
                val cell = stack[--topStack]
                val x = cell % bw
                val y = cell / bw
                piece += (top + y) * width + left + x
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny !in 0 until bh) continue
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        if (nx !in 0 until bw) continue
                        val n = ny * bw + nx
                        if (local[n] && !visited[n]) {
                            visited[n] = true
                            stack[topStack++] = n
                        }
                    }
                }
            }
            val piecePixels = piece.toIntArray()
            val ring = ringFor(piecePixels, maskBits, bubble, panel, width, height)
            if (ring.size < UNIFORM_MIN_PIXELS) continue
            val median = medianColor(ring, sourcePixels)
            if (allWithin(ring, sourcePixels, median, TIER_PLAIN)) {
                paintMask(piecePixels, median, sourcePixels, maskBits, overlayPixels)
                continue
            }
            when (val verdict = paper(ring, sourcePixels, width)) {
                is Verdict -> when (verdict.paper) {
                    Paper.Color -> paintMask(
                        piecePixels,
                        verdict.color,
                        sourcePixels,
                        maskBits,
                        overlayPixels,
                    )

                    Paper.Smooth -> telea(
                        piecePixels,
                        sourcePixels,
                        maskBits,
                        width,
                        height,
                        overlayPixels,
                    )

                    Paper.Art, Paper.Unread -> Unit
                }
            }
        }
    }

    private fun paintMask(
        pixels: IntArray,
        color: Int,
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        overlayPixels: IntArray,
    ) {
        for (index in pixels) {
            if (!maskBits[index]) continue
            overlayPixels[index] = color
            sourcePixels[index] = color
            maskBits[index] = false
        }
    }

    /** What the ring just outside a lettering says it lies on. */
    private fun paper(ring: IntArray, sourcePixels: IntArray, width: Int): Verdict {
        if (ring.size < UNIFORM_MIN_PIXELS) return Verdict(Paper.Unread)
        val median = medianColor(ring, sourcePixels)
        val plain = stray(ring, sourcePixels, width) { _, _, out -> channel(median, out) }
        if (plain.mean < TIER_MEAN && plain.most <= TIER_LINE) {
            return Verdict(Paper.Color, median)
        }
        val plane = Plane.fit(ring, sourcePixels, width)
        val smooth = stray(ring, sourcePixels, width) { x, y, out -> plane.at(x, y, out) }
        if (smooth.mean < TIER_MEAN && smooth.most <= TIER_LINE) {
            return Verdict(Paper.Smooth)
        }
        return Verdict(Paper.Art)
    }

    /** The per-channel median of a ring. */
    private fun medianColor(ring: IntArray, sourcePixels: IntArray): Int {
        val reds = IntArray(ring.size) { Color.red(sourcePixels[ring[it]]) }
        val greens = IntArray(ring.size) { Color.green(sourcePixels[ring[it]]) }
        val blues = IntArray(ring.size) { Color.blue(sourcePixels[ring[it]]) }
        reds.sort()
        greens.sort()
        blues.sort()
        val middle = ring.size / 2
        return Color.rgb(reds[middle], greens[middle], blues[middle]) or (0xFF shl 24)
    }

    /** Every ring pixel in every channel is within [distance] of [color]. */
    private fun allWithin(ring: IntArray, sourcePixels: IntArray, color: Int, distance: Int): Boolean {
        val red = Color.red(color)
        val green = Color.green(color)
        val blue = Color.blue(color)
        for (index in ring) {
            val pixel = sourcePixels[index]
            if (abs(Color.red(pixel) - red) > distance) return false
            if (abs(Color.green(pixel) - green) > distance) return false
            if (abs(Color.blue(pixel) - blue) > distance) return false
        }
        return true
    }

    private data class Stray(val mean: Double, val most: Double)

    private fun stray(
        ring: IntArray,
        sourcePixels: IntArray,
        width: Int,
        fit: (Int, Int, DoubleArray) -> Unit,
    ): Stray {
        val sums = DoubleArray(3)
        // One scratch array for the whole ring: this runs per component, and
        // a DoubleArray per pixel was the largest allocation in the tier pass.
        val fitted = DoubleArray(3)
        var most = 0.0
        for (index in ring) {
            val pixel = sourcePixels[index]
            fit(index % width, index / width, fitted)
            for (channel in 0..2) {
                val value = when (channel) {
                    0 -> Color.red(pixel)
                    1 -> Color.green(pixel)
                    else -> Color.blue(pixel)
                }
                val difference = abs(value - fitted[channel])
                sums[channel] += difference
                if (difference > most) most = difference
            }
        }
        val mean = sums.maxOrNull()?.div(ring.size) ?: 0.0
        return Stray(mean, most)
    }

    private fun channel(color: Int, out: DoubleArray) {
        out[0] = Color.red(color).toDouble()
        out[1] = Color.green(color).toDouble()
        out[2] = Color.blue(color).toDouble()
    }

    /**
     * A least-squares plane through each channel of a ring, about its centre.
     */
    private class Plane(
        private val centreX: Double,
        private val centreY: Double,
        private val channels: Array<DoubleArray>,
    ) {
        fun at(x: Int, y: Int, out: DoubleArray) {
            val dx = x.toDouble() - centreX
            val dy = y.toDouble() - centreY
            for (channel in 0..2) {
                out[channel] = channels[channel][0] + channels[channel][1] * dx + channels[channel][2] * dy
            }
        }

        companion object {
            fun fit(ring: IntArray, sourcePixels: IntArray, width: Int): Plane {
                var sumX = 0.0
                var sumY = 0.0
                for (index in ring) {
                    sumX += (index % width).toDouble()
                    sumY += (index / width).toDouble()
                }
                val count = ring.size.toDouble().coerceAtLeast(1.0)
                val centreX = sumX / count
                val centreY = sumY / count
                var xx = 0.0
                var xy = 0.0
                var yy = 0.0
                val sums = Array(3) { DoubleArray(3) }
                for (index in ring) {
                    val dx = (index % width).toDouble() - centreX
                    val dy = (index / width).toDouble() - centreY
                    xx += dx * dx
                    xy += dx * dy
                    yy += dy * dy
                    val pixel = sourcePixels[index]
                    val red = Color.red(pixel).toDouble()
                    val green = Color.green(pixel).toDouble()
                    val blue = Color.blue(pixel).toDouble()
                    sums[0][0] += red
                    sums[0][1] += red * dx
                    sums[0][2] += red * dy
                    sums[1][0] += green
                    sums[1][1] += green * dx
                    sums[1][2] += green * dy
                    sums[2][0] += blue
                    sums[2][1] += blue * dx
                    sums[2][2] += blue * dy
                }
                val det = xx * yy - xy * xy
                val channels = Array(3) { channel ->
                    val sum = sums[channel]
                    if (abs(det) < 1e-12) {
                        doubleArrayOf(sum[0] / count, 0.0, 0.0)
                    } else {
                        doubleArrayOf(
                            sum[0] / count,
                            (sum[1] * yy - sum[2] * xy) / det,
                            (sum[2] * xx - sum[1] * xy) / det,
                        )
                    }
                }
                return Plane(centreX, centreY, channels)
            }
        }
    }

    /** The pixels of one component. */
    private fun pixelsOf(component: Component, labels: IntArray, width: Int): IntArray {
        val result = IntArray(component.count)
        var at = 0
        for (y in component.top until component.bottom) {
            for (x in component.left until component.right) {
                val index = y * width + x
                if (labels[index] == component.label) result[at++] = index
            }
        }
        return if (at == result.size) result else result.copyOf(at)
    }

    /**
     * The ring four pixels out from [pixels], inside the balloon or panel and
     * away from the balloon's line, excluding every masked pixel.
     */
    private fun ringFor(
        pixels: IntArray,
        maskBits: BooleanArray,
        bubble: List<Pt>?,
        panel: Box?,
        width: Int,
        height: Int,
    ): IntArray {
        if (pixels.isEmpty()) return IntArray(0)
        var minX = width
        var minY = height
        var maxX = 0
        var maxY = 0
        for (index in pixels) {
            val x = index % width
            val y = index / width
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
        }
        val left = (minX - TIER_RING).coerceAtLeast(0)
        val top = (minY - TIER_RING).coerceAtLeast(0)
        val right = (maxX + TIER_RING + 1).coerceAtMost(width)
        val bottom = (maxY + TIER_RING + 1).coerceAtMost(height)
        val bw = right - left
        val bh = bottom - top
        if (bw <= 0 || bh <= 0) return IntArray(0)
        val near = BooleanArray(bw * bh)
        for (index in pixels) {
            val x = index % width
            val y = index / width
            for (ny in (y - TIER_RING)..(y + TIER_RING)) {
                if (ny !in top until bottom) continue
                for (nx in (x - TIER_RING)..(x + TIER_RING)) {
                    if (nx !in left until right) continue
                    near[(ny - top) * bw + (nx - left)] = true
                }
            }
        }
        val result = ArrayList<Int>(64)
        for (y in top until bottom) {
            for (x in left until right) {
                if (!near[(y - top) * bw + (x - left)]) continue
                val index = y * width + x
                if (maskBits[index]) continue
                if (!reach(x, y, bubble, panel)) continue
                result += index
            }
        }
        return result.toIntArray()
    }

    private fun reach(x: Int, y: Int, bubble: List<Pt>?, panel: Box?): Boolean {
        if (bubble != null) {
            val px = x + 0.5f
            val py = y + 0.5f
            if (!Polygons.contains(bubble, px, py)) return false
            return Polygons.edgeDistanceSquared(bubble, px, py) >= TIER_EDGE * TIER_EDGE
        }
        if (panel != null) return panel.contains(x + 0.5f, y + 0.5f)
        return true
    }

    /** The smallest balloon that holds the component's centre. */
    private fun bubbleFor(pixels: IntArray, bubbles: List<List<Pt>>, width: Int): List<Pt>? {
        val centre = centreOf(pixels, width)
        return bubbles
            .filter { it.size >= 3 && Polygons.contains(it, centre.first, centre.second) }
            .minByOrNull { Polygons.area(Polygons.bounds(it)) }
    }

    private fun panelFor(pixels: IntArray, panels: List<Box>, width: Int): Box? {
        val centre = centreOf(pixels, width)
        return panels
            .filter { it.contains(centre.first, centre.second) }
            .minByOrNull { it.width * it.height }
    }

    private fun boxFor(pixels: IntArray, boxes: List<Box>, width: Int): Box? {
        val centre = centreOf(pixels, width)
        boxes.firstOrNull { it.contains(centre.first, centre.second) }?.let { return it }
        var best: Box? = null
        var bestIou = 0.3f
        val left = (pixels.minOf { it % width }).toFloat()
        val top = (pixels.minOf { it / width }).toFloat()
        val right = (pixels.maxOf { it % width } + 1).toFloat()
        val bottom = (pixels.maxOf { it / width } + 1).toFloat()
        val bounds = Box(left, top, right, bottom)
        for (box in boxes) {
            val iou = Polygons.iou(box, bounds)
            if (iou > bestIou) {
                best = box
                bestIou = iou
            }
        }
        return best
    }

    private fun centreOf(pixels: IntArray, width: Int): Pair<Float, Float> {
        var sumX = 0L
        var sumY = 0L
        for (index in pixels) {
            sumX += index % width
            sumY += index / width
        }
        val count = pixels.size.coerceAtLeast(1)
        return (sumX.toFloat() / count + 0.5f) to (sumY.toFloat() / count + 0.5f)
    }

    /** The share of a component inside its balloon. */
    private fun insideRatio(pixels: IntArray, bubble: List<Pt>, width: Int): Double {
        var inside = 0
        for (index in pixels) {
            if (Polygons.contains(bubble, (index % width) + 0.5f, (index / width) + 0.5f)) {
                inside++
            }
        }
        return inside.toDouble() / pixels.size.coerceAtLeast(1)
    }

    /** Telea over a component, with every other masked pixel held out. */
    private fun telea(
        pixels: IntArray,
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        width: Int,
        height: Int,
        overlayPixels: IntArray,
    ) {
        var minX = width
        var minY = height
        var maxX = 0
        var maxY = 0
        for (index in pixels) {
            val x = index % width
            val y = index / width
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
        }
        val left = (minX - TELEA_RADIUS - 1).coerceAtLeast(0)
        val top = (minY - TELEA_RADIUS - 1).coerceAtLeast(0)
        val right = (maxX + TELEA_RADIUS + 2).coerceAtMost(width)
        val bottom = (maxY + TELEA_RADIUS + 2).coerceAtMost(height)
        val ww = right - left
        val hh = bottom - top
        if (ww <= 0 || hh <= 0) return
        val crop = IntArray(ww * hh)
        val holes = BooleanArray(ww * hh)
        for (y in 0 until hh) {
            for (x in 0 until ww) {
                val index = (top + y) * width + left + x
                crop[y * ww + x] = sourcePixels[index]
                holes[y * ww + x] = maskBits[index]
            }
        }
        val filled = Telea.inpaint(crop, ww, hh, holes, TELEA_RADIUS)
        for (index in pixels) {
            if (!maskBits[index]) continue
            val x = index % width - left
            val y = index / width - top
            if (x !in 0 until ww || y !in 0 until hh) continue
            val color = filled[y * ww + x] or (0xFF shl 24)
            overlayPixels[index] = color
            sourcePixels[index] = color
            maskBits[index] = false
        }
    }

    fun close() {
        runCatching { session?.close() }
        session = null
        environment = null
    }

    private companion object {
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
        /**
         * A sample pixel this far from the median is not paper noise. The share
         * of such pixels is what separates paper from a sparse screentone: dots
         * can be under 10 % of a sample and invisible to the median and its
         * 90th percentile.
         */
        const val FLAT_OUTLIER_DELTA = 32
        /** More non-paper pixels than this share and the sample is a texture. */
        const val FLAT_OUTLIER_SHARE = 0.03
        /**
         * The box pass is stricter than the balloon pass. A balloon's sample
         * includes its own interior line (18.jpg's two touching balloons), which
         * can be 2-3 % of the sample; a text box's ring should be paper, and
         * anything textured there is the "word over a background" case that must
         * not be flat-filled. Measured on 18.jpg: paper boxes 0.0-0.5 %, the
         * 踏む label over tone 2.8 %.
         */
        const val FLAT_BOX_OUTLIER_SHARE = 0.01
        /**
         * How much of a dense text box is sampled as its paper: the brightest
         * third. Dense lettering covers most of its box, so the paper is what is
         * left at the top of the luma range, and a third is a large enough
         * sample to be flat when it really is paper.
         */
        const val PAPER_SHARE = 34
        /**
         * A pixel this dark is lettering. The paper fill only runs on a box that
         * holds a quarter of them, so a smooth gradient — which has a bright end
         * and no ink — is left to the plane fit.
         */
        const val LETTERING_LUMA = 96
        /** How far a text box's claim reaches beyond itself when a page mask is trimmed. */
        const val MASK_BOX_PAD = 4
        /** A flat box is filled this many pixels beyond its edge. */
        const val FLAT_BOX_PAD = 2
        /**
         * A clipped fill stops this far inside the balloon's outline, so the
         * line itself survives; the same idea as `TextMask.build`'s margin.
         */
        const val CLIP_EDGE = 2f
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

        // 0.102's fill tiers.
        /** How far past the grown mask the ring is read. */
        const val TIER_RING = 4
        /** How far inside a balloon's outline its paper is read. */
        const val TIER_EDGE = 3
        /** Every ring pixel this close to the median is one colour. */
        const val TIER_PLAIN = 16
        /** A ring's mean deviation that still counts as one colour or a plane. */
        const val TIER_MEAN = 10.0
        /** A ring pixel this far from its fit is a line or art. */
        const val TIER_LINE = 64.0
        /** The share of a lettering's mask that must lie inside its balloon. */
        const val TIER_INSIDE = 0.9
        /** How far Telea reads known pixels around each one it fills. */
        const val TELEA_RADIUS = 5
    }
}
