package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.TextLayer
import lemon.mtl.model.TextRole

/**
 * The visible box a lone dialogue layer gets from its balloon.
 *
 * 100 % is the balloon's inner frame ([Frames.bubbleFrame]); every other
 * percentage scales that rectangle about its centre. Detection applies this
 * right after the bubble detector links the boxes, so the visible box is
 * already sized before masking, OCR and translation run. The tight detector
 * box stays hidden in [TextLayer.maskBox] and is what masking, inpainting and
 * OCR use.
 *
 * This is box geometry, not a render rule: the box is pinned and marked
 * `bubbleApplied`, and `TextFit.tighten` leaves it at the size the slider chose.
 * The Settings action re-fits an open project with the current percentage.
 */
object BubbleFit {

    /** The range the auto-fit bubble control offers, in percent of the balloon. */
    const val MIN_PERCENT = 50f
    const val MAX_PERCENT = 150f

    /** The scaled inner frame for [layer], or null when it is not alone in a balloon. */
    fun frame(layer: TextLayer, page: Page, percent: Float): Box? {
        val bubble = Frames.bubbleFrame(layer, page) ?: return null
        val scale = percent.coerceIn(MIN_PERCENT, MAX_PERCENT) / 100f
        return scaleAboutCentre(bubble, scale)
    }

    /**
     * Sizes newly detected lone dialogue boxes after the bubble detector ran.
     *
     * The box is pinned (`autoFrame = false`) and marked `bubbleApplied` so a
     * later crop keeps the slider's geometry. The hidden detector box is left
     * untouched. A shared balloon, a non-dialogue box or a fixed-size box is
     * left alone.
     */
    fun fitDetected(page: Page, percent: Float): Page {
        var changed = false
        val layers = page.text.map { layer ->
            if (layer.role != TextRole.DIALOGUE || !layer.typography.autoFit) return@map layer
            val frame = frame(layer, page, percent) ?: return@map layer
            changed = true
            layer.copy(
                box = frame,
                autoFrame = false,
                breakText = "",
                breakLines = emptyList(),
                breakVertical = false,
                breakSize = 0f,
                typography = layer.typography.copy(bubbleApplied = true),
            )
        }
        return if (changed) page.copy(text = layers) else page
    }

    /** The frame scaled about its centre; the balloon and the text share it. */
    fun scaleAboutCentre(box: Box, scale: Float): Box {
        val halfWidth = box.width * scale / 2f
        val halfHeight = box.height * scale / 2f
        return Box(
            box.centerX - halfWidth,
            box.centerY - halfHeight,
            box.centerX + halfWidth,
            box.centerY + halfHeight,
        )
    }
}
