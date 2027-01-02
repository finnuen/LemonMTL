package lemon.mtl.render

import android.content.Context
import lemon.mtl.domain.BubbleFit
import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.TextDefaults
import lemon.mtl.model.TextLayer
import lemon.mtl.model.TextRole

/**
 * Sizes a text box around an exact font size or a balloon percentage.
 *
 * The frame is scaled about its centre, keeping its shape and a balloon's inner
 * rectangle. [boxForSize] finds the smallest frame whose natural auto-fit
 * reaches the target; [ensureExactBoxes] uses it to grow only the boxes whose
 * exact size no longer fits after the text or the font changed. [applyBubbleFit]
 * re-fits a project to the bubble-size slider from the saved hidden bubble
 * frame, and [tighten] crops every box including bubble-sized ones. Nothing
 * here shrinks a box the user made larger.
 */
object TextFit {

    /**
     * The smallest frame whose natural fit reaches [target], or null when the
     * text is blank or the frame would barely change.
     *
     * The frame grows about its centre and is not kept inside the page: a box
     * whose text needs the room may extend past the image rather than leave the
     * text overflowing its own frame.
     */
    fun boxForSize(
        context: Context,
        page: Page,
        layer: TextLayer,
        target: Float,
        fontStack: List<String>,
        defaults: TextDefaults,
    ): Box? {
        if (layer.translation.ifBlank { layer.source }.isBlank()) return null
        val base = PageRenderer.frameFor(layer, page)
        val maxScale = 50f
        fun frameAt(scale: Float): Box {
            val width = (base.width * scale).coerceAtLeast(8f)
            val height = (base.height * scale).coerceAtLeast(8f)
            return Box(
                base.centerX - width / 2f,
                base.centerY - height / 2f,
                base.centerX + width / 2f,
                base.centerY + height / 2f,
            )
        }
        fun naturalFit(scale: Float): Float {
            // The probe asks for the natural fit of the text in a frame, so it
            // must not be answered with a kept wrap: those lines carry the size
            // they were cut for (1.253) and would make the fit independent of
            // the frame being tried.
            val probe = layer.copy(
                box = frameAt(scale),
                autoFrame = false,
                typography = layer.typography.copy(autoFit = true, sizeOverride = 0f),
                breakText = "",
                breakLines = emptyList(),
                breakParagraphEnds = emptyList(),
                breakVertical = false,
                breakSize = 0f,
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
     * false) and is still on auto-fit is a candidate. An exact size the user
     * chose also sets `minApplied`, so it is left alone. An exact size that the
     * crop pinned (`TextFit.tighten` stores the drawn size without touching
     * `minApplied`) is not a choice: if it is below the minimum it is treated
     * like an auto-fit box and the frame is grown. This is what makes a
     * translation-only run enforce the minimum on already-cropped boxes. If the
     * text would fit at or above the minimum, the layer stays as it is.
     * Otherwise the frame is grown - past the page if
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
            if (!layer.typography.autoFit) return@map layer
            if (ids != null && layer.id !in ids) return@map layer
            if (layer.translation.ifBlank { layer.source }.isBlank()) return@map layer
            val frame = PageRenderer.frameFor(layer, page)
            val probe = layer.copy(
                box = frame,
                autoFrame = false,
                typography = layer.typography.copy(autoFit = true, sizeOverride = 0f),
            )
            val natural = PageRenderer.fittedFontSize(context, page, probe, fontStack, defaults)
            // A crop pins the size it drew; that pin is not a user choice, so
            // a pin below the minimum is raised like an auto-fit box would be.
            val current = if (layer.typography.sizeOverride > 0f) {
                layer.typography.sizeOverride
            } else {
                natural
            }
            if (current >= target - 0.05f) return@map layer
            val box = boxForSize(
                context,
                page,
                layer,
                maxOf(target, 10f),
                fontStack,
                defaults,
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
     * Re-sizes every bubble text box in [page] to [percent] of its balloon.
     *
     * Detection already applies the slider after the bubble detector links the
     * boxes; this is the Settings action that re-fits existing boxes with the
     * current percentage without a new Detection run. It reads the hidden
     * 100 % bubble frame ([BubbleFit.baseFrame], saved in `TextLayer.bubbleBox`,
     * falling back to `Frames.bubbleFrame` on older scenes), stamps it back into
     * `bubbleBox`, and scales it about its centre. The visible box may have been
     * auto-trimmed or moved since Detection; that does not affect the result.
     * The text is then the input: the frame is made small enough for the text to
     * be drawn at the size that fills it, and auto-fit does the rest.
     * [minimum] wins when it is set: if the bubble frame would draw the text
     * below it, the frame grows past the requested percentage until the text
     * reaches the minimum. A minimum of 0 (Auto) leaves the fit alone. A box
     * with no text yet just takes the scaled frame.
     *
     * A fitted box is pinned (`autoFrame = false`) and marked `bubbleApplied`.
     * A layer that is not on auto-fit, is not alone in its balloon, or has no
     * bubble frame is left alone.
     */
    fun applyBubbleFit(
        context: Context,
        page: Page,
        percent: Float,
        minimum: Float,
        fontStack: List<String>,
        defaults: TextDefaults,
    ): Page {
        val floor = if (minimum > 0f) maxOf(minimum, 9f) else 0f
        var changed = false
        val layers = page.text.map { layer ->
            if (layer.role != TextRole.DIALOGUE) return@map layer
            if (!layer.typography.autoFit) return@map layer
            val bubble = BubbleFit.baseFrame(layer, page) ?: return@map layer
            val frame = BubbleFit.scaled(bubble, percent)
            val content = layer.translation.ifBlank { layer.source }
            val updated = if (content.isBlank()) {
                layer.copy(
                    box = frame,
                    bubbleBox = bubble,
                    autoFrame = false,
                    breakText = "",
                    breakLines = emptyList(),
                    breakParagraphEnds = emptyList(),
                    breakVertical = false,
                    breakSize = 0f,
                    typography = layer.typography.copy(
                        autoFit = true,
                        sizeOverride = 0f,
                        bubbleApplied = true,
                    ),
                )
            } else {
                val probe = layer.copy(
                    box = frame,
                    autoFrame = false,
                    // A balloon fit is a fresh fit; the old lines do not carry over.
                    breakText = "",
                    breakLines = emptyList(),
                    breakParagraphEnds = emptyList(),
                    breakVertical = false,
                    breakSize = 0f,
                    typography = layer.typography.copy(autoFit = true, sizeOverride = 0f),
                )
                val natural = PageRenderer.fittedFontSize(context, page, probe, fontStack, defaults)
                val target = if (floor > 0f) maxOf(natural, floor) else natural
                // A minimum above what the percentage would draw needs a larger
                // frame than the percentage alone: grow it about the centre,
                // past the balloon if that is what the minimum costs.
                val box = if (target > natural + 0.05f) {
                    boxForSize(context, page, probe, target, fontStack, defaults) ?: frame
                } else {
                    frame
                }
                layer.copy(
                    box = box,
                    bubbleBox = bubble,
                    autoFrame = false,
                    // A balloon fit is a fresh fit; the old lines do not carry over.
                    breakText = "",
                    breakLines = emptyList(),
                    breakParagraphEnds = emptyList(),
                    breakVertical = false,
                    breakSize = 0f,
                    typography = layer.typography.copy(
                        autoFit = true,
                        sizeOverride = 0f,
                        // The minimum was considered here when one is set; Auto
                        // leaves the flag alone so a later minimum still applies.
                        minApplied = layer.typography.minApplied || floor > 0f,
                        bubbleApplied = true,
                    ),
                )
            }
            if (updated != layer) changed = true
            updated
        }
        return if (changed) page.copy(text = layers) else page
    }

    /**
     * Cuts each of [ids] down to the text it shows, when that changes nothing
     * about the text itself.
     *
     * The box a detection or a balloon left around the lettering is usually
     * roomier than the translation needs. This trims it to the lines or
     * columns [PageRenderer.tightFrame] measured: the glyphs stay where they
     * are, at the size they are drawn, and only the empty space goes. A box
     * that is already tight, has no text, is turned off-centre, or holds Latin
     * set vertically is left alone, so [page] is returned unchanged when there
     * is nothing to cut. A fixed-size layer
     * (an imported koharu block with `fit = none`) keeps its size and only
     * loses the frame. Bubble-sized boxes crop too (1.429): their hidden
     * `bubbleBox` is kept, so *Apply to this project* can restore the slider
     * geometry later from the saved 100 % bubble frame.
     */
    fun tighten(
        context: Context,
        page: Page,
        ids: Set<String>,
        fontStack: List<String>,
        defaults: TextDefaults,
    ): Page {
        if (ids.isEmpty()) return page
        var changed = false
        val layers = page.text.map { layer ->
            if (layer.id !in ids) return@map layer
            val box = PageRenderer.tightFrame(context, page, layer, fontStack, defaults)
                ?: return@map layer
            val current = PageRenderer.frameFor(layer, page)
            // The box is forced to the text (1.304): a side that changes by
            // more than the layout tolerances is taken, whether it shrinks or
            // grows, so the frame always matches what is drawn.
            val differs = kotlin.math.abs(box.width - current.width) > 1f ||
                kotlin.math.abs(box.height - current.height) > 1f
            if (!differs) return@map layer
            changed = true
            // The crop narrows the frame, not the lines: keep the ones the text
            // is on now (1.237).
            val lines = PageRenderer.linesFor(context, page, layer, fontStack, defaults)
            // The size the text is drawn at becomes the box's own size. Auto-fit
            // in a frame this tight would land a hair below it (the engine's
            // fit tolerances), and the point of the crop is that nothing about
            // the text changes: the size control and a resize still choose a
            // new size, and the box follows it.
            val typography = if (layer.typography.autoFit) {
                layer.typography.copy(
                    autoFit = true,
                    sizeOverride = PageRenderer.fittedFontSize(context, page, layer, fontStack, defaults),
                )
            } else {
                layer.typography
            }
            layer.copy(
                box = box,
                autoFrame = false,
                typography = typography,
                breakText = lines?.text ?: "",
                breakLines = lines?.lines ?: emptyList(),
                breakParagraphEnds = lines?.paragraphEnds ?: emptyList(),
                breakVertical = lines?.vertical ?: false,
                // The crop pins the size it drew in `typography.sizeOverride`,
                // not on the lines, so it starts without a size pin (1.253).
                breakSize = 0f,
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
