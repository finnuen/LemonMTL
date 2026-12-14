package lemon.mtl.ui.editor.canvas

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import lemon.mtl.model.Box
import lemon.mtl.ui.theme.LemonColors
import lemon.mtl.vm.Tool

/** How much the eyedropper's loupe magnifies what is on screen. */
private const val LOUPE_ZOOM = 5f
private val LOUPE_RADIUS = 56.dp

/**
 * The brush loupe's radius: fixed, so choosing a fat brush does not turn the
 * glass into a big disc that covers the page. The brush is drawn at a quarter of
 * it, and the magnification is chosen to keep that 4:1 ratio whatever the brush
 * (a 160 px brush is shown smaller than life, a 16 px one magnified).
 */
private val BRUSH_LOUPE_RADIUS = 62.dp

/** The brush's circle inside the glass is this share of the outer radius. */
private const val BRUSH_LOUPE_INNER = 0.25f

/** Clear space between the brush's edge and the loupe's, in canvas pixels. */
private const val BRUSH_LOUPE_GAP = 88f

/**
 * The stroke being made, for the loupe to draw over its sample.
 *
 * The loupe magnifies the composite, and the composite is repainted on
 * release - so without this a line being erased still shows in the glass
 * while the canvas below already has it gone.
 */
data class LiveStroke(
    val boxes: List<Pair<Box, Float>>,
    val tool: Tool,
    val brushColor: Long,
    /** The remove brush's highlighter, matching the canvas preview. */
    val highlight: Color,
    /** The page without its cleanup overlay, for the eraser's reveal. */
    val artwork: ImageBitmap?,
)

/**
 * The brush-side loupe, built like the eyedropper's: a magnified disc **above**
 * the finger, so the finger does not cover the very place being aimed at. What
 * replaces the eyedropper's crosshair is the brush itself — a circle at the
 * loupe's magnification, exactly where the brush will land — with the brush's
 * true footprint left on the canvas below it.
 *
 * The glass has a fixed radius ([BRUSH_LOUPE_RADIUS]). The brush is always a
 * quarter of it ([BRUSH_LOUPE_INNER]), so the magnification follows the brush:
 * a 16 px brush is magnified, a 160 px one is shown below 100 %. [at] is the
 * finger in canvas pixels, [pagePoint] the same place in page pixels, and
 * [brushRadius] the brush's true on-screen radius.
 */
fun DrawScope.drawBrushLoupe(
    image: ImageBitmap?,
    at: Offset,
    pagePoint: Offset,
    pageScale: Float,
    brushRadius: Float,
    colors: LemonColors,
    live: LiveStroke? = null,
    /** How far above the canvas the glass may reach; see [drawLoupe] (1.359). */
    topInset: Float = 0f,
) {
    if (pageScale <= 0f) return
    val maxRadius = min(size.width, size.height) * 0.45f
    val outer = BRUSH_LOUPE_RADIUS.toPx().coerceAtMost(maxRadius)
    if (outer <= 1f) return
    val inner = outer * BRUSH_LOUPE_INNER

    // Above the finger, clamped at the top and the sides like the eyedropper's
    // disc: it covers the run bar rather than flipping below the finger (1.359).
    val margin = outer + 8f
    val lift = brushRadius + outer + BRUSH_LOUPE_GAP
    val cx = at.x.coerceIn(margin, (size.width - margin).coerceAtLeast(margin))
    val top = topInset + margin
    val bottom = (size.height - margin).coerceAtLeast(top)
    val cy = (at.y - lift).coerceIn(top, bottom)
    val center = Offset(cx, cy)

    val disc = Path().apply {
        addOval(Rect(center.x - outer, center.y - outer, center.x + outer, center.y + outer))
    }
    // Screen pixels per page pixel inside the disc are chosen so the brush's
    // on-screen radius maps to [inner]: a bigger brush shows less page, not a
    // bigger glass. A zero brush falls back to a plain magnified sample.
    val zoom = if (brushRadius > 0.5f) inner / brushRadius else 1f
    val half = (outer / (zoom * pageScale)).coerceAtLeast(1f)
    val perPage = outer / half
    // The sample window is the page around the finger, unclamped: at a page
    // edge the page simply stops inside the glass and the background shows
    // beyond it, so the brush ring stays under the finger. Clamping the window
    // instead slid the artwork out from beneath the ring.
    val left = pagePoint.x - half
    val pageTop = pagePoint.y - half
    val dstLeft = center.x - outer
    val dstTop = center.y - outer
    clipPath(disc) {
        drawCircle(colors.canvas, outer, center)
        if (image != null) {
            drawWindow(image, left, pageTop, half * 2f, dstLeft, dstTop, perPage)
            // The stroke so far, in the same magnified space: erased lettering
            // disappears from the glass as it disappears from the page.
            val stroke = live
            if (stroke != null && stroke.boxes.isNotEmpty()) {
                val path = Path()
                for ((box, _) in stroke.boxes) {
                    path.addOval(
                        Rect(
                            dstLeft + (box.left - left) * perPage,
                            dstTop + (box.top - pageTop) * perPage,
                            dstLeft + (box.right - left) * perPage,
                            dstTop + (box.bottom - pageTop) * perPage,
                        ),
                    )
                }
                when (stroke.tool) {
                    Tool.ERASER -> stroke.artwork?.let { art ->
                        clipPath(path) {
                            drawWindow(art, left, pageTop, half * 2f, dstLeft, dstTop, perPage)
                        }
                    }

                    Tool.REMOVE -> {
                        // One 50 % trail, like the canvas highlighter; the old
                        // per-dab outline read as a cluster of rings (1.361).
                        drawPath(path, stroke.highlight.copy(alpha = 0.5f))
                    }

                    else -> drawPath(path, Color(stroke.brushColor))
                }
            }
        }
    }
    // The loupe itself: a dark under-stroke and a white over-stroke, so the
    // edge reads on white paper and on black tone alike.
    drawCircle(Color.Black.copy(alpha = 0.5f), outer, center, style = Stroke(5f))
    drawCircle(Color.White, outer, center, style = Stroke(2f))
    // The brush, at the loupe's magnification and centred on the finger: the
    // ring is clipped to the glass so a brush at a page edge does not paint a
    // circle over the canvas outside it.
    val shown = brushRadius * perPage / pageScale
    if (shown > 1f) {
        clipPath(disc) {
            drawCircle(Color.Black.copy(alpha = 0.55f), shown, center, style = Stroke(3.5f))
            drawCircle(Color.White, shown, center, style = Stroke(1.8f))
        }
    }
}

