package lemon.mtl.ui.editor.canvas

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import lemon.mtl.domain.Frames
import lemon.mtl.domain.ResizeHandle
import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.TextLayer

/**
 * Everything a gesture in progress needs, held outside the pointer loop so the
 * draw pass can show the same preview.
 */
class CanvasInteraction {

    var draggingId by mutableStateOf<String?>(null)
    var dragDelta by mutableStateOf(Offset.Zero)

    var resizingId by mutableStateOf<String?>(null)
    var resizeHandle by mutableStateOf<ResizeHandle?>(null)
    var resizeBox by mutableStateOf<Box?>(null)

    var rotatingId by mutableStateOf<String?>(null)
    /** Live angle in degrees while the rotate grip is held. */
    var rotateAngle by mutableStateOf<Float?>(null)

    var draft by mutableStateOf<Rect?>(null)
    /** Screen point under the Text tool's drafting finger; the loupe follows it (1.354). */
    var draftAt by mutableStateOf<Offset?>(null)
    /** Screen-space marquee rectangle while an empty-canvas drag selects boxes. */
    var marquee by mutableStateOf<Rect?>(null)
    var strokeBoxes by mutableStateOf<List<Pair<Box, Float>>>(emptyList())
    var brushAt by mutableStateOf<Offset?>(null)
    /** Screen point under the eyedropper; the loupe follows it while held. */
    var pickAt by mutableStateOf<Offset?>(null)

    /** Layer hidden from the composite while it is being dragged, resized or turned. */
    val hiddenLayerId: String? get() = draggingId ?: resizingId ?: rotatingId

    val active: Boolean get() = draggingId != null || resizingId != null || rotatingId != null

    fun reset() {
        draggingId = null
        dragDelta = Offset.Zero
        resizingId = null
        resizeHandle = null
        resizeBox = null
        rotatingId = null
        rotateAngle = null
        draft = null
        draftAt = null
        marquee = null
        strokeBoxes = emptyList()
        brushAt = null
        pickAt = null
    }

    /** The layer as it should be drawn mid-gesture, with its live frame and angle. */
    fun preview(page: Page, scale: Float): Pair<TextLayer, Box>? {
        val id = hiddenLayerId ?: return null
        val layer = page.text.firstOrNull { it.id == id } ?: return null
        val box = resizeBox ?: run {
            val frame = Frames.resolve(layer, page)
            Box(
                frame.left + dragDelta.x / scale,
                frame.top + dragDelta.y / scale,
                frame.right + dragDelta.x / scale,
                frame.bottom + dragDelta.y / scale,
            )
        }
        val resizing = resizingId != null
        return layer.copy(
            box = box,
            autoFrame = false,
            angle = rotateAngle ?: layer.angle,
            // A resize hands the font back to the frame; the release clears the
            // exact size for the same reason, so the live preview must do it
            // too or the text stays at the old size until the finger lifts.
            typography = if (resizing) {
                layer.typography.copy(autoFit = true, sizeOverride = 0f)
            } else {
                layer.typography
            },
            // The drag must re-wrap live: the lines a previous step or crop
            // kept belong to the old frame. The release keeps the preview's
            // lines instead (1.237).
            breakText = if (resizing) "" else layer.breakText,
            breakLines = if (resizing) emptyList() else layer.breakLines,
            breakParagraphEnds = if (resizing) emptyList() else layer.breakParagraphEnds,
        ) to box
    }
}
