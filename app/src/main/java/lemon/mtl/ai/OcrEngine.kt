package lemon.mtl.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import lemon.mtl.model.Box
import java.io.ByteArrayOutputStream

/**
 * Hayai OCR, split into the two graphs the export produces: the vision tower
 * runs once per bubble, then only the text decoder repeats per token.
 *
 * Crop handling follows koharu: the detected box is cut out of the page, then
 * padded to a square without distorting the glyphs (letterbox, edge colour) and
 * scaled to the 16×16 patch grid the model was exported for.
 */
class OcrEngine(private val context: Context, private val threads: Int) {

    data class Result(val text: String, val millis: Long)

    private var patchifier: Interpreter? = null
    private var encoder: Interpreter? = null
    private var decoder: Interpreter? = null
    private val vocabulary by lazy { loadVocabulary() }

    private var patchBuffer: Array<Array<FloatArray>>? = null
    private var stateBuffer: Array<Array<Array<FloatArray>>>? = null
    private var tokenBuffer: Array<LongArray>? = null
    private var logitsBuffer: Array<Array<FloatArray>>? = null
    private var stateSlot = 0
    private var tokenSlot = 1

    private fun ensureModels() {
        if (patchifier != null && encoder != null && decoder != null) return
        patchifier = ModelLoader.open(context, "ocr_patchifier.tflite", threads)
        encoder = ModelLoader.open(context, "ocr_encoder.tflite", threads)
        decoder = ModelLoader.open(context, "ocr_textdecoder.tflite", threads)
        indexDecoderInputs(decoder!!)
        patchBuffer = Array(1) { Array(PATCHES) { FloatArray(PATCH_DIM) } }
        stateBuffer = Array(1) { Array(DEPTHS) { Array(PATCHES) { FloatArray(PATCH_DIM) } } }
        tokenBuffer = Array(1) { LongArray(TEXT_LENGTH) }
        logitsBuffer = Array(1) { Array(TEXT_LENGTH) { FloatArray(VOCAB_SIZE) } }
    }

    suspend fun recognize(source: Bitmap, box: Box): Result = withContext(Dispatchers.Default) {
        val started = System.currentTimeMillis()
        ensureModels()

        val crop = crop(source, box)
        val pixels = squarePixels(crop, PATCH_PIXELS)

        @Suppress("UNCHECKED_CAST")
        val imageInput = Array(1) { Array(PATCH_PIXELS) { Array(PATCH_PIXELS) { FloatArray(3) } } }
        for (y in 0 until PATCH_PIXELS) {
            for (x in 0 until PATCH_PIXELS) {
                val color = pixels[y * PATCH_PIXELS + x]
                val target = imageInput[0][y][x]
                target[0] = Color.red(color).toFloat()
                target[1] = Color.green(color).toFloat()
                target[2] = Color.blue(color).toFloat()
            }
        }

        val patches = patchBuffer!!
        patchifier!!.runForMultipleInputsOutputs(
            arrayOf<Any>(imageInput),
            hashMapOf<Int, Any>(0 to patches),
        )

        val states = stateBuffer!!
        val encoderStarted = System.currentTimeMillis()
        encoder!!.runForMultipleInputsOutputs(arrayOf<Any>(patches), hashMapOf<Int, Any>(0 to states))
        val encoderMs = System.currentTimeMillis() - encoderStarted

        val tokens = tokenBuffer!!
        tokens[0].fill(0L)
        tokens[0][0] = BOS
        val pieces = ArrayList<String>()
        val decodeStarted = System.currentTimeMillis()
        for (step in 0 until MAX_TOKENS) {
            runDecoder(states, tokens)
            val row = logitsBuffer!![0][step]
            var bestIndex = 0
            var bestScore = Float.NEGATIVE_INFINITY
            for (index in row.indices) {
                if (row[index] > bestScore) {
                    bestScore = row[index]
                    bestIndex = index
                }
            }
            if (bestIndex == EOS || bestIndex == PAD) break
            val piece = vocabulary.getOrNull(bestIndex).orEmpty()
            if (piece.isEmpty()) break
            pieces += piece
            tokens[0][step + 1] = bestIndex.toLong()
        }
        val text = cleanup(byteLevelDecode(pieces))
        PipelineLog.line(
            "ocr ${crop.width}x${crop.height}: encoder ${encoderMs}ms, " +
                "${pieces.size} tokens in ${System.currentTimeMillis() - decodeStarted}ms -> '$text'",
        )
        crop.recycle()
        Result(text, System.currentTimeMillis() - started)
    }

