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
import kotlin.math.min
import lemon.mtl.model.Box
import lemon.mtl.ui.theme.LemonColors
import lemon.mtl.vm.Tool

/** How much the loupe magnifies what is on screen. */
private const val LOUPE_ZOOM = 3f
private val LOUPE_RADIUS = 56.dp

/** The brush loupe: no smaller than this, and no larger than 45 % of the view. */
private val BRUSH_LOUPE_MIN = 62.dp
private const val BRUSH_LOUPE_ZOOM = 1.8f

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
 * [at] is the finger in canvas pixels, [pagePoint] the same place in page
 * pixels, and [brushRadius] the brush's true on-screen radius. The disc is
 * sized so the magnified brush fits inside it with a margin; below the minimum
 * a thin brush still gets a readable disc, and a fat one grows it until the
 * viewport caps it.
 */
fun DrawScope.drawBrushLoupe(
    image: ImageBitmap?,
    at: Offset,
    pagePoint: Offset,
    pageScale: Float,
    brushRadius: Float,
    colors: LemonColors,
    live: LiveStroke? = null,
) {
    if (pageScale <= 0f) return
    val maxRadius = min(size.width, size.height) * 0.45f
    val inLoupe = brushRadius * BRUSH_LOUPE_ZOOM
    val outer = (inLoupe * 2f).coerceAtLeast(BRUSH_LOUPE_MIN.toPx()).coerceAtMost(maxRadius)
    if (outer <= 0f) return

    // Above the finger, unless there is no room there, then below it.
    val margin = outer + 8f
    val lift = brushRadius + outer + BRUSH_LOUPE_GAP
    val cx = at.x.coerceIn(margin, (size.width - margin).coerceAtLeast(margin))
    val cy = if (at.y - lift - outer > 0f) at.y - lift else at.y + lift
    val center = Offset(cx, cy.coerceIn(margin, (size.height - margin).coerceAtLeast(margin)))

    val disc = Path().apply {
        addOval(Rect(center.x - outer, center.y - outer, center.x + outer, center.y + outer))
    }
    val half = (outer / (BRUSH_LOUPE_ZOOM * pageScale)).coerceAtLeast(1f)
    val span = (half * 2f).toInt().coerceAtLeast(1)
    val dstOffset = IntOffset((center.x - outer).toInt(), (center.y - outer).toInt())
    val dstSize = IntSize((outer * 2f).toInt(), (outer * 2f).toInt())
    var sx = 0
    var sy = 0
    if (image != null) {
        sx = (pagePoint.x - half).toInt().coerceIn(0, (image.width - span).coerceAtLeast(0))
        sy = (pagePoint.y - half).toInt().coerceIn(0, (image.height - span).coerceAtLeast(0))
    }
    // Screen pixels per page pixel inside the disc, for the live stroke.
    val perPage = (outer * 2f) / span.coerceAtLeast(1)
    clipPath(disc) {
        drawCircle(colors.canvas, outer, center)
        if (image != null) {
            drawImage(
                image = image,
                srcOffset = IntOffset(sx, sy),
                srcSize = IntSize(span, span),
                dstOffset = dstOffset,
                dstSize = dstSize,
                filterQuality = FilterQuality.None,
            )
            // The stroke so far, in the same magnified space: erased lettering
            // disappears from the glass as it disappears from the page.
            val stroke = live
            if (stroke != null && stroke.boxes.isNotEmpty()) {
                val path = Path()
                for ((box, _) in stroke.boxes) {
                    path.addOval(
                        Rect(
                            dstOffset.x + (box.left - sx) * perPage,
                            dstOffset.y + (box.top - sy) * perPage,
                            dstOffset.x + (box.right - sx) * perPage,
                            dstOffset.y + (box.bottom - sy) * perPage,
                        ),
                    )
                }
                when (stroke.tool) {
                    Tool.ERASER -> stroke.artwork?.let { art ->
                        clipPath(path) {
                            drawImage(
                                image = art,
                                srcOffset = IntOffset(sx, sy),
                                srcSize = IntSize(span, span),
                                dstOffset = dstOffset,
                                dstSize = dstSize,
                                filterQuality = FilterQuality.None,
                            )
                        }
                    }

                    Tool.REMOVE -> {
                        drawPath(path, stroke.highlight.copy(alpha = 0.35f))
                        drawPath(path, stroke.highlight.copy(alpha = 0.9f), style = Stroke(1.5f))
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
    // The brush, at the loupe's magnification: this is what the crosshair was.
    val shown = min(inLoupe, outer * 0.8f)
    if (shown > 1f) {
        drawCircle(Color.Black.copy(alpha = 0.55f), shown, center, style = Stroke(3.5f))
        drawCircle(Color.White, shown, center, style = Stroke(1.8f))
    }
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
) {
    if (pageScale <= 0f) return
    val radius = LOUPE_RADIUS.toPx()
    val lift = if (ringRadius > 0f) ringRadius + radius + 10f else radius * 1.55f
    val margin = radius + 8f
    val cx = pickAt.x.coerceIn(margin, (size.width - margin).coerceAtLeast(margin))
    // Above the finger, unless there is no room there.
    val cy = if (pickAt.y - lift - radius > 0f) pickAt.y - lift else pickAt.y + lift
    val center = Offset(cx, cy.coerceIn(margin, (size.height - margin).coerceAtLeast(margin)))
    val circle = Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius)
    val disc = Path().apply { addOval(circle) }

    // Page pixels across the disc: the on-screen radius divided by both the
    // page zoom and the magnification.
    val half = (radius / (LOUPE_ZOOM * pageScale)).coerceAtLeast(1f)
    val span = (half * 2f).toInt().coerceAtLeast(1)

    clipPath(disc) {
        drawCircle(colors.canvas, radius, center)
        if (image != null) {
            // Keep the source rectangle inside the bitmap; the disc shows a
            // little less page right at an edge, which is where the pick
            // returns nothing anyway.
            val sx = (pagePoint.x - half).toInt().coerceIn(0, (image.width - span).coerceAtLeast(0))
            val sy = (pagePoint.y - half).toInt().coerceIn(0, (image.height - span).coerceAtLeast(0))
            drawImage(
                image = image,
                srcOffset = IntOffset(sx, sy),
                srcSize = IntSize(span, span),
                dstOffset = IntOffset((center.x - radius).toInt(), (center.y - radius).toInt()),
                dstSize = IntSize((radius * 2f).toInt(), (radius * 2f).toInt()),
                filterQuality = FilterQuality.None,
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
