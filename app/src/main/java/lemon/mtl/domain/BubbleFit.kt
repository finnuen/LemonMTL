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
 * right after the bubble detector links the boxes and saves the 100 % frame
 * hidden in [TextLayer.bubbleBox], so the visible box can be auto-trimmed or
 * moved later without losing the percentage base. The tight detector box stays
 * hidden in [TextLayer.maskBox] and is what masking, inpainting and OCR use.
 *
 * This is box geometry, not a render rule: the box is pinned and marked
 * `bubbleApplied`; *Apply to this project* reads the saved hidden bubble frame
 * and scales it by the current slider percentage.
 */
object BubbleFit {

    /** The range the auto-fit bubble control offers, in percent of the balloon. */
    const val MIN_PERCENT = 50f
    const val MAX_PERCENT = 150f

    /** The 100 % frame: the saved hidden bubble box, or the balloon's frame on older scenes. */
    fun baseFrame(layer: TextLayer, page: Page): Box? =
        layer.bubbleBox ?: Frames.bubbleFrame(layer, page)

    /** The scaled inner frame for [layer], or null when it has no bubble frame. */
    fun frame(layer: TextLayer, page: Page, percent: Float): Box? =
        baseFrame(layer, page)?.let { scaled(it, percent) }

    /**
     * IDs of the layers *Apply to this project* can re-fit: dialogue boxes on
     * auto-fit with a saved or resolvable bubble frame. They are also the boxes
     * the action trims after re-fitting (1.430).
     */
    fun eligibleIds(page: Page): Set<String> = page.text
        .filter { layer ->
            layer.role == TextRole.DIALOGUE &&
                layer.typography.autoFit &&
                baseFrame(layer, page) != null
        }
        .mapTo(HashSet()) { it.id }

    /** Scales a 100 % bubble frame by [percent], clamped to the slider range. */
    fun scaled(base: Box, percent: Float): Box {
        val scale = percent.coerceIn(MIN_PERCENT, MAX_PERCENT) / 100f
        return scaleAboutCentre(base, scale)
    }

    /**
     * Sizes newly detected lone dialogue boxes after the bubble detector ran.
     *
     * The 100 % bubble frame is saved in `bubbleBox`; the visible box is pinned
     * (`autoFrame = false`) at the slider percentage and marked `bubbleApplied`.
     * A later trim may shrink the visible box, while Apply reads `bubbleBox`
     * again. The hidden detector box is left untouched. A shared balloon, a
     * non-dialogue box or a fixed-size box is left alone.
     */
    fun fitDetected(page: Page, percent: Float): Page {
        var changed = false
        val layers = page.text.map { layer ->
            if (layer.role != TextRole.DIALOGUE || !layer.typography.autoFit) return@map layer
            val bubble = baseFrame(layer, page) ?: return@map layer
            val frame = scaled(bubble, percent)
            changed = true
            layer.copy(
                box = frame,
                bubbleBox = bubble,
                autoFrame = false,
                breakText = "",
                breakLines = emptyList(),
                breakParagraphEnds = emptyList(),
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
