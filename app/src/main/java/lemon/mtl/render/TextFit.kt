package lemon.mtl.render

import android.content.Context
import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.TextDefaults
import lemon.mtl.model.TextLayer

/**
 * Sizes a text box around an exact font size.
 *
 * The frame is scaled about its centre, keeping its shape and a balloon's inner
 * rectangle. [boxForSize] finds the smallest frame whose natural auto-fit
 * reaches the target; [ensureExactBoxes] uses it to grow only the boxes whose
 * exact size no longer fits after the text or the font changed. Nothing here
 * shrinks a box the user made larger.
 */
object TextFit {

    /**
     * The smallest frame whose natural fit reaches [target], or null when the
     * text is blank or the frame would barely change. The page bounds cap how
     * far a box can grow; a target the page cannot hold returns that capped
     * frame and the exact size overflows it, which is the last resort.
     */
    fun boxForSize(
        context: Context,
        page: Page,
        layer: TextLayer,
        target: Float,
        fontStack: List<String>,
        defaults: TextDefaults,
        /**
         * Keep the frame inside the page. A minimum application passes false:
         * a box may grow past the image rather than leave the text overflowing
         * its own frame.
         */
        clampToPage: Boolean = true,
    ): Box? {
        if (layer.translation.ifBlank { layer.source }.isBlank()) return null
        val base = PageRenderer.frameFor(layer, page)
        val maxScale = if (clampToPage) {
            minOf(
                20f,
                maxOf(
                    1f,
                    minOf(
                        page.width.toFloat() / base.width.coerceAtLeast(1f),
                        page.height.toFloat() / base.height.coerceAtLeast(1f),
                    ),
                ),
            )
        } else {
            50f
        }
        fun frameAt(scale: Float): Box {
            val width = (base.width * scale).coerceAtLeast(8f)
            val height = (base.height * scale).coerceAtLeast(8f)
            val box = Box(
                base.centerX - width / 2f,
                base.centerY - height / 2f,
                base.centerX + width / 2f,
                base.centerY + height / 2f,
            )
            return if (clampToPage) box.clampTo(page.width, page.height) else box
        }
        fun naturalFit(scale: Float): Float {
            val probe = layer.copy(
                box = frameAt(scale),
                autoFrame = false,
                typography = layer.typography.copy(autoFit = true, sizeOverride = 0f),
            )
            return PageRenderer.fittedFontSize(context, page, probe, fontStack, defaults)
        }
        val result = if (naturalFit(maxScale) < target) {
            frameAt(maxScale)
        } else {
            var low = 0.02f
            var high = maxScale
            var best = high
            repeat(12) {
                val mid = (low + high) / 2f
                if (naturalFit(mid) >= target) {
                    best = mid
                    high = mid
                } else {
                    low = mid
                }
            }
            frameAt(best)
        }
        return if (kotlin.math.abs(result.width - base.width) < 0.5f &&
            kotlin.math.abs(result.height - base.height) < 0.5f
        ) {
            null
        } else {
            result
        }
    }

    /**
     * Applies the global minimum once to the auto-fit boxes below it.
     *
     * Only a layer that has never had the minimum considered (`minApplied` is
     * false) and is still on auto-fit is a candidate; a box carrying an exact
     * size is left alone. If the text would fit at or above the minimum, the
     * layer stays as it is. Otherwise the frame is grown - past the page if
     * needed - so auto-fit reaches the minimum. **No
     * exact size is stored**: the box still auto-fits, so the user can shrink it
     * again with the size control or a resize without visiting Settings. The
     * user action (or the project Apply) sets `minApplied`; an unflagged box is
     * checked again on the next run, which is harmless once its text already
     * fits.
     */
    fun applyMinimumOnce(
        context: Context,
        page: Page,
        minimum: Float,
        fontStack: List<String>,
        defaults: TextDefaults,
        ids: Set<String>? = null,
    ): Page {
        if (minimum <= 0f) return page
        val target = maxOf(minimum, 9f)
        var changed = false
        val layers = page.text.map { layer ->
            if (layer.typography.minApplied) return@map layer
            if (!layer.typography.autoFit || layer.typography.sizeOverride > 0f) return@map layer
            if (ids != null && layer.id !in ids) return@map layer
            if (layer.translation.ifBlank { layer.source }.isBlank()) return@map layer
            val frame = PageRenderer.frameFor(layer, page)
            val probe = layer.copy(
                box = frame,
                autoFrame = false,
                typography = layer.typography.copy(autoFit = true, sizeOverride = 0f),
            )
            val natural = PageRenderer.fittedFontSize(context, page, probe, fontStack, defaults)
            if (natural >= target - 0.05f) return@map layer
            val box = boxForSize(
                context,
                page,
                layer,
                maxOf(target, 10f),
                fontStack,
                defaults,
                clampToPage = false,
            ) ?: return@map layer
            changed = true
            // The frame is what is raised, not the stored font size: the box
            // still auto-fits, so the user can shrink it again with the normal
            // size control or a resize. The flag makes this once per box.
            layer.copy(
                box = box,
                autoFrame = false,
                typography = layer.typography.copy(
                    autoFit = true,
                    sizeOverride = 0f,
                ),
            )
        }
        return if (changed) page.copy(text = layers) else page
    }

    /**
     * Grows every exact-size box whose text no longer fits its frame.
     *
     * This is the no-overflow rule: an exact size is not allowed to spill out
     * of its box after a longer translation, a wider face or a manual shrink.
     * Auto-fit boxes are already handled by the layout search, and boxes at or
     * above their natural fit are left alone. [ids] limits the work to the
     * layers an edit touched.
     */
    fun ensureExactBoxes(
        context: Context,
        page: Page,
        fontStack: List<String>,
        defaults: TextDefaults,
        ids: Set<String>? = null,
    ): Page {
        var changed = false
        val layers = page.text.map { layer ->
            val target = when {
                layer.typography.sizeOverride > 0f -> layer.typography.sizeOverride
                // A legacy fixed layer has a size too; it must not overflow
                // after a face or text change either.
                !layer.typography.autoFit -> layer.typography.size
                else -> return@map layer
            }.coerceAtLeast(9f)
            if (ids != null && layer.id !in ids) return@map layer
            if (layer.translation.ifBlank { layer.source }.isBlank()) return@map layer
            val frame = PageRenderer.frameFor(layer, page)
            val probe = layer.copy(
                box = frame,
                autoFrame = false,
                typography = layer.typography.copy(autoFit = true, sizeOverride = 0f),
            )
            val natural = PageRenderer.fittedFontSize(context, page, probe, fontStack, defaults)
            if (natural >= target - 0.05f) return@map layer
            val box = boxForSize(
                context,
                page,
                layer,
                maxOf(target, 10f),
                fontStack,
                defaults,
            ) ?: return@map layer
            changed = true
            layer.copy(box = box, autoFrame = false)
        }
        return if (changed) page.copy(text = layers) else page
    }
}
