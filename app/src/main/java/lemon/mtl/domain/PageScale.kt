package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.Pt
import kotlin.math.abs
import kotlin.math.max

/**
 * Scales a page's layout data when its artwork is replaced by an image of the
 * same aspect ratio at another resolution (1.549).
 *
 * Cleanup and mask bitmaps need no scaling because the renderer draws them
 * into the full page rectangle; the rectangles and boxes that address the page
 * in pixels do, along with font sizes and border widths so the layout keeps
 * its relative appearance.
 */
object PageScale {

    /**
     * True when [newWidth] x [newHeight] has the same aspect ratio as the old
     * page, within a 1% ratio tolerance (1.549).
     */
    fun sameAspect(oldWidth: Int, oldHeight: Int, newWidth: Int, newHeight: Int): Boolean {
        if (oldWidth <= 0 || oldHeight <= 0 || newWidth <= 0 || newHeight <= 0) return false
        val sx = newWidth.toDouble() / oldWidth
        val sy = newHeight.toDouble() / oldHeight
        return abs(sx - sy) <= 0.01 * max(sx, sy)
    }

    /**
     * Returns [page] with its width/height set to [newWidth] x [newHeight] and
     * every page-pixel coordinate scaled by the x/y ratio (equal for a matching
     * aspect ratio; typography uses the average of the two). Does nothing to the
     * coordinates when the page has no usable old size.
     */
    fun scaled(page: Page, newWidth: Int, newHeight: Int): Page {
        if (newWidth <= 0 || newHeight <= 0) return page
        if (page.width <= 0 || page.height <= 0) return page.copy(width = newWidth, height = newHeight)
        val sx = newWidth.toFloat() / page.width.toFloat()
        val sy = newHeight.toFloat() / page.height.toFloat()
        if (sx == 1f && sy == 1f) return page.copy(width = newWidth, height = newHeight)
        val type = (sx + sy) / 2f

        fun box(value: Box) = Box(value.left * sx, value.top * sy, value.right * sx, value.bottom * sy)
        fun pt(value: Pt) = Pt(value.x * sx, value.y * sy)

        return page.copy(
            width = newWidth,
            height = newHeight,
            regions = page.regions.map { region ->
                region.copy(
                    box = box(region.box),
                    polygon = region.polygon.map(::pt),
                )
            },
            cleanupCleared = page.cleanupCleared.map(::box),
            text = page.text.map { layer ->
                layer.copy(
                    box = box(layer.box),
                    maskBox = layer.maskBox?.let(::box),
                    bubbleBox = layer.bubbleBox?.let(::box),
                    cleanupBoxes = layer.cleanupBoxes.map(::box),
                    typography = layer.typography.copy(
                        size = layer.typography.size * type,
                        sizeOverride = if (layer.typography.sizeOverride > 0f) {
                            layer.typography.sizeOverride * type
                        } else {
                            0f
                        },
                        strokeWidth = layer.typography.strokeWidth * type,
                    ),
                    breakSize = if (layer.breakSize > 0f) layer.breakSize * type else 0f,
                )
            },
        )
    }
}
