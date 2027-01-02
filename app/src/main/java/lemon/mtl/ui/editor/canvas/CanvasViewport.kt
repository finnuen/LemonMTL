package lemon.mtl.ui.editor.canvas

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pan/zoom state for the canvas, shared with the zoom controls in the bottom
 * bar. Page pixels and screen pixels are converted here and nowhere else.
 *
 * The page is centred when it fits. When it is larger it can be dragged until
 * an edge reaches the middle of the view — not merely until it reaches the
 * viewport edge — so a corner can be centred to work on it. `constrain` is the
 * single place that rule lives.
 */
@Stable
class CanvasViewport {

    data class Snapshot(val scale: Float, val offset: Offset)

    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    private var viewSize = Size.Zero
    private var pageWidth = 1f
    private var pageHeight = 1f

    /**
     * Inline editing may centre a box even when the page fits the screen (or
     * the box sits near an edge): the normal rule would snap a smaller page
     * back to the middle. The range is widened to include the focus target
     * until the editor closes and restores the snapshot.
     */
    private var freeFocus = false
    private var focusOffset: Offset? = null

    /**
     * The viewport has been fitted once. It lives here, not in the canvas, so
     * turning the page does not re-fit and throw away the zoom.
     */
    var hasFitted by mutableStateOf(false)
    /** The next page should be fitted to the screen (a *Go to page* jump). */
    var fitRequested by mutableStateOf(false)

    /**
     * Keep the same ratio between the page and the screen when turning pages:
     * zoomed to twice the fit on one page, the next page starts at twice its
     * own fit too. It is toggled by holding the zoom percentage button.
     */
    var lockAcrossPages by mutableStateOf(false)
        private set

    fun toggleLockAcrossPages() {
        lockAcrossPages = !lockAcrossPages
    }

    val zoomPercent: Int get() = (scale * 100).roundToInt()

    /** How much larger than a fit-to-screen view the current zoom is. */
    fun relativeToFit(): Float {
        if (viewSize.width <= 0f || viewSize.height <= 0f) return 1f
        val fitted = min(viewSize.width / pageWidth, viewSize.height / pageHeight)
            .coerceAtLeast(0.0001f)
        return scale / fitted
    }

    /** Fits the page, then applies [ratio] of that fit about its centre. */
    fun applyRelativeZoom(ratio: Float) {
        if (viewSize.width <= 0f || viewSize.height <= 0f) return
        freeFocus = false
        focusOffset = null
        val fitted = min(viewSize.width / pageWidth, viewSize.height / pageHeight)
        scale = (fitted * ratio.coerceAtLeast(0.01f)).coerceIn(MIN_SCALE, MAX_SCALE)
        offset = Offset(
            (viewSize.width - pageWidth * scale) / 2f,
            (viewSize.height - pageHeight * scale) / 2f,
        )
        constrain()
    }

    /** True when the whole page fits inside the view at the current zoom. */
    fun isFittedOrSmaller(): Boolean {
        if (viewSize.width <= 0f || viewSize.height <= 0f) return false
        val epsilon = 0.5f
        return pageWidth * scale <= viewSize.width + epsilon &&
            pageHeight * scale <= viewSize.height + epsilon
    }

    fun toPage(position: Offset): Offset = Offset((position.x - offset.x) / scale, (position.y - offset.y) / scale)

    fun toScreen(position: Offset): Offset = Offset(position.x * scale + offset.x, position.y * scale + offset.y)

    fun attachView(size: Size, pageWidth: Int, pageHeight: Int) {
        viewSize = size
        this.pageWidth = pageWidth.coerceAtLeast(1).toFloat()
        this.pageHeight = pageHeight.coerceAtLeast(1).toFloat()
        constrain()
    }

    /** Fits the whole page into the view and centres it. */
    fun fit() {
        if (viewSize.width <= 0f || viewSize.height <= 0f) return
        freeFocus = false
        focusOffset = null
        val fitted = min(viewSize.width / pageWidth, viewSize.height / pageHeight).coerceIn(MIN_SCALE, MAX_SCALE)
        scale = fitted
        offset = Offset(
            (viewSize.width - pageWidth * fitted) / 2f,
            (viewSize.height - pageHeight * fitted) / 2f,
        )
    }

