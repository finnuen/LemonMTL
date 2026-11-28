package lemon.mtl.ai

import android.graphics.Bitmap
import lemon.mtl.model.Region
import lemon.mtl.model.TextLayer

/** What a detector returns, whichever engine produced it. */
data class Detection(
    val regions: List<Region>,
    val texts: List<TextLayer>,
    val mask: Bitmap?,
    val maskScale: Float,
    val millis: Long,
)

/** The pipeline's seam: a detector can be the 528 TFLite graph or the 1152 ONNX one. */
interface Detector {
    fun detect(source: Bitmap): Detection
    fun close()
}
