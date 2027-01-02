package lemon.mtl.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import lemon.mtl.domain.Frames
import lemon.mtl.model.Align
import lemon.mtl.model.Box
import lemon.mtl.model.FontSizePivot
import lemon.mtl.model.Page
import lemon.mtl.model.Project
import lemon.mtl.model.TextDefaults
import lemon.mtl.model.TextLayer
import lemon.mtl.model.Typography
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Draws a page the way koharu composes it: artwork, then the cleanup overlay,
 * then each text layer fitted into its balloon or its own frame.
 *
 * [TextDefaults] seeds new layers and is passed down for compatibility; the
 * renderer applies no global size floor, so a box keeps its own exact size.
 */
object PageRenderer {

    /**
     * How far a stored wrap may sit outside its frame before it is treated as
     * stale (1.324). A proportional size step keeps the line it had and can land
     * a pixel over the new inner width; a box narrowed after the lines were cut
     * is far past this.
     */
    private const val PINNED_SLACK_PX = 2f

    data class Result(val bitmap: Bitmap, val overflow: Set<String>)

    fun render(
        context: Context,
        project: Project,
        page: Page,
        source: Bitmap?,
        cleanup: Bitmap?,
        fontStack: List<String>,
        defaults: TextDefaults,
    ): Result {
        val width = page.width.coerceAtLeast(1)
        val height = page.height.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val overflow = HashSet<String>()
        draw(canvas, context, page, source, cleanup, fontStack, null, overflow, defaults)
        return Result(bitmap, overflow)
    }