    /**
     * Fits a page rectangle into a third of the view and centres it, so the
     * tighter axis is split one third box, one third either side. Used by the
     * inline text editor: the box fills a third of the canvas, with room around
     * it, and a box smaller or larger than that is zoomed to the same share -
     * there is no 250 % ceiling, only the viewport's own limits (1.313).
     */
    fun focusOn(rect: Rect) {
        if (viewSize.width <= 0f || viewSize.height <= 0f) return
        val width = rect.width.coerceAtLeast(1f)
        val height = rect.height.coerceAtLeast(1f)
        val share = 1f / 3f
        val widthFit = viewSize.width * share / width
        val heightFit = viewSize.height * share / height
        scale = min(widthFit, heightFit).coerceIn(MIN_SCALE, MAX_SCALE)
        val target = Offset(
            viewSize.width / 2f - rect.center.x * scale,
            viewSize.height / 2f - rect.center.y * scale,
        )
        freeFocus = true
        focusOffset = target
        offset = target
        constrain()
    }

    fun snapshot(): Snapshot = Snapshot(scale, offset)

    fun restore(snapshot: Snapshot) {
        freeFocus = false
        focusOffset = null
        scale = snapshot.scale.coerceIn(MIN_SCALE, MAX_SCALE)
        offset = snapshot.offset
        constrain()
    }

    fun panBy(delta: Offset) {
        offset += delta
        constrain()
    }

    fun zoomBy(factor: Float) {
        if (viewSize == Size.Zero) return
        zoomAt(factor, Offset(viewSize.width / 2f, viewSize.height / 2f))
    }

    fun zoomAt(factor: Float, anchor: Offset) {
        val next = (scale * factor).coerceIn(MIN_SCALE, MAX_SCALE)
        val pageAnchor = toPage(anchor)
        scale = next
        offset = Offset(anchor.x - pageAnchor.x * next, anchor.y - pageAnchor.y * next)
        constrain()
    }

    /** Two-finger pinch: zoom about the centroid and follow the pan in one step. */
    fun applyGesture(zoom: Float, pan: Offset, centroid: Offset) {
        val next = (scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
        val anchor = toPage(centroid)
        scale = next
        offset = Offset(
            centroid.x - anchor.x * next + pan.x,
            centroid.y - anchor.y * next + pan.y,
        )
        constrain()
    }

    /**
     * Centred when it fits. When it is larger, the page may be dragged until
     * an edge sits in the middle of the view, so the far edge/corner can be
     * brought into the middle instead of stopping at the viewport border.
     */
    private fun constrain() {
        if (viewSize.width <= 0f || viewSize.height <= 0f) return
        val width = pageWidth * scale
        val height = pageHeight * scale
        val halfWidth = viewSize.width / 2f
        val halfHeight = viewSize.height / 2f
        val x = if (freeFocus) {
            // Inline editing: let the page sit anywhere that centres a point
            // inside it, including a page smaller than the view, and include
            // the focus target itself so a box at the very edge still centres.
            val min = minOf(halfWidth - width, focusOffset?.x ?: halfWidth)
            val max = maxOf(halfWidth, focusOffset?.x ?: halfWidth)
            offset.x.coerceIn(min, max)
        } else if (width <= viewSize.width) {
            (viewSize.width - width) / 2f
        } else {
            offset.x.coerceIn(halfWidth - width, halfWidth)
        }
        val y = if (freeFocus) {
            val min = minOf(halfHeight - height, focusOffset?.y ?: halfHeight)
            val max = maxOf(halfHeight, focusOffset?.y ?: halfHeight)
            offset.y.coerceIn(min, max)
        } else if (height <= viewSize.height) {
            (viewSize.height - height) / 2f
        } else {
            offset.y.coerceIn(halfHeight - height, halfHeight)
        }
        offset = Offset(x, y)
    }

    companion object {
        const val MIN_SCALE = 0.05f
        const val MAX_SCALE = 8f
    }
}
