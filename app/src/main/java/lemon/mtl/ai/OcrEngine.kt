package lemon.mtl.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import lemon.mtl.model.Box
import lemon.mtl.model.ModelLibrary
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Hayai OCR v2.7 through ONNX Runtime.
 *
 * The ONNX export is two dynamic graphs: `hayai_prefill` runs the SigLIP2 NaFlex
 * vision tower once per bubble, then `hayai_decode` repeats one token at a time
 * with a KV cache. The quantised variants (INT4 prefill + INT8 decode by
 * default) are selected in Settings → Pipeline; the decoder deliberately stays
 * on CPU because an autoregressive loop is launch-latency bound.
 *
 * The crop is not squashed to a square. The NaFlex policy picks a patch budget
 * from the crop's aspect ratio, resizes to a multiple of 16 px, and builds
 * 16×16×3 patches; the position table is area-resampled to the same grid. The
 * tokenizer is the model's own `tokenizer.json`, read with the same byte-level
 * BPE decoder the old TFLite export used.
 */
class OcrEngine(
    private val context: Context,
    private val spec: ModelLibrary.ModelSpec,
    private val threads: Int,
    private val hardware: Boolean,
) {

    data class Result(val text: String, val millis: Long)

    private var fillHolder: Hardware.Holder? = null
    private var decodeHolder: Hardware.Holder? = null
    private val vocabulary by lazy { loadVocabulary() }
    private var posSide = 0
    private var posDim = 0
    private var posGrid = FloatArray(0)

    private fun prefill(): Hardware.Holder {
        fillHolder?.let { return it }
        val model = ModelLibrary.fileNamed(spec, "prefill")
            ?: error("${spec.display}: prefill graph is not downloaded")
        return Hardware.Holder(context, model, "ocr_encoder", threads, hardware).also { fillHolder = it }
    }

    private fun decode(): Hardware.Holder {
        decodeHolder?.let { return it }
        val model = ModelLibrary.fileNamed(spec, "decode")
            ?: error("${spec.display}: decode graph is not downloaded")
        // CPU only: the token loop is launch-latency bound.
        return Hardware.Holder(context, model, "ocr_decoder", threads, auto = false).also { decodeHolder = it }
    }

    suspend fun recognize(source: Bitmap, box: Box): Result = withContext(Dispatchers.Default) {
        val started = System.currentTimeMillis()
        val accelerated = prefill().session().accelerated
        try {
            recognizeOnce(source, box, started)
        } catch (t: Throwable) {
            if (!accelerated) throw t
            Hardware.disable("ocr_encoder", "runtime: ${t.message}")
            fillHolder?.close()
            fillHolder = null
            PipelineLog.line("ocr: prefill failed on NNAPI, retrying on CPU — ${t.message}")
            recognizeOnce(source, box, started)
        }
    }

    private fun recognizeOnce(source: Bitmap, box: Box, started: Long): Result {
        val crop = crop(source, box)
        val maxPatches = selectMaxPatches(crop.height, crop.width)
        val target = naflexTargetSize(crop.height, crop.width, maxPatches)
        val th = target[0]
        val tw = target[1]
        val nh = target[2]
        val nw = target[3]
        val count = nh * nw
        val nKeep = max(8, ((count + 7) / 8) * 8)

        val scaled = Bitmap.createScaledBitmap(crop, tw, th, true)
        val pixels = IntArray(tw * th)
        scaled.getPixels(pixels, 0, tw, 0, 0, tw, th)
        if (scaled !== crop) scaled.recycle()

        val pixelValues = FloatArray(nKeep * PATCH_DIM)
        for (py in 0 until nh) {
            for (px in 0 until nw) {
                var cursor = (py * nw + px) * PATCH_DIM
                for (y in 0 until PATCH_SIZE) {
                    val row = (py * PATCH_SIZE + y) * tw + px * PATCH_SIZE
                    for (x in 0 until PATCH_SIZE) {
                        val color = pixels[row + x]
                        pixelValues[cursor++] = Color.red(color) / 255f * 2f - 1f
                        pixelValues[cursor++] = Color.green(color) / 255f * 2f - 1f
                        pixelValues[cursor++] = Color.blue(color) / 255f * 2f - 1f
                    }
                }
            }
        }

        ensurePositions()
        val positional = posEmbeds(nh, nw)
        val posValues = FloatArray(nKeep * PATCH_DIM)
        System.arraycopy(positional, 0, posValues, 0, positional.size)

        val lVis = ((nh + 1) / 2) * ((nw + 1) / 2)
        val lVisArange = LongArray(lVis) { it.toLong() }
        val env = OrtEnvironment.getEnvironment()
        val fill = prefill().session().session
        val decodeSession = decode().session().session

        val tensors = ArrayList<OnnxTensor>(5)
        var prefill: OrtSession.Result? = null
        var last: OrtSession.Result? = null
        try {
            tensors += OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(pixelValues),
                longArrayOf(1, nKeep.toLong(), PATCH_DIM.toLong()),
            )
            tensors += OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(posValues),
                longArrayOf(1, nKeep.toLong(), PATCH_DIM.toLong()),
            )
            tensors += OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(longArrayOf(nh.toLong(), nw.toLong())),
                longArrayOf(1, 2),
            )
            tensors += OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(longArrayOf(BOS)),
                longArrayOf(1, 1),
            )
            tensors += OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(lVisArange),
                longArrayOf(lVis.toLong()),
            )

            prefill = fill.run(
                mapOf(
                    "pixel_values" to tensors[0],
                    "pos_embeds" to tensors[1],
                    "spatial_shapes" to tensors[2],
                    "bos_ids" to tensors[3],
                    "l_vis_arange" to tensors[4],
                ),
            )
            for (tensor in tensors) runCatching { tensor.close() }
            tensors.clear()
            if (prefill().session().accelerated) Hardware.runOk("ocr_encoder")

            var next = argmax((prefill.get("logits").get() as OnnxTensor).floatBuffer, VOCAB_SIZE)
            val visible = (prefill.get("vis_valid").get() as OnnxTensor).longBuffer
            var mask = LongArray(lVis + 1)
            for (index in 0 until lVis) mask[index] = visible.get(index)
            mask[lVis] = 1L
            var kCache = prefill.get("k_cache").get() as OnnxTensor
            var vCache = prefill.get("v_cache").get() as OnnxTensor
            last = prefill

            val pieces = ArrayList<String>()
            var step = 1
            while (step < MAX_TOKENS && next != EOS && next != PAD) {
                val ids = OnnxTensor.createTensor(
                    env,
                    LongBuffer.wrap(longArrayOf(next.toLong())),
                    longArrayOf(1, 1),
                )
                val maskTensor = OnnxTensor.createTensor(
                    env,
                    LongBuffer.wrap(mask),
                    longArrayOf(1, mask.size.toLong()),
                )
                val position = OnnxTensor.createTensor(
                    env,
                    LongBuffer.wrap(longArrayOf(step.toLong())),
                    longArrayOf(1),
                )
                val output = try {
                    decodeSession.run(
                        mapOf(
                            "input_ids" to ids,
                            "past_attention_mask" to maskTensor,
                            "position_id" to position,
                            "k_cache_in" to kCache,
                            "v_cache_in" to vCache,
                        ),
                    )
                } finally {
                    runCatching { ids.close() }
                    runCatching { maskTensor.close() }
                    runCatching { position.close() }
                }

                next = argmax((output.get("logits").get() as OnnxTensor).floatBuffer, VOCAB_SIZE)
                if (next != EOS && next != PAD) pieces += vocabulary.getOrNull(next).orEmpty()
                val grown = LongArray(mask.size + 1)
                System.arraycopy(mask, 0, grown, 0, mask.size)
                grown[mask.size] = 1L
                mask = grown

                val previous = last
                last = output
                kCache = output.get("k_cache_out").get() as OnnxTensor
                vCache = output.get("v_cache_out").get() as OnnxTensor
                if (previous !== prefill) runCatching { previous?.close() }
                step++
            }

            val text = cleanup(byteLevelDecode(pieces))
            PipelineLog.line(
                "ocr ${crop.width}x${crop.height} grid=${nh}x$nw backend=${prefill().backend} " +
                    "${pieces.size} tokens -> '$text'",
            )
            return Result(text, System.currentTimeMillis() - started)
        } finally {
            for (tensor in tensors) runCatching { tensor.close() }
            runCatching { last?.close() }
            if (last !== prefill) runCatching { prefill?.close() }
            if (crop !== source) crop.recycle()
        }
    }

    // ---- NaFlex preprocessing ---------------------------------------------

    /**
     * The patch budget the model was tuned for, from the crop's aspect ratio.
     * A direct port of `_select_best_max_patches` in the model's inference
     * script; the thresholds are part of the checkpoint's behaviour.
     */
    private fun selectMaxPatches(height: Int, width: Int): Int {
        fun info(maxPatches: Int): Triple<Int, Float, Int> {
            val size = naflexTargetSize(height, width, maxPatches)
            val th = size[0]
            val tw = size[1]
            val nh = size[2]
            val nw = size[3]
            val visible = ((nh + 1) / 2) * ((nw + 1) / 2)
            val scale = min(
                th.toFloat() / max(1, height),
                tw.toFloat() / max(1, width),
            )
            return Triple(nh * nw, scale, visible)
        }

        val (n128, s128, _) = info(128)
        val (n192, s192, _) = info(192)
        val (n256, s256, _) = info(256)
        val (n384, _, _) = info(384)
        if (n128 == n384) return 128

        val hSafe = max(1, height)
        val wSafe = max(1, width)
        val aspect = max(hSafe, wSafe).toFloat() / min(hSafe, wSafe)
        val wOverH = wSafe.toFloat() / hSafe
        val isSquare = wOverH in 0.77f..1.30f
        val isHorizontal = wOverH > 1.30f

        if (!isSquare) {
            if (!isHorizontal && s128 >= 1.65f && aspect < 3.8f) return 128
            if (isHorizontal && s128 >= 2.35f && aspect < 3.2f) return 128
        }
        if (n384 > n256) {
            if (s256 < 1.28f ||
                (isSquare && s256 < 2.20f) ||
                (isHorizontal && s256 < 1.45f) ||
                (aspect >= 3.8f && s256 < 1.75f) ||
                (aspect >= 5.0f && s256 < 2.20f)
            ) {
                return 384
            }
        }
        if (n192 == n128) return 128
        if (n256 == n192) return 192
        if (!isSquare) {
            if (!isHorizontal && s192 >= 1.55f && aspect < 3.6f) return 192
            if (isHorizontal && s192 >= 1.85f && aspect < 3.0f) return 192
        }
        return 256
    }

    /** Returns [th, tw, nh, nw] for [maxPatches], a port of `_naflex_target_size`. */
    private fun naflexTargetSize(height: Int, width: Int, maxPatches: Int): IntArray {
        fun sizeFor(scale: Float): Pair<Int, Int> {
            val th = max(PATCH_SIZE, ceil(height * scale / PATCH_SIZE).toInt() * PATCH_SIZE)
            val tw = max(PATCH_SIZE, ceil(width * scale / PATCH_SIZE).toInt() * PATCH_SIZE)
            return th to tw
        }
        var low = 1e-5f
        var high = MAX_SCALE
        repeat(64) {
            if (high - low < 1e-5f) return@repeat
            val scale = 0.5f * (low + high)
            val (th, tw) = sizeFor(scale)
            if ((th / PATCH_SIZE) * (tw / PATCH_SIZE) <= maxPatches) low = scale else high = scale
        }
        var (th, tw) = sizeFor(low)
        var nh = th / PATCH_SIZE
        var nw = tw / PATCH_SIZE
        if (nh * nw < MIN_PATCHES) {
            var small = low
            var large = 100f
            val target = min(MIN_PATCHES, maxPatches)
            repeat(64) {
                if (large - small < 1e-5f) return@repeat
                val scale = 0.5f * (small + large)
                val (h, w) = sizeFor(scale)
                if ((h / PATCH_SIZE) * (w / PATCH_SIZE) <= target) small = scale else large = scale
            }
            val resized = sizeFor(small)
            th = resized.first
            tw = resized.second
            nh = th / PATCH_SIZE
            nw = tw / PATCH_SIZE
        }
        return intArrayOf(th, tw, nh, nw)
    }

    private fun ensurePositions() {
        if (posGrid.isNotEmpty()) return
        val file = ModelLibrary.fileNamed(spec, "pos_embedding")
            ?: error("${spec.display}: position table is not downloaded")
        val bytes = file.readBytes()
        require(bytes.size > 12)
        val major = bytes[6].toInt() and 0xFF
        val headerStart: Int
        val headerLength: Int
        if (major == 1) {
            headerLength = (bytes[8].toInt() and 0xFF) or ((bytes[9].toInt() and 0xFF) shl 8)
            headerStart = 10
        } else {
            headerLength = (bytes[8].toInt() and 0xFF) or
                ((bytes[9].toInt() and 0xFF) shl 8) or
                ((bytes[10].toInt() and 0xFF) shl 16) or
                ((bytes[11].toInt() and 0xFF) shl 24)
            headerStart = 12
        }
        val header = String(bytes, headerStart, headerLength, Charsets.US_ASCII)
        val shape = Regex("\\(([^)]*)\\)").find(header)?.groupValues?.getOrNull(1)
            ?.split(',')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty()
        require(shape.isNotEmpty()) { "Position table has no shape" }
        val dataStart = headerStart + headerLength
        val values = FloatArray((bytes.size - dataStart) / 4)
        ByteBuffer.wrap(bytes, dataStart, bytes.size - dataStart)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asFloatBuffer()
            .get(values)
        posSide = sqrt(shape[0].toFloat()).roundToInt()
        posDim = values.size / (posSide * posSide)
        posGrid = values
        PipelineLog.line("ocr: position table ${posSide}x$posSide x $posDim")
    }

    /** Area-resample the 16×16 position table to the crop's [nh]×[nw] grid. */
    private fun posEmbeds(nh: Int, nw: Int): FloatArray {
        val wh = areaWeights(nh, posSide)
        val ww = areaWeights(nw, posSide)
        val temporary = FloatArray(posSide * nw * posDim)
        for (h in 0 until posSide) {
            for (j in 0 until nw) {
                val outBase = (h * nw + j) * posDim
                for (w in 0 until posSide) {
                    val weight = ww[j][w]
                    if (weight == 0f) continue
                    val gridBase = (h * posSide + w) * posDim
                    for (d in 0 until posDim) {
                        temporary[outBase + d] += weight * posGrid[gridBase + d]
                    }
                }
            }
        }
        val out = FloatArray(nh * nw * posDim)
        for (i in 0 until nh) {
            for (j in 0 until nw) {
                val outBase = (i * nw + j) * posDim
                for (h in 0 until posSide) {
                    val weight = wh[i][h]
                    if (weight == 0f) continue
                    val tempBase = (h * nw + j) * posDim
                    for (d in 0 until posDim) {
                        out[outBase + d] += weight * temporary[tempBase + d]
                    }
                }
            }
        }
        return out
    }

    private fun areaWeights(outSize: Int, inSize: Int): Array<FloatArray> {
        val scale = inSize.toFloat() / outSize
        val inverse = if (scale > 1f) 1f / scale else 1f
        return Array(outSize) { out ->
            val center = scale * (out + 0.5f)
            val weights = FloatArray(inSize) { input ->
                max(0f, 1f - abs((input + 0.5f) - center) * inverse)
            }
            val sum = weights.sum().coerceAtLeast(1e-12f)
            FloatArray(inSize) { weights[it] / sum }
        }
    }

    // ---- crop and tokens ---------------------------------------------------

    /** Crop with a 2 px ring so descenders and furigana are not clipped. */
    private fun crop(source: Bitmap, box: Box): Bitmap {
        val left = (box.left - 2f).toInt().coerceIn(0, source.width - 1)
        val top = (box.top - 2f).toInt().coerceIn(0, source.height - 1)
        val right = (box.right + 2f).toInt().coerceIn(left + 1, source.width)
        val bottom = (box.bottom + 2f).toInt().coerceIn(top + 1, source.height)
        return Bitmap.createBitmap(source, left, top, right - left, bottom - top)
    }

    private fun argmax(buffer: FloatBuffer, size: Int): Int {
        var best = 0
        var score = Float.NEGATIVE_INFINITY
        for (index in 0 until size) {
            val value = buffer.get(index)
            if (value > score) {
                score = value
                best = index
            }
        }
        return best
    }

    private fun loadVocabulary(): List<String> {
        val file = ModelLibrary.fileNamed(spec, "tokenizer")
            ?: error("${spec.display}: tokenizer is not downloaded")
        val json = Json { ignoreUnknownKeys = true }
        val root = json.parseToJsonElement(file.readText()) as JsonObject
        val model = root["model"] as JsonObject
        val vocab = model["vocab"] as JsonObject
        val result = MutableList(VOCAB_SIZE) { "" }
        vocab.entries.forEach { (token, value) ->
            val id = (value as? JsonPrimitive)?.content?.toIntOrNull() ?: return@forEach
            if (id in result.indices) result[id] = token
        }
        return result
    }

    /** Byte-level BPE stores GPT-2's unicode stand-ins for bytes. */
    private fun byteLevelDecode(pieces: List<String>): String {
        val bytes = ByteArrayOutputStream()
        for (piece in pieces) {
            for (char in piece) {
                val byte = UNICODE_TO_BYTE[char]
                if (byte != null) bytes.write(byte)
            }
        }
        return bytes.toByteArray().toString(Charsets.UTF_8).trim()
    }

    private fun cleanup(text: String): String {
        val stripped = text.trim()
        val placeholders = setOf('☐', '□', '▢', '▣')
        if (stripped.length >= 2 && stripped.all { it in placeholders }) return "…"
        return stripped
    }

    fun close() {
        fillHolder?.close()
        decodeHolder?.close()
        fillHolder = null
        decodeHolder = null
    }

    private companion object {
        const val PATCH_SIZE = 16
        const val PATCH_DIM = PATCH_SIZE * PATCH_SIZE * 3
        const val MIN_PATCHES = 64
        const val MAX_SCALE = 4f
        const val MAX_TOKENS = 48
        const val VOCAB_SIZE = 16004

        const val BOS = 16001L
        const val EOS = 16002
        const val PAD = 16000

        val UNICODE_TO_BYTE: Map<Char, Int> = buildMap {
            var offset = 0
            for (byte in 0..255) {
                val code = if (byte in 33..126 || byte in 161..172 || byte in 174..255) {
                    byte
                } else {
                    256 + offset++
                }
                put(code.toChar(), byte)
            }
        }
    }
}

object PipelineLog {
    private val lines = ArrayDeque<String>()

    fun line(message: String) {
        synchronized(lines) {
            lines.addLast(message)
            while (lines.size > 200) lines.removeFirst()
        }
        android.util.Log.d("LemonMTL", message)
    }

    fun snapshot(): List<String> = synchronized(lines) { lines.toList() }
}