/**
 * Draws the part of [image] a magnified window covers, and leaves the rest of
 * the window alone.
 *
 * [left] and [top] are the window's corner in page pixels and are deliberately
 * *not* clamped to the bitmap: a loupe at a page edge shows the page ending and
 * the canvas colour beyond it, which is what keeps the brush ring and the
 * eyedropper's crosshair on the pixel they actually address.
 */
private fun DrawScope.drawWindow(
    image: ImageBitmap,
    left: Float,
    top: Float,
    size: Float,
    dstLeft: Float,
    dstTop: Float,
    perPage: Float,
    filterQuality: FilterQuality = FilterQuality.None,
) {
    val x0 = left.coerceAtLeast(0f)
    val y0 = top.coerceAtLeast(0f)
    val x1 = (left + size).coerceAtMost(image.width.toFloat())
    val y1 = (top + size).coerceAtMost(image.height.toFloat())
    if (x1 <= x0 || y1 <= y0) return
    // Whole source pixels, rounded outwards so no seam shows. The destination
    // is built from the same rectangle, edge by edge, so its edges land on the
    // source's and rounding cannot open a one-pixel gap.
    val sx = floor(x0).toInt()
    val sy = floor(y0).toInt()
    val sw = ceil(x1).toInt() - sx
    val sh = ceil(y1).toInt() - sy
    val dx = dstLeft + (sx - left) * perPage
    val dy = dstTop + (sy - top) * perPage
    val ix = dx.roundToInt()
    val iy = dy.roundToInt()
    drawImage(
        image = image,
        srcOffset = IntOffset(sx, sy),
        srcSize = IntSize(sw, sh),
        dstOffset = IntOffset(ix, iy),
        dstSize = IntSize(
            (dx + sw * perPage).roundToInt() - ix,
            (dy + sh * perPage).roundToInt() - iy,
        ),
        filterQuality = filterQuality,
    )
}

/**
 * The eyedropper's loupe: a magnified disc above the finger, a crosshair on
 * the pixel the release will take, and a swatch of that pixel's colour.
 *
 * [pickAt] is the finger in canvas pixels and [pagePoint] the same place in
 * page pixels; [pageScale] is the on-screen page zoom, so the disc always
 * magnifies by [LOUPE_ZOOM] whatever the canvas is zoomed to. Draw it last so
 * it sits over the page and the selection chrome.
 */