    private fun runDecoder(states: Array<Array<Array<FloatArray>>>, tokens: Array<LongArray>) {
        val engine = decoder!!
        val inputs = arrayOfNulls<Any>(engine.inputTensorCount)
        inputs[stateSlot] = states
        inputs[tokenSlot] = tokens
        @Suppress("UNCHECKED_CAST")
        engine.runForMultipleInputsOutputs(inputs as Array<Any>, hashMapOf<Int, Any>(0 to logitsBuffer!!))
    }

    private fun indexDecoderInputs(engine: Interpreter) {
        for (index in 0 until engine.inputTensorCount) {
            if (engine.getInputTensor(index).dataType() == DataType.INT64) tokenSlot = index else stateSlot = index
        }
    }

    /** Crop with a 2 px ring so descenders and furigana are not clipped. */
    private fun crop(source: Bitmap, box: Box): Bitmap {
        val left = (box.left - 2f).toInt().coerceIn(0, source.width - 1)
        val top = (box.top - 2f).toInt().coerceIn(0, source.height - 1)
        val right = (box.right + 2f).toInt().coerceIn(left + 1, source.width)
        val bottom = (box.bottom + 2f).toInt().coerceIn(top + 1, source.height)
        return Bitmap.createBitmap(source, left, top, right - left, bottom - top)
    }

    private fun squarePixels(crop: Bitmap, side: Int): IntArray {
        val square = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(square)
        canvas.drawColor(averageEdgeColor(crop))
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val scale = side.toFloat() / maxOf(crop.width, crop.height).coerceAtLeast(1)
        val width = crop.width * scale
        val height = crop.height * scale
        canvas.drawBitmap(crop, (side - width) / 2f, (side - height) / 2f, paint)
        val pixels = IntArray(side * side)
        square.getPixels(pixels, 0, side, 0, 0, side, side)
        square.recycle()
        return pixels
    }

    private fun averageEdgeColor(bitmap: Bitmap): Int {
        var red = 0L
        var green = 0L
        var blue = 0L
        var count = 0L
        val step = maxOf(1, minOf(bitmap.width, bitmap.height) / 16)
        for (x in 0 until bitmap.width step step) {
            val top = bitmap.getPixel(x, 0)
            val bottom = bitmap.getPixel(x, bitmap.height - 1)
            red += Color.red(top) + Color.red(bottom)
            green += Color.green(top) + Color.green(bottom)
            blue += Color.blue(top) + Color.blue(bottom)
            count += 2
        }
        for (y in 0 until bitmap.height step step) {
            val left = bitmap.getPixel(0, y)
            val right = bitmap.getPixel(bitmap.width - 1, y)
            red += Color.red(left) + Color.red(right)
            green += Color.green(left) + Color.green(right)
            blue += Color.blue(left) + Color.blue(right)
            count += 2
        }
        if (count == 0L) return Color.WHITE
        return Color.rgb((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())
    }

    private fun loadVocabulary(): List<String> {
        val json = Json { ignoreUnknownKeys = true }
        val root = json.parseToJsonElement(
            context.assets.open("models/hayai_tokenizer.json").bufferedReader().use { it.readText() },
        ) as JsonObject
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

    /** koharu replaces placeholder boxes with an ellipsis and keeps the rest verbatim. */
    private fun cleanup(text: String): String {
        val stripped = text.trim()
        val placeholders = setOf('☐', '□', '▢', '▣')
        if (stripped.length >= 2 && stripped.all { it in placeholders }) return "…"
        return stripped
    }

    fun close() {
        patchifier?.close()
        encoder?.close()
        decoder?.close()
        patchifier = null
        encoder = null
        decoder = null
        patchBuffer = null
        stateBuffer = null
        tokenBuffer = null
        logitsBuffer = null
    }

    private companion object {
        const val PATCH_PIXELS = 256
        const val PATCHES = 256
        const val PATCH_DIM = 768
        const val DEPTHS = 13
        const val TEXT_LENGTH = 24
        const val MAX_TOKENS = TEXT_LENGTH - 1
        const val VOCAB_SIZE = 16004

        const val BOS = 16001L
        const val EOS = 16002
        const val PAD = 16000

        val UNICODE_TO_BYTE: Map<Char, Int> = buildMap {
            var offset = 0
            for (byte in 0..255) {
                val code = if (byte in 33..126 || byte in 161..172 || byte in 174..255) byte else 256 + offset++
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
