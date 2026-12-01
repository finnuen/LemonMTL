package lemon.mtl.ai

import android.graphics.Bitmap
import lemon.mtl.model.Region
import lemon.mtl.model.TextLayer

/**
 * What a detector gives back: the page's regions and text boxes, plus the
 * inpainting mask built from their lettering.
 */
data class DetectionResult(
    val regions: List<Region>,
    val texts: List<TextLayer>,
    val mask: Bitmap?,
    val maskScale: Float,
    val millis: Long,
)

/**
 * What a detection progress callback is reporting. The interpreters are opened
 * once per process and can cost seconds, so they get a phase of their own
 * instead of leaving the bar at zero.
 */
enum class DetectPhase { LOADING, PASSES }

/**
 * One selectable detection model.
 *
 * The pipeline talks to this, not to a concrete class, so Settings can offer a
 * choice: the layout model that finds text, bubbles, panels and sound effects
 * in one pass, or a text-only detector that reads a page the layout model
 * misses. What a detector does not produce simply stays empty on the page —
 * no bubbles means no balloon fit, which the canvas already handles.
 */
interface PageDetector {

    /** Shown in the run bar and in Settings. */
    val name: String

    /**
     * Reads one page. [isCancelled] is polled between passes; a detector that
     * cannot finish must throw [java.util.concurrent.CancellationException]
     * rather than commit partial work.
     */
    fun detect(
        source: Bitmap,
        isCancelled: () -> Boolean = { false },
        onProgress: (DetectPhase, Int, Int) -> Unit = { _, _, _ -> },
        /**
         * Reads the page only to segment it: the caller wants [DetectionResult.mask]
         * and nothing else, so regions and text layers come back empty. Used when
         * a detection model is paired with a separate masking model.
         */
        maskOnly: Boolean = false,
    ): DetectionResult

    fun close()
}
