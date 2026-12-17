package lemon.mtl.ai

/**
 * One run's measured work, accumulated across every page and project of a
 * session. The pipeline records each stage's wall time and how many pages it
 * ran on; the view model turns it into a [lemon.mtl.model.RunSummary] when the
 * run finishes.
 */
class RunTiming {
    var textBoxes: Int = 0
    var detectorMs: Long = 0L
    var detectorCount: Int = 0
    var bubbleMs: Long = 0L
    var bubbleCount: Int = 0
    var maskingMs: Long = 0L
    var maskingCount: Int = 0
    var inpaintMs: Long = 0L
    var inpaintCount: Int = 0
    var ocrMs: Long = 0L
    var ocrCount: Int = 0
    var translatorMs: Long = 0L
    var translatorCount: Int = 0

    fun addDetector(ms: Long) {
        detectorMs += ms.coerceAtLeast(0L)
        detectorCount++
    }

    fun addBubble(ms: Long) {
        bubbleMs += ms.coerceAtLeast(0L)
        bubbleCount++
    }

    fun addMasking(ms: Long) {
        maskingMs += ms.coerceAtLeast(0L)
        maskingCount++
    }

    fun addInpaint(ms: Long) {
        inpaintMs += ms.coerceAtLeast(0L)
        inpaintCount++
    }

    fun addOcr(ms: Long) {
        ocrMs += ms.coerceAtLeast(0L)
        ocrCount++
    }

    fun addTranslator(ms: Long) {
        translatorMs += ms.coerceAtLeast(0L)
        translatorCount++
    }
}
