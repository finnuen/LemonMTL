package lemon.mtl.model

import kotlinx.serialization.Serializable

/** One finished run's work counts and elapsed times, for About → Run timing summary. */
@Serializable
data class RunSummary(
    val at: Long,
    val durationMs: Long,
    val projects: List<String> = emptyList(),
    val textBoxes: Int = 0,
    val detectorCount: Int = 0,
    val detectorMs: Long = 0L,
    val bubbleCount: Int = 0,
    val bubbleMs: Long = 0L,
    val maskingCount: Int = 0,
    val maskingMs: Long = 0L,
    val inpaintCount: Int = 0,
    val inpaintMs: Long = 0L,
    val ocrCount: Int = 0,
    val ocrMs: Long = 0L,
    val translatorCount: Int = 0,
    val translatorMs: Long = 0L,
)