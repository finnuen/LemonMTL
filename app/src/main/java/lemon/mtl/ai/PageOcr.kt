package lemon.mtl.ai

import android.graphics.Bitmap
import lemon.mtl.model.Box

/** One text box read: the line, how long the read took, and whether it failed. */
data class OcrResult(val text: String, val millis: Long, val failed: Boolean = false)

/**
 * One selectable OCR model.
 *
 * Both readers answer the same question — what does this box say — so the
 * pipeline does not care which is installed. A character-spotting reader wants
 * one box at a time and is fast; a sequence reader wants a crop and decodes a
 * token stream, so it batches.
 */
interface PageOcr {

    /** Shown in the run bar and in Settings. */
    val name: String

    /**
     * Reads [boxes] in the order given. [onProgress] receives the share of
     * boxes read so far and must never go backwards.
     */
    suspend fun recognizePage(
        source: Bitmap,
        boxes: List<Box>,
        onProgress: (Float) -> Unit = {},
    ): List<OcrResult>

    fun close()
}
