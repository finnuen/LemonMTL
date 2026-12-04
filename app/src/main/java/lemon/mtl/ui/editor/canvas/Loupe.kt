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
 * Whether the glass belongs below the finger for this stroke. Chosen once on
 * the first frame and latched for the whole stroke: deciding every frame made
 * the disc jump from one side to the other when the finger crossed the
 * threshold, which is the small snap a held brush could show.
 */
fun DrawScope.brushLoupeBelow(at: Offset, brushRadius: Float): Boolean {
    val maxRadius = min(size.width, size.height) * 0.45f
    val outer = BRUSH_LOUPE_RADIUS.toPx().coerceAtMost(maxRadius)
    val lift = brushRadius + outer + BRUSH_LOUPE_GAP
    return at.y - lift - outer <= 0f
}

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
    below: Boolean,
    live: LiveStroke? = null,
) {
    if (pageScale <= 0f) return
    val maxRadius = min(size.width, size.height) * 0.45f
    val outer = BRUSH_LOUPE_RADIUS.toPx().coerceAtMost(maxRadius)
    if (outer <= 1f) return
    val inner = outer * BRUSH_LOUPE_INNER

    // Above the finger, unless there is no room there, then below it. The side
    // is latched by the caller so a held stroke cannot flip the glass.
    val margin = outer + 8f
    val lift = brushRadius + outer + BRUSH_LOUPE_GAP
    val cx = at.x.coerceIn(margin, (size.width - margin).coerceAtLeast(margin))
    val cy = if (below) at.y + lift else at.y - lift
    val center = Offset(cx, cy.coerceIn(margin, (size.height - margin).coerceAtLeast(margin)))

    val disc = Path().apply {
        addOval(Rect(center.x - outer, center.y - outer, center.x + outer, center.y + outer))
    }
    // Screen pixels per page pixel inside the disc are chosen so the brush's
    // on-screen radius maps to [inner]: a bigger brush shows less page, not a
    // bigger glass. A zero brush falls back to a plain magnified sample.
    val zoom = if (brushRadius > 0.5f) inner / brushRadius else 1f
    val half = (outer / (zoom * pageScale)).coerceAtLeast(1f)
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
    // The finger is not always the disc centre: at a page edge the source
    // rectangle is clamped, and the brush ring stayed in the middle while the
    // artwork moved under it. Map the page point through the same source
    // offset the sample uses, so the ring sits on the brush's real place.
    val brushCenter = if (image != null) {
        Offset(
            dstOffset.x + (pagePoint.x - sx) * perPage,
            dstOffset.y + (pagePoint.y - sy) * perPage,
        )
    } else {
        center
    }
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
    // The brush, at the loupe's magnification and at its mapped place. The
    // ring is clipped to the glass so a brush at a page edge does not paint a
    // circle over the canvas outside it.
    val shown = brushRadius * perPage / pageScale
    if (shown > 1f) {
        clipPath(disc) {
            drawCircle(Color.Black.copy(alpha = 0.55f), shown, brushCenter, style = Stroke(3.5f))
            drawCircle(Color.White, shown, brushCenter, style = Stroke(1.8f))
        }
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
