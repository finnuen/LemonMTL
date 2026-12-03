package lemon.mtl.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import lemon.mtl.domain.Frames
import lemon.mtl.model.Align
import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.Project
import lemon.mtl.model.TextDefaults
import lemon.mtl.model.TextLayer
import lemon.mtl.model.Typography

/**
 * Draws a page the way koharu composes it: artwork, then the cleanup overlay,
 * then each text layer fitted into its balloon or its own frame.
 *
 * [TextDefaults] seeds new layers and is passed down for compatibility; the
 * renderer applies no global size floor, so a box keeps its own exact size.
 */
object PageRenderer {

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
    ) {
        if (source != null) {
            canvas.drawBitmap(source, null, RectF(0f, 0f, page.width.toFloat(), page.height.toFloat()), null)
        }
        if (cleanup != null) {
            val alpha = (cleanupAlpha.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
            val paint = Paint().apply { this.alpha = alpha }
            canvas.drawBitmap(cleanup, null, RectF(0f, 0f, page.width.toFloat(), page.height.toFloat()), paint)
        }
        for (layer in page.text) {
            if (!layer.visible || layer.id == hiddenTextId) continue
            val text = layer.text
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
     * One layer's layout, paint and frame: shared by drawing and by the fitted
     * size the .khr export writes for it.
     */
    private class Prepared(
        val layout: TextLayout,
        val layoutFrame: Box,
        val paint: Paint,
        val rotateLatin: Boolean,
    )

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
        val edge = typography.strokeWidth.coerceAtLeast(0f) +
            minOf(frame.width, frame.height) * 0.02f
        val textFrame = if (frame.width > edge * 2f && frame.height > edge * 2f) {
            Box(frame.left + edge, frame.top + edge, frame.right - edge, frame.bottom - edge)
        } else {
            frame
        }
        val layoutFrame = when {
            rotateLatin -> transposed(textFrame)
            // A turned layer is laid out in a frame whose own turn fits the
            // box it occupies; laying it out in the whole box and then turning
            // it made the text overflow by the rotation's own growth.
            layer.angle != 0f -> uprightWithin(textFrame, layer.angle)
            else -> textFrame
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = FontProvider.forLayer(context, typography.font, fontStack, text)
            color = typography.color.toInt()
        }
        // An exact per-box size is drawn at that size; the size control has
        // already resized the frame to fit it. 0 keeps auto-fit.
        val layoutTypography = if (typography.autoFit && typography.sizeOverride > 0f) {
            typography.copy(autoFit = false, size = typography.sizeOverride)
        } else {
            typography
        }
        val layout = TextLayoutEngine.layout(
            text,
            layoutFrame,
            layoutTypography,
            paint,
            vertical = vertical && !rotateLatin,
        )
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
     * A turned layer and Latin set vertically (laid out in a transposed frame
     * and then rotated) are left alone: their text is positioned from the
     * box's own axes, so trimming would move it.
     */
    fun tightFrame(
        context: Context,
        page: Page,
        layer: TextLayer,
        fontStack: List<String>,
        defaults: TextDefaults,
    ): Box? {
        val text = layer.text
        if (text.isBlank()) return null
        if (layer.angle != 0f) return null
        val frame = frameFor(layer, page)
        if (frame.width <= 2f || frame.height <= 2f) return null
        val typography = layer.typography
        val vertical = TextLayoutEngine.vertical(typography, text, frame)
        if (vertical && !TextLayoutEngine.isCjk(text)) return null
        val prepared = prepare(context, layer, frame, text, fontStack, defaults)
        val layout = prepared.layout
        // A frame the text already overflows is not a box with empty space in
        // it; trimming it would move the break points.
        if (layout.overflow) return null
        val layoutFrame = prepared.layoutFrame
        val tight = if (layout.vertical) {
            val columns = layout.columns
            val longest = columns.maxOfOrNull { it.length } ?: 0
            if (longest == 0) return null
            val width = columns.size * layout.lineHeight
            val left = when (typography.alignment) {
                Align.START -> layoutFrame.right - width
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
            val width = layout.maxLineWidth
            if (width <= 0f) return null
            val half = layout.totalHeight / 2f
            // A hair of slack on the free sides only: the line breaker calls a
            // word wider than the frame a break, and the trimmed width is the
            // widest word's. The anchor edge does not move, so the text stays
            // where it is, and the height is the block's own.
            val pad = 0.5f
            val left = when (typography.alignment) {
                Align.START -> layoutFrame.left
                Align.CENTER -> layoutFrame.centerX - width / 2f - pad
                Align.END -> layoutFrame.right - width - pad
            }
            val right = when (typography.alignment) {
                Align.START -> layoutFrame.left + width + pad
                Align.CENTER -> layoutFrame.centerX + width / 2f + pad
                Align.END -> layoutFrame.right
            }
            Box(left, layoutFrame.centerY - half, right, layoutFrame.centerY + half)
        }
        // The renderer insets the frame by the outline width and 2% of its
        // short side before laying the text out, so the box is that much
        // larger than the area the text occupies.
        val stroke = typography.strokeWidth.coerceAtLeast(0f)
        var box = tight
        repeat(4) {
            val edge = stroke + 0.02f * minOf(box.width, box.height).coerceAtLeast(0f)
            box = Box(tight.left - edge, tight.top - edge, tight.right + edge, tight.bottom + edge)
        }
        // Auto-fit's maximum size is the frame's width (its height for
        // columns). A narrow short line trimmed to itself could be shrunk by
        // that cap, so the text keeps the room it was drawn with. A fixed size
        // is not searched, so it needs no such room.
        val fitted = layout.fontSize
        if (typography.autoFit) {
            if (layout.vertical) {
                if (box.height < fitted) return null
            } else {
                val want = fitted * 2f
                if (box.width < want) {
                    box = when (typography.alignment) {
                        Align.START -> Box(box.left, box.top, box.left + want, box.bottom)
                        Align.END -> Box(box.right - want, box.top, box.right, box.bottom)
                        Align.CENTER -> Box(
                            box.centerX - want / 2f,
                            box.top,
                            box.centerX + want / 2f,
                            box.bottom,
                        )
                    }
                }
            }
        }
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
        val typography = layer.typography
        val prepared = prepare(context, layer, frame, layer.text, fontStack, defaults)
        val layout = prepared.layout
        val layoutFrame = prepared.layoutFrame
        val paint = prepared.paint
        val rotateLatin = prepared.rotateLatin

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

    /**
     * The largest upright rectangle that, turned by [angle] about its centre,
     * still fits [frame]. A turned drawing of a `w x h` rectangle has a
     * bounding box of `w|cos| + h|sin|` by `w|sin| + h|cos|`; solving that for
     * `w, h` gives the size the text can be laid out in before it is turned.
     * Near 45° the two solutions collapse, and a square is used.
     */
    private fun uprightWithin(frame: Box, angle: Float): Box {
        val radians = Math.toRadians(angle.toDouble())
        val c = kotlin.math.abs(kotlin.math.cos(radians)).toFloat()
        val s = kotlin.math.abs(kotlin.math.sin(radians)).toFloat()
        val width = frame.width.coerceAtLeast(1f)
        val height = frame.height.coerceAtLeast(1f)
        val denominator = c * c - s * s
        val upright = if (kotlin.math.abs(denominator) < 0.2f) {
            val side = (width + height) / (2f * (c + s).coerceAtLeast(0.1f))
            side to side
        } else {
            val a = (width * c - height * s) / denominator
            val b = (height * c - width * s) / denominator
            a.coerceIn(width * 0.25f, width) to b.coerceIn(height * 0.25f, height)
        }
        val cx = frame.centerX
        val cy = frame.centerY
        return Box(
            cx - upright.first / 2f,
            cy - upright.second / 2f,
            cx + upright.first / 2f,
            cy + upright.second / 2f,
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
        for (line in layout.lines) {
            val width = paint.measureText(line)
            val x = horizontalX(frame, width, typography.alignment)
            outline?.let { canvas.drawText(line, x, baseline, it) }
            canvas.drawText(line, x, baseline, paint)
            baseline += layout.lineHeight
        }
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
        for (line in layout.lines) {
            if (line.isNotEmpty()) {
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
            baseline += layout.lineHeight
        }
        return rects
    }

    /** Where a horizontal line of this layout starts. */
    private fun horizontalX(frame: Box, width: Float, alignment: Align): Float = when (alignment) {
        Align.START -> frame.left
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
        Align.START -> frame.right - columnWidth / 2f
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
