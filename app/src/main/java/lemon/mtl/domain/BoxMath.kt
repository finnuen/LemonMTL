package lemon.mtl.domain

import lemon.mtl.model.Box
import kotlin.math.abs

/** The eight grips drawn around a selected text box. */
enum class ResizeHandle {
    TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT;

    val movesLeft: Boolean get() = this == TOP_LEFT || this == LEFT || this == BOTTOM_LEFT
    val movesRight: Boolean get() = this == TOP_RIGHT || this == RIGHT || this == BOTTOM_RIGHT
    val movesTop: Boolean get() = this == TOP_LEFT || this == TOP || this == TOP_RIGHT
    val movesBottom: Boolean get() = this == BOTTOM_LEFT || this == BOTTOM || this == BOTTOM_RIGHT
}

/**
 * Box arithmetic shared by the canvas and the property panel. Pure Kotlin so
 * the drag maths can be unit-tested without a device.
 */
object BoxMath {

    /** Smallest box a resize may produce, in page pixels. */
    const val MIN_SIZE = 12f

    fun translate(box: Box, dx: Float, dy: Float): Box =
        Box(box.left + dx, box.top + dy, box.right + dx, box.bottom + dy)

    /**
     * Moves the edges [handle] controls by ([dx], [dy]) and keeps the opposite
     * edges where they were. Edges never cross: a handle dragged past the far
     * side stops at [minSize].
     */
    fun resize(box: Box, handle: ResizeHandle, dx: Float, dy: Float, minSize: Float = MIN_SIZE): Box {
        var left = box.left
        var top = box.top
        var right = box.right
        var bottom = box.bottom

        if (handle.movesLeft) left += dx
        if (handle.movesRight) right += dx
        if (handle.movesTop) top += dy
        if (handle.movesBottom) bottom += dy

        if (right - left < minSize) {
            if (handle.movesLeft) left = right - minSize else right = left + minSize
        }
        if (bottom - top < minSize) {
            if (handle.movesTop) top = bottom - minSize else bottom = top + minSize
        }
        return Box(left, top, right, bottom)
    }

    /** Keeps a box inside the page; used after a resize so a grip cannot leave the artwork. */
    fun clamp(box: Box, pageWidth: Int, pageHeight: Int): Box {
        val width = pageWidth.toFloat().coerceAtLeast(MIN_SIZE)
        val height = pageHeight.toFloat().coerceAtLeast(MIN_SIZE)
        val boxWidth = box.width.coerceAtMost(width)
        val boxHeight = box.height.coerceAtMost(height)
        val left = box.left.coerceIn(0f, width - boxWidth)
        val top = box.top.coerceIn(0f, height - boxHeight)
        return Box(left, top, left + boxWidth, top + boxHeight)
    }

    /** True when ([x], [y]) is within [radius] of a corner grip of [box]. */
    fun handleAt(box: Box, x: Float, y: Float, radius: Float): ResizeHandle? {
        val grips = listOf(
            ResizeHandle.TOP_LEFT to (box.left to box.top),
            ResizeHandle.TOP_RIGHT to (box.right to box.top),
            ResizeHandle.BOTTOM_RIGHT to (box.right to box.bottom),
            ResizeHandle.BOTTOM_LEFT to (box.left to box.bottom),
        )
        return grips
            .filter { (_, grip) -> abs(grip.first - x) <= radius && abs(grip.second - y) <= radius }
            .minByOrNull { (_, grip) -> abs(grip.first - x) + abs(grip.second - y) }
            ?.first
    }
}