    fun draw(
        canvas: Canvas,
        context: Context,
        page: Page,
        source: Bitmap?,
        cleanup: Bitmap?,
        fontStack: List<String>,
        hiddenTextId: String? = null,
        overflow: MutableSet<String>? = null,
        defaults: TextDefaults = TextDefaults(),
        hits: MutableMap<String, TextHit>? = null,
        /** Opacity of the cleanup overlay on screen; 1 for an export. */
        cleanupAlpha: Float = 1f,
        /** The mask wash, page-sized; drawn under the text (1.351). */
        maskOverlay: Bitmap? = null,
        maskAlpha: Float = 1f,
    ) {
        if (source != null) {
            canvas.drawBitmap(source, null, RectF(0f, 0f, page.width.toFloat(), page.height.toFloat()), null)
        }
        if (cleanup != null) {
            val alpha = (cleanupAlpha.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
            val paint = Paint().apply {
                this.alpha = alpha
            }
            // A deleted box's fill is hidden by rectangle, not by rewriting the
            // page image (1.206): the stored overlay is untouched and the
            // canvas, an export and the .khr background all come through here.
            canvas.save()
            for (box in page.cleanupCleared) {
                canvas.clipOutRect(box.left, box.top, box.right, box.bottom)
            }
            canvas.drawBitmap(cleanup, null, RectF(0f, 0f, page.width.toFloat(), page.height.toFloat()), paint)
            canvas.restore()
        }
        if (maskOverlay != null) {
            // Under the text: the mask is what the fill will remove, and the
            // translation stays readable above it (1.351).
            val alpha = (maskAlpha.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
            canvas.drawBitmap(
                maskOverlay,
                null,
                RectF(0f, 0f, page.width.toFloat(), page.height.toFloat()),
                Paint().apply {
                    this.alpha = alpha
                    isFilterBitmap = true
                },
            )
        }
        for (layer in page.text) {
            if (!layer.visible || layer.id == hiddenTextId) continue
            val text = displayText(layer, defaults)
            if (text.isBlank()) continue
            val frame = frameFor(layer, page)
            if (frame.width <= 2f || frame.height <= 2f) continue
            // The hit area is recorded from the same layout that is drawn, so
            // what a tap selects is exactly what the eye sees.
            val hitSink: ((TextHit) -> Unit)? = hits?.let { map ->
                { hit: TextHit -> map[layer.id] = hit }
            }
            val fitted = drawTextLayer(canvas, context, layer, frame, fontStack, defaults, hitSink)
            if (fitted) overflow?.add(layer.id)
        }
    }

    /**
     * Translation usually needs more room than the original lettering, so a
     * dialogue layer that is the only one in its balloon fills the balloon
     * instead of the detected text box. Shared balloons keep their own boxes,
     * and a manually moved or resized layer keeps the box the user chose.
     */
    fun frameFor(layer: TextLayer, page: Page): Box = Frames.resolve(layer, page)

    /**
     * The inset the renderer takes off a frame before laying text out: the
     * outline width plus 2% of the frame's short side. One formula, shared by
     * the renderer, the crop and the size control; when they drifted, a font
     * step could re-wrap a line while the box still looked big enough.
     */
    fun insetFor(frame: Box, strokeWidth: Float): Float =
        strokeWidth.coerceAtLeast(0f) +
            minOf(frame.width, frame.height).coerceAtLeast(0f) * 0.02f

    /** [frame] with [insetFor] taken off it, exactly as [prepare] does. */
    fun innerFrame(frame: Box, strokeWidth: Float): Box {
        val edge = insetFor(frame, strokeWidth)
        return if (frame.width > edge * 2f && frame.height > edge * 2f) {
            Box(frame.left + edge, frame.top + edge, frame.right - edge, frame.bottom - edge)
        } else {
            frame
        }
    }

    /**
     * [frame] scaled about its centre for a font-size [ratio], keeping the
     * space the text is laid out in proportional. The drawn frame and the
     * layout frame differ by [insetFor], which does not scale with the font: a
     * direct outer scale loses a fraction of the line width at a tight box and
     * wraps a line. The safe zone for glyph rounding is applied where the text
     * is laid out (see [prepare]), not here: adding it to the stored frame made
     * it accumulate at every step, so a 70 -> 30 round trip left a wide, short
     * box with the text in the middle.
     */
    fun scaledFrame(
        frame: Box,
        strokeWidth: Float,
        ratio: Float,
        pivot: FontSizePivot = FontSizePivot.CENTER,
    ): Box {
        // A ratio of one is the frame itself. Scaling the inner frame and
        // adding the inset back loses a fraction of a pixel, because the inset
        // is measured on a smaller box, and that fraction is enough to wrap a
        // line differently at the same size - which is how a resize that
        // landed on its own size changed the wrap (1.253).
        if (abs(ratio - 1f) < 0.0001f) return frame
        val inner = innerFrame(frame, strokeWidth)
        val wantWidth = inner.width * ratio
        val wantHeight = inner.height * ratio
        var width = wantWidth
        var height = wantHeight
        repeat(4) {
            val edge = insetFor(Box(0f, 0f, width, height), strokeWidth)
            width = wantWidth + edge * 2f
            height = wantHeight + edge * 2f
        }
        return anchoredFrame(frame, width, height, pivot)
    }

    /** Places a new width/height around the anchor [pivot] of [frame]. */
    private fun anchoredFrame(frame: Box, width: Float, height: Float, pivot: FontSizePivot): Box =
        when (pivot) {
            FontSizePivot.CENTER -> Box.fromCenter(frame.centerX, frame.centerY, width, height)
            FontSizePivot.TOP -> Box(
                frame.centerX - width / 2f,
                frame.top,
                frame.centerX + width / 2f,
                frame.top + height,
            )
            FontSizePivot.BOTTOM -> Box(
                frame.centerX - width / 2f,
                frame.bottom - height,
                frame.centerX + width / 2f,
                frame.bottom,
            )
            FontSizePivot.LEFT -> Box(
                frame.left,
                frame.centerY - height / 2f,
                frame.left + width,
                frame.centerY + height / 2f,
            )
            FontSizePivot.RIGHT -> Box(
                frame.right - width,
                frame.centerY - height / 2f,
                frame.right,
                frame.centerY + height / 2f,
            )
            FontSizePivot.TOP_LEFT -> Box(
                frame.left,
                frame.top,
                frame.left + width,
                frame.top + height,
            )
            FontSizePivot.TOP_RIGHT -> Box(
                frame.right - width,
                frame.top,
                frame.right,
                frame.top + height,
            )
            FontSizePivot.BOTTOM_LEFT -> Box(
                frame.left,
                frame.bottom - height,
                frame.left + width,
                frame.bottom,
            )
            FontSizePivot.BOTTOM_RIGHT -> Box(
                frame.right - width,
                frame.bottom - height,
                frame.right,
                frame.bottom,
            )
        }

    /**
     * [frame] grown about its centre, when needed, so the inner extent the text
     * is laid out along holds [extent] (1.325). A size step scales the box
     * proportionally, and glyph advances do not scale by exactly that ratio at
     * every size, so the line a step keeps can come up a few pixels short of
     * room; growing the box keeps one line one line instead of letting the wrap
     * rule break it. Horizontal text grows the width; [alongHeight] grows the
     * height instead, which is what a Latin layer in a vertical box needs: it is
     * laid out in a transposed frame whose width is the frame's height, so
     * widening it would push the box sideways and still leave no room (1.327).
     * The box only ever grows, and never in both directions at once.
     */
    fun frameForInnerExtent(
        frame: Box,
        strokeWidth: Float,
        extent: Float,
        alongHeight: Boolean = false,
        pivot: FontSizePivot = FontSizePivot.CENTER,
    ): Box {
        val start = if (alongHeight) frame.height else frame.width
        val cross = if (alongHeight) frame.width else frame.height
        var size = start
        for (attempt in 0 until 6) {
            val probe = if (alongHeight) {
                Box(0f, 0f, cross, size)
            } else {
                Box(0f, 0f, size, cross)
            }
            val inner = if (alongHeight) {
                innerFrame(probe, strokeWidth).height
            } else {
                innerFrame(probe, strokeWidth).width
            }
            if (inner >= extent) break
            size += extent - inner
        }
        if (size <= start + 0.01f) return frame
        return if (alongHeight) {
            anchoredFrame(frame, frame.width, size, pivot)
        } else {
            anchoredFrame(frame, size, frame.height, pivot)
        }
    }

    /**
     * The width the widest of [lines] takes at [size] in [layer]'s face (1.324).
     * [text] is only for choosing the face, the way the layout does.
     */
    fun lineWidth(
        context: Context,
        layer: TextLayer,
        text: String,
        lines: List<String>,
        size: Float,
        fontStack: List<String>,
    ): Float {
        if (lines.isEmpty()) return 0f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = FontProvider.forLayer(context, layer.typography.font, fontStack, text)
            textSize = size
        }
        var widest = 0f
        for (line in lines) widest = maxOf(widest, paint.measureText(line))
        return widest
    }

    /**
     * One layer's layout, paint and frame: shared by drawing and by the fitted
     * size the .khr export writes for it.
     */
    internal class Prepared(
        val layout: TextLayout,
        val layoutFrame: Box,
        val paint: Paint,
        val rotateLatin: Boolean,
    )

    /**
     * A laid-out layer that can be drawn again somewhere else without being
     * measured again (1.323): the fit depends on the text, the frame's size and
     * the typography, never on where the frame sits. A drag reuses one of these.
     */
    class Measured internal constructor(internal val prepared: Prepared)

    private fun prepare(
        context: Context,
        layer: TextLayer,
        frame: Box,
        text: String,
        fontStack: List<String>,
        defaults: TextDefaults,
    ): Prepared {
        val typography = layer.typography
        val vertical = TextLayoutEngine.vertical(typography, text, frame)
        // Upright columns are right for CJK. Latin in a vertical box reads as a
        // ladder of single letters, so it is rotated instead: horizontal lines
        // laid out in a transposed frame, then turned 90 degrees.
        val rotateLatin = vertical && !TextLayoutEngine.isCjk(text)
        // The fit used to fill the frame exactly, so a thick outline (the
        // forced style is 4 px, drawn 8 px wide) crossed the frame line and the
        // last line looked outside its box. The layout gets the frame minus the
        // outline and a small breathing margin; the text still centres on the
        // frame itself.
        val baseFrame = innerFrame(frame, typography.strokeWidth)
        // No extra layout width for a pinned size. A 2 % per-side margin was
        // tried and made a size step re-wrap: an auto-fit box has no margin,
        // so turning one on at the first step (or losing it on a resize) gave
        // the text 4 % more room and pulled words up a line. The glyph
        // rounding that margin was meant to absorb is handled by the layout's
        // one-pixel wrap tolerance instead (1.237).
        val textFrame = baseFrame
        val layoutFrame = when {
            rotateLatin -> transposed(textFrame)
            // A turned layer is laid out in its own frame and then turned with
            // it, so rotating changes only the angle: the font size and the
            // line breaks stay exactly as they were at 0 degrees.
            else -> textFrame
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = FontProvider.forLayer(context, typography.font, fontStack, text)
            color = typography.color.toInt()
        }
        // An exact per-box size is drawn at that size; the size control has
        // already resized the frame to fit it. 0 keeps auto-fit.
        val layoutVertical = vertical && !rotateLatin
        // The lines the user last saw, while they still belong to this text:
        // a step, a crop or a resize keeps the words on the same lines (1.237).
        // Lines pinned by an older hyphen rule are dropped and wrapped again,
        // so a stored "Mistre-" / "ss" does not outlive the rule that made it
        // (1.291).
        val fixedLines = if (
            layer.breakText == text &&
            layer.breakLines.isNotEmpty() &&
            layer.breakVertical == layoutVertical &&
            !TextLayoutEngine.staleHyphenBreak(layer.breakLines)
        ) {
            layer.breakLines
        } else {
            null
        }
        val fixedParagraphEnds = fixedLines?.let { lines ->
            layer.breakParagraphEnds.takeIf { it.size == lines.size }
        }
        // A resize keeps the size its lines were cut for (1.253): the release
        // then draws exactly what the drag preview drew, the hyphen a long word
        // took included, instead of searching for the size that fits the lines.
        // The pin lives with the lines, so a text edit that clears them drops it.
        val layoutTypography = when {
            typography.autoFit && typography.sizeOverride > 0f ->
                typography.copy(autoFit = false, size = typography.sizeOverride)
            fixedLines != null && typography.autoFit && layer.breakSize > 0f ->
                typography.copy(autoFit = false, size = layer.breakSize)
            else -> typography
        }
        val pinned = TextLayoutEngine.layout(
            text,
            layoutFrame,
            layoutTypography,
            paint,
            vertical = layoutVertical,
            fixedLines = fixedLines,
            fixedParagraphEnds = fixedParagraphEnds,
        )
        // A pinned wrap wider than its own box is stale: the frame was narrowed
        // after those lines were cut, so keeping them draws a word outside the
        // edge and no hyphen is ever tried (1.308). Wrapping again at the same
        // size lets the hyphen rule break the word. A couple of pixels are not
        // stale: a font-size step scales the box proportionally, and the line it
        // keeps lands within a hair of the new inner width, so a 1 px overflow
        // must not split a one-line box into two (1.324).
        val rewritten = if (fixedLines != null && !layoutVertical &&
            pinned.maxLineWidth > layoutFrame.width + PINNED_SLACK_PX
        ) {
            TextLayoutEngine.layout(
                text,
                layoutFrame,
                layoutTypography,
                paint,
                vertical = false,
                fixedLines = null,
            )
        } else {
            null
        }
        // When even the free wrap is wider than the box, the pinned size is the
        // thing that does not fit: a box narrowed after its lines were cut can
        // leave room for three glyphs at a size where no syllable break fits,
        // so the word runs out of the frame. A layer on auto-fit lets the pin go
        // and the fit chooses again, which is what a resize does; an exact size
        // is the user's choice, keeps it, and the crop grows the frame (1.309).
        val layout = when {
            rewritten == null -> pinned
            rewritten.maxLineWidth > layoutFrame.width + 0.5f &&
                typography.autoFit && typography.sizeOverride <= 0f ->
                TextLayoutEngine.layout(
                    text,
                    layoutFrame,
                    typography,
                    paint,
                    vertical = false,
                    fixedLines = null,
                )
            rewritten.maxLineWidth < pinned.maxLineWidth - 0.5f -> rewritten
            else -> pinned
        }
        // The fitting search leaves the paint at the last size it tried, which
        // may be one that did not fit; draw at the chosen size.
        paint.textSize = layout.fontSize
        return Prepared(layout, layoutFrame, paint, rotateLatin)
    }

    /**
     * The size this layer is drawn at, for the .khr export: the fixed size, or
     * the size the auto-fit chose. koharu stores one size per block, so the
     * export writes this rather than the base size, which is what showed every
     * box as 24 regardless of how the app drew it.
     */
    fun fittedFontSize(
        context: Context,
        page: Page,
        layer: TextLayer,
        fontStack: List<String>,
        defaults: TextDefaults,
    ): Float {
        if (!layer.typography.autoFit) return layer.typography.size
        // An exact per-box size is the answer whether or not the text is
        // blank; only a box left on auto-fit needs the layout search.
        if (layer.typography.sizeOverride > 0f) return layer.typography.sizeOverride
        val text = layer.translation.ifBlank { layer.source }
        if (text.isBlank()) return layer.typography.size
        return prepare(context, layer, frameFor(layer, page), text, fontStack, defaults)
            .layout.fontSize
    }

    /** The lines a layer is drawn with, and the text they belong to (1.237). */
    data class LayerLines(
        val text: String,
        val lines: List<String>,
        val vertical: Boolean,
        /** Latin in a vertical box is laid out in a transposed frame (1.327). */
        val rotatedLatin: Boolean,
        val size: Float,
        /** Which lines end a paragraph, for a Justify crop/step to keep (1.579). */
        val paragraphEnds: List<Boolean> = emptyList(),
    )

    /**
     * The lines the layer is drawn with right now, for a step, a crop or a
     * resize to keep them. Null for a blank layer, which has no lines to keep.
     */
    fun linesFor(
        context: Context,
        page: Page,
        layer: TextLayer,
        fontStack: List<String>,
        defaults: TextDefaults,
    ): LayerLines? {
        val text = displayText(layer, defaults)
        if (text.isBlank()) return null
        val prepared = prepare(context, layer, frameFor(layer, page), text, fontStack, defaults)
        return LayerLines(
            text,
            prepared.layout.lines,
            prepared.layout.vertical,
            prepared.rotateLatin,
            prepared.layout.fontSize,
            prepared.layout.paragraphEnds,
        )
    }
    /**
     * The natural fitted size rounded to a whole point, with the frame scaled
     * to that size about its centre. The resize release and the live drag
     * preview both use this, so the text does not move when the finger lifts.
     * [frame] is the frame the layer is being fitted to (the dragged box).
     */
    fun snapFrame(
        context: Context,
        page: Page,
        layer: TextLayer,
        frame: Box,
        fontStack: List<String>,
        defaults: TextDefaults,
    ): Pair<Float, Box>? {
        val natural = fittedFontSize(context, page, layer, fontStack, defaults)
        if (natural <= 0f) return null
        val target = natural.roundToInt().coerceAtLeast(9).toFloat()
        return target to scaledFrame(frame, layer.typography.strokeWidth, target / natural)
    }

    /**
     * The smallest frame that draws this layer's text exactly as it is now, or
     * null when the box cannot be cropped.
     *
     * The frame is trimmed to the lines or columns the renderer drew. The edge
     * the alignment anchors stays put, and so does the vertical centre of a
     * block (the top of a column), so no glyph moves: only the empty space
     * around the text is removed. Auto-fit's largest size is capped by the
     * frame's width (the height for columns), so a short narrow line gets that
     * much room and the result is checked against [fittedFontSize]; a crop
     * that would pick another size is refused.
     *
     * A turned layer is cropped in its own (unrotated) frame: the text is laid
     * out before the turn, so the crop keeps the size and the lines and only
     * trims the frame, then the whole frame turns. Only a centred horizontal
     * block is cropped while turned: the rotation pivots on the frame centre,
     * and a crop that moved the centre would move the text, which is the case
     * for a start/end aligned block and for upright columns (drawn down from
     * the frame's top). Latin set vertically is left alone as well.
     */
    fun tightFrame(
        context: Context,
        page: Page,
        layer: TextLayer,
        fontStack: List<String>,
        defaults: TextDefaults,
    ): Box? {
        // The translation only: the source fallback is a rendering aid, and a
        // crop to it would pin the box to the source's size and font before the
        // translation arrives.
        val text = layer.text
        if (text.isBlank()) return null
        val frame = frameFor(layer, page)
        if (frame.width <= 2f || frame.height <= 2f) return null
        val typography = layer.typography
        val vertical = TextLayoutEngine.vertical(typography, text, frame)
        if (vertical && !TextLayoutEngine.isCjk(text)) return null
        if (layer.angle != 0f &&
            (typography.alignment != Align.CENTER || vertical)
        ) {
            return null
        }
        val prepared = prepare(context, layer, frame, text, fontStack, defaults)
        val layout = prepared.layout
        // No overflow guard: the box is forced to the text whatever the text
        // does, so a word that spilled out of the frame gets a box that holds
        // it rather than one the trim keeps refusing (1.304).
        val layoutFrame = prepared.layoutFrame
        val tight = if (layout.vertical) {
            val columns = layout.columns
            val longest = columns.maxOfOrNull { it.length } ?: 0
            if (longest == 0) return null
            val width = columns.size * layout.lineHeight
            val left = when (typography.alignment) {
                Align.START, Align.JUSTIFY -> layoutFrame.right - width
                Align.CENTER -> layoutFrame.centerX - width / 2f
                Align.END -> layoutFrame.left
            }
            // A column is drawn downwards from the top of the layout frame, so
            // the top stays where it is. The height is the cells the renderer
            // used (its own descent is not counted, as in the layout), plus a
            // half pixel so the column split cannot fall to one char less.
            Box(
                left,
                layoutFrame.top,
                left + width,
                layoutFrame.top + layout.totalHeight + 0.5f,
            )
        } else {
            // Justify stretches the lines across the frame, so its width is the
            // frame's inner width and the crop only trims the empty height.
            val justified = typography.alignment == Align.JUSTIFY
            val width = if (justified) layoutFrame.width else layout.maxLineWidth
            if (width <= 0f) return null
            val half = layout.totalHeight / 2f
            // A hair of slack on the free sides only: the line breaker calls a
            // word wider than the frame a break, and the trimmed width is the
            // widest word's. The anchor edge does not move, so the text stays
            // where it is, and the height is the block's own.
            val pad = 0.5f
            val left = when {
                justified -> layoutFrame.left
                typography.alignment == Align.START -> layoutFrame.left
                typography.alignment == Align.CENTER -> layoutFrame.centerX - width / 2f - pad
                else -> layoutFrame.right - width - pad
            }
            val right = when {
                justified -> layoutFrame.right
                typography.alignment == Align.START -> layoutFrame.left + width + pad
                typography.alignment == Align.CENTER -> layoutFrame.centerX + width / 2f + pad
                else -> layoutFrame.right
            }
            Box(left, layoutFrame.centerY - half, right, layoutFrame.centerY + half)
        }
        // The inset the renderer applies is the outline width plus 2% of the
        // frame's short side, so the box is that much larger than the area the
        // text occupies. Auto-fit also needs room to keep the size it was drawn
        // at: a horizontal frame's width is its size cap, and its inner width
        // must hold the widest line. Solve the padding and that minimum width
        // together, because widening the frame changes the inset it gets.
        val stroke = typography.strokeWidth.coerceAtLeast(0f)
        val fitted = layout.fontSize
        val wantedWidth = if (typography.autoFit && !layout.vertical && typography.alignment != Align.JUSTIFY) {
            maxOf(layout.maxLineWidth, fitted) + 1f
        } else {
            0f
        }
        var box = tight
        repeat(6) {
            val edge = insetFor(box, stroke)
            var next = Box(tight.left - edge, tight.top - edge, tight.right + edge, tight.bottom + edge)
            val minWidth = wantedWidth + 2f * edge
            if (wantedWidth > 0f && next.width < minWidth) {
                next = when (typography.alignment) {
                    Align.START, Align.JUSTIFY -> Box(next.left, next.top, next.left + minWidth, next.bottom)
                    Align.END -> Box(next.right - minWidth, next.top, next.right, next.bottom)
                    Align.CENTER -> Box(
                        next.centerX - minWidth / 2f,
                        next.top,
                        next.centerX + minWidth / 2f,
                        next.bottom,
                    )
                }
            }
            box = next
        }
        if (typography.autoFit && layout.vertical && box.height < fitted) return null
        // AUTO sets CJK vertically in a tall box and horizontally otherwise; a
        // crop that changes which one it is would lay the text out again.
        if (TextLayoutEngine.vertical(typography, text, box) != vertical) return null
        // The frame must be able to draw the text at the size it is drawn at; a
        // frame that would make auto-fit choose a smaller one would overflow.
        // (Auto-fit may reach a hair higher here, which is harmless: the crop
        // pins the size and the frame is the text's own bounds.)
        val candidate = layer.copy(box = box, autoFrame = false)
        val after = fittedFontSize(context, page, candidate, fontStack, defaults)
        if (after < fitted - 0.1f) return null
        return box
    }

    /**
     * What a layer draws: its translation, or its source when it has none yet
     * and Settings → Translation asks for the source. The stored scene is not
     * touched either way.
     */
    private fun displayText(layer: TextLayer, defaults: TextDefaults): String =
        layer.text.ifBlank { if (defaults.showSourceIfEmpty) layer.source else "" }

    /** Draws one layer; returns true when the text had to overflow its frame. */
    fun drawTextLayer(
        canvas: Canvas,
        context: Context,
        layer: TextLayer,
        frame: Box,
        fontStack: List<String>,
        defaults: TextDefaults,
        hitSink: ((TextHit) -> Unit)? = null,
    ): Boolean {
        val prepared = prepare(context, layer, frame, displayText(layer, defaults), fontStack, defaults)
        return drawPrepared(
            canvas,
            layer,
            frame,
            prepared.layout,
            prepared.layoutFrame,
            prepared.paint,
            prepared.rotateLatin,
            hitSink,
        )
    }

    /**
     * Measures [layer] for a drag, so the frames that follow can draw it without
     * fitting the text again (1.323). Only the frame's size matters here, which
     * is why moving a box reuses the result and resizing does not.
     */
    fun measure(
        context: Context,
        layer: TextLayer,
        frame: Box,
        fontStack: List<String>,
        defaults: TextDefaults,
    ): Measured = Measured(
        prepare(context, layer, frame, displayText(layer, defaults), fontStack, defaults),
    )

    /**
     * Draws a layer measured by [measure] at [frame], which may sit anywhere: the
     * layout frame is rebuilt from it, so the text is placed where the box is.
     */
    fun drawMeasured(
        canvas: Canvas,
        layer: TextLayer,
        frame: Box,
        measured: Measured,
        hitSink: ((TextHit) -> Unit)? = null,
    ): Boolean {
        val prepared = measured.prepared
        val inner = innerFrame(frame, layer.typography.strokeWidth)
        val layoutFrame = if (prepared.rotateLatin) transposed(inner) else inner
        return drawPrepared(
            canvas,
            layer,
            frame,
            prepared.layout,
            layoutFrame,
            prepared.paint,
            prepared.rotateLatin,
            hitSink,
        )
    }

    private fun drawPrepared(
        canvas: Canvas,
        layer: TextLayer,
        frame: Box,
        layout: TextLayout,
        layoutFrame: Box,
        paint: Paint,
        rotateLatin: Boolean,
        hitSink: ((TextHit) -> Unit)?,
    ): Boolean {
        val typography = layer.typography

        // Colours are per layer; the app defaults only seed new text, so a
        // layer edited in Properties keeps what the user chose. There is no
        // global size override here any more.
        val fillColor = typography.color
        val borderColor = typography.strokeColor
        val borderWidth = typography.strokeWidth

        val rects = hitRects(layout, layoutFrame, paint, typography)
        hitSink?.invoke(TextHit(rects, rotateLatin))

        canvas.save()
        if (layer.angle != 0f) {
            canvas.rotate(layer.angle, frame.centerX, frame.centerY)
        }
        if (rotateLatin) {
            canvas.rotate(90f, frame.centerX, frame.centerY)
        }
        val layerAlpha = (layer.opacity.coerceIn(0f, 1f) * 255).toInt()
        // The colour carries its own alpha (a half-transparent fill, or a
        // transparent outline that hides the border). Paint.alpha replaces the
        // colour's alpha, so the two have to be multiplied here or a
        // transparent fill would render as opaque black.
        val fillAlpha = ((fillColor ushr 24) and 0xFFL).toInt() * layerAlpha / 255
        paint.alpha = fillAlpha.coerceIn(0, 255)

        if (borderWidth > 0f) {
            val borderAlpha = ((borderColor ushr 24) and 0xFFL).toInt() * layerAlpha / 255
            val stroke = Paint(paint).apply {
                style = Paint.Style.STROKE
                strokeWidth = borderWidth * 2f
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
                color = borderColor.toInt()
                alpha = borderAlpha.coerceIn(0, 255)
            }
            drawLayout(canvas, layout, layoutFrame, paint, stroke, typography)
        }
        drawLayout(canvas, layout, layoutFrame, paint, null, typography)
        canvas.restore()
        return layout.overflow
    }

    /** The frame with its axes swapped, for rotated Latin in vertical mode. */
    private fun transposed(frame: Box): Box {
        val halfWidth = frame.height / 2f
        val halfHeight = frame.width / 2f
        return Box(
            frame.centerX - halfWidth,
            frame.centerY - halfHeight,
            frame.centerX + halfWidth,
            frame.centerY + halfHeight,
        )
    }

    private fun drawLayout(
        canvas: Canvas,
        layout: TextLayout,
        frame: Box,
        paint: Paint,
        outline: Paint?,
        typography: Typography,
    ) {
        if (layout.vertical) {
            val columnWidth = layout.lineHeight
            val totalWidth = layout.columns.size * columnWidth
            val startX = verticalStartX(frame, columnWidth, totalWidth, typography.alignment)
            val step = columnStep(layout)
            layout.columns.forEachIndexed { columnIndex, column ->
                val x = startX - columnIndex * columnWidth
                var y = frame.top + layout.fontSize
                for (char in column) {
                    val glyph = char.toString()
                    val width = paint.measureText(glyph)
                    val drawX = x - width / 2f
                    outline?.let { canvas.drawText(glyph, drawX, y, it) }
                    canvas.drawText(glyph, drawX, y, paint)
                    y += step
                }
            }
            return
        }

        var baseline = firstBaseline(frame, layout, paint.fontMetrics)
        for ((index, line) in layout.lines.withIndex()) {
            val paragraphEnd = layout.paragraphEnds.getOrElse(index) {
                index == layout.lines.lastIndex
            }
            val pieces = if (typography.alignment == Align.JUSTIFY && !paragraphEnd) {
                justifiedPieces(line, frame, paint)
            } else {
                null
            }
            if (pieces != null) {
                for ((text, x) in pieces) {
                    outline?.let { canvas.drawText(text, x, baseline, it) }
                    canvas.drawText(text, x, baseline, paint)
                }
            } else {
                val width = paint.measureText(line)
                val x = horizontalX(frame, width, typography.alignment)
                outline?.let { canvas.drawText(line, x, baseline, it) }
                canvas.drawText(line, x, baseline, paint)
            }
            baseline += layout.lineHeight
        }
    }

    /**
     * The non-space runs of a justified line and where each starts. Every
     * internal run of whitespace is stretched equally to fill [frame]; leading
     * whitespace stays as indentation (trailing whitespace is already trimmed
     * by layout), so a last line is drawn left-aligned instead. Null when there
     * is nothing to stretch (no internal whitespace, or the line already fills
     * the frame).
     */
    private fun justifiedPieces(line: String, frame: Box, paint: Paint): List<Pair<String, Float>>? {
        if (line.isEmpty()) return null
        val runs = ArrayList<Pair<String, Boolean>>()
        var index = 0
        while (index < line.length) {
            val space = line[index].isWhitespace()
            var end = index + 1
            while (end < line.length && line[end].isWhitespace() == space) end++
            runs += line.substring(index, end) to space
            index = end
        }
        val extra = frame.width - paint.measureText(line)
        if (extra <= 0.5f) return null
        val gaps = runs.indices.filter { it > 0 && it < runs.lastIndex && runs[it].second }
        if (gaps.isEmpty()) return null
        val gapExtra = extra / gaps.size
        val pieces = ArrayList<Pair<String, Float>>(runs.size)
        var x = frame.left
        for ((runIndex, run) in runs.withIndex()) {
            val width = paint.measureText(run.first)
            if (!run.second) pieces += run.first to x
            x += width + if (runIndex in gaps) gapExtra else 0f
        }
        return pieces
    }

    /**
     * The cells each drawn line or column occupies, in [frame]'s space. This
     * must stay in step with [drawLayout]: a hit area that does not match the
     * drawing selects something that is not under the finger.
     */
    private fun hitRects(
        layout: TextLayout,
        frame: Box,
        paint: Paint,
        typography: Typography,
    ): List<Box> {
        if (layout.vertical) {
            val columnWidth = layout.lineHeight
            val totalWidth = layout.columns.size * columnWidth
            val startX = verticalStartX(frame, columnWidth, totalWidth, typography.alignment)
            val step = columnStep(layout)
            return layout.columns.mapIndexedNotNull { index, column ->
                if (column.isEmpty()) return@mapIndexedNotNull null
                val x = startX - index * columnWidth
                Box(
                    x - columnWidth / 2f,
                    frame.top,
                    x + columnWidth / 2f,
                    frame.top + column.length * step,
                )
            }
        }

        val rects = ArrayList<Box>(layout.lines.size)
        var baseline = firstBaseline(frame, layout, paint.fontMetrics)
        for ((index, line) in layout.lines.withIndex()) {
            if (line.isNotEmpty()) {
                val paragraphEnd = layout.paragraphEnds.getOrElse(index) {
                    index == layout.lines.lastIndex
                }
                val justified = typography.alignment == Align.JUSTIFY && !paragraphEnd &&
                    justifiedPieces(line, frame, paint) != null
                if (justified) {
                    rects += Box(
                        frame.left,
                        baseline - layout.lineHeight / 2f,
                        frame.right,
                        baseline + layout.lineHeight / 2f,
                    )
                } else {
                    val width = paint.measureText(line)
                    if (width > 0f) {
                        val x = horizontalX(frame, width, typography.alignment)
                        rects += Box(
                            x,
                            baseline - layout.lineHeight / 2f,
                            x + width,
                            baseline + layout.lineHeight / 2f,
                        )
                    }
                }
            }
            baseline += layout.lineHeight
        }
        return rects
    }

    /** Where a horizontal line of this layout starts. */
    private fun horizontalX(frame: Box, width: Float, alignment: Align): Float = when (alignment) {
        Align.START, Align.JUSTIFY -> frame.left
        Align.CENTER -> frame.centerX - width / 2f
        Align.END -> frame.right - width
    }

    /**
     * The centre of the first vertical column. Columns march leftwards from
     * the right edge for START; END has to start a whole block's width in from
     * the left edge or the block is drawn outside the frame.
     */
    private fun verticalStartX(
        frame: Box,
        columnWidth: Float,
        totalWidth: Float,
        alignment: Align,
    ): Float = when (alignment) {
        Align.START, Align.JUSTIFY -> frame.right - columnWidth / 2f
        Align.CENTER -> frame.centerX + totalWidth / 2f - columnWidth / 2f
        Align.END -> frame.left + totalWidth - columnWidth / 2f
    }

    private fun columnStep(layout: TextLayout): Float = layout.fontSize * 1.02f

    /** Baseline of the first horizontal line, with the block centred vertically. */
    private fun firstBaseline(frame: Box, layout: TextLayout, metrics: Paint.FontMetrics): Float {
        val blockHeight = layout.lines.size * layout.lineHeight
        return frame.centerY - blockHeight / 2f + layout.lineHeight / 2f -
            (metrics.ascent + metrics.descent) / 2f
    }

    fun colorOf(value: Long): Int = value.toInt()
}
