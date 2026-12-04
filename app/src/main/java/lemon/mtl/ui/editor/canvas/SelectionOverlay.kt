package lemon.mtl.ui.editor.canvas

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min

/** Screen-space corners of a selected box, in grip order. */
fun gripPoints(rect: Rect): List<Offset> = listOf(
    rect.topLeft, rect.topRight,
    rect.bottomLeft, rect.bottomRight,
)

/** How far above a box the rotate grip sits, in dp. */
const val ROTATE_GRIP_DP = 26f

/** The round handle above a box that turns it. */
fun DrawScope.drawRotateGrip(center: Offset, color: Color, radius: Float = 6f) {
    drawCircle(Color.White, radius = radius, center = center)
    drawCircle(color, radius = radius, center = center, style = Stroke(1.5f))
}

fun DrawScope.drawSelection(rect: Rect, color: Color, strokeWidth: Float, grips: Boolean) {
    drawRect(color, topLeft = rect.topLeft, size = rect.size, style = Stroke(strokeWidth))
    if (!grips) return
    val size = 12f
    for (point in gripPoints(rect)) {
        val topLeft = Offset(point.x - size / 2f, point.y - size / 2f)
        drawRect(Color.White, topLeft = topLeft, size = Size(size, size))
        drawRect(color, topLeft = topLeft, size = Size(size, size), style = Stroke(1.5f))
    }
}

fun DrawScope.drawDraft(rect: Rect, color: Color) {
    drawRect(color.copy(alpha = 0.12f), topLeft = rect.topLeft, size = rect.size)
    drawDashedRect(rect, color, 1.5.dp)
}

fun DrawScope.drawBrushCursor(center: Offset, radius: Float, color: Color) {
    // A black under-stroke and a white over-stroke: one of the two always reads,
    // on white paper and on black screentone alike. A thin colour ring marks the
    // tool's own colour just outside them.
    drawCircle(Color.Black.copy(alpha = 0.55f), radius, center, style = Stroke(3.5f))
    drawCircle(Color.White.copy(alpha = 0.95f), radius, center, style = Stroke(1.8f))
    drawCircle(color.copy(alpha = 0.85f), radius + 2f, center, style = Stroke(1f))
    val dot = 2.5f
    drawCircle(Color.Black.copy(alpha = 0.5f), dot + 1.5f, center)
    drawCircle(Color.White, dot, center)
}

/**
 * A dashed outline in screen space. The dash and its stroke are in dp, not raw
 * pixels: at 2.5 px the on-demand border was a hairline on a 2.75x display and
 * read as a faint smudge over screentone.
 */
fun DrawScope.drawDashedRect(rect: Rect, color: Color, width: Dp) {
    val thickness = width.toPx()
    val dash = 5.dp.toPx()
    val step = dash + 3.dp.toPx()
    var x = rect.left
    while (x < rect.right) {
        val end = min(x + dash, rect.right)
        drawLine(color, Offset(x, rect.top), Offset(end, rect.top), strokeWidth = thickness)
        drawLine(color, Offset(x, rect.bottom), Offset(end, rect.bottom), strokeWidth = thickness)
        x += step
    }
    var y = rect.top
    while (y < rect.bottom) {
        val end = min(y + dash, rect.bottom)
        drawLine(color, Offset(rect.left, y), Offset(rect.left, end), strokeWidth = thickness)
        drawLine(color, Offset(rect.right, y), Offset(rect.right, end), strokeWidth = thickness)
        y += step
    }
}