fun DrawScope.drawLoupe(
    image: ImageBitmap?,
    pickAt: Offset,
    pagePoint: Offset,
    pageScale: Float,
    sample: Long?,
    colors: LemonColors,
    /** Radius of a ring around the finger (a brush); the disc sits above it. */
    ringRadius: Float = 0f,
    /** Magnification relative to the canvas; 5x for the eyedropper, 1x for the text box (1.358). */
    zoom: Float = LOUPE_ZOOM,
    /**
     * The text box's glass matches the canvas, so it samples smoothly; the
     * brush and the eyedropper keep crisp nearest-neighbour pixels (1.358).
     */
    filterQuality: FilterQuality = FilterQuality.None,
    /**
     * How far above the canvas's top edge the glass may reach, in canvas
     * pixels (a negative value is the height of the bars it may cover). The
     * editor passes the title and run bars' height, so the disc can cover both
     * and still stop under the notification bar instead of flipping below the
     * finger (1.360).
     */
    topInset: Float = 0f,
    /** The box being drawn, in page pixels; its dashed edge shows in the glass (1.355). */
    draft: Rect? = null,
) {
    if (pageScale <= 0f) return
    val radius = LOUPE_RADIUS.toPx()
    val lift = if (ringRadius > 0f) ringRadius + radius + 10f else radius * 1.55f
    val margin = radius + 8f
    val top = topInset + margin
    val bottom = (size.height - margin).coerceAtLeast(top)
    val cx = pickAt.x.coerceIn(margin, (size.width - margin).coerceAtLeast(margin))
    // The disc stays above the finger and clamps at the top, like it clamps at
    // the sides; it does not flip below when it reaches the bar (1.359).
    val cy = pickAt.y - lift
    val center = Offset(cx, cy.coerceIn(top, bottom))
    val circle = Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius)
    val disc = Path().apply { addOval(circle) }

    // Page pixels across the disc: the on-screen radius divided by both the
    // page zoom and the magnification.
    val half = (radius / (zoom * pageScale)).coerceAtLeast(1f)
    val perPage = radius / half
    val left = pagePoint.x - half
    val pageTop = pagePoint.y - half
    val dstLeft = center.x - radius
    val dstTop = center.y - radius

    clipPath(disc) {
        drawCircle(colors.canvas, radius, center)
        if (image != null) {
            // The page around the picked pixel, with the background showing at
            // a page edge: the crosshair, like the brush ring, stays on the
            // pixel the release reads instead of the page sliding under it.
            drawWindow(
                image = image,
                left = left,
                top = pageTop,
                size = half * 2f,
                dstLeft = dstLeft,
                dstTop = dstTop,
                perPage = perPage,
                filterQuality = filterQuality,
            )
        }
        if (draft != null) {
            // The box being drawn, in the glass: its dashed edge and
            // transparent fill, so the shape is visible while the finger
            // covers the corner (1.355).
            drawDraft(
                Rect(
                    dstLeft + (draft.left - left) * perPage,
                    dstTop + (draft.top - pageTop) * perPage,
                    dstLeft + (draft.right - left) * perPage,
                    dstTop + (draft.bottom - pageTop) * perPage,
                ),
                colors.primary,
            )
        }
    }

    // Ring and crosshair with dark under-strokes, so they read on white
    // margins and on black screentone alike.
    drawCircle(Color.Black.copy(alpha = 0.35f), radius + 2f, center, style = Stroke(6f))
    drawCircle(Color.White, radius, center, style = Stroke(2.5f))

    val tick = radius * 0.16f
    val gap = radius * 0.06f
    val marks = listOf(
        Offset(center.x - tick, center.y) to Offset(center.x - gap, center.y),
        Offset(center.x + gap, center.y) to Offset(center.x + tick, center.y),
        Offset(center.x, center.y - tick) to Offset(center.x, center.y - gap),
        Offset(center.x, center.y + gap) to Offset(center.x, center.y + tick),
    )
    for ((from, to) in marks) {
        drawLine(Color.Black.copy(alpha = 0.5f), from, to, strokeWidth = 4.5f)
        drawLine(Color.White, from, to, strokeWidth = 2f)
    }

    if (sample != null) {
        val swatch = center + Offset(radius * 0.72f, radius * 0.72f)
        val dot = radius * 0.2f
        drawCircle(Color.Black.copy(alpha = 0.35f), dot + 2f, swatch)
        drawCircle(Color(sample), dot, swatch)
        drawCircle(Color.White, dot + 2f, swatch, style = Stroke(2f))
    }
}
