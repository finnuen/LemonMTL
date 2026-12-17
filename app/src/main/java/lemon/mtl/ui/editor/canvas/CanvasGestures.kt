package lemon.mtl.ui.editor.canvas

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import android.os.SystemClock
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import lemon.mtl.domain.BoxMath
import lemon.mtl.domain.Frames
import lemon.mtl.domain.ResizeHandle
import lemon.mtl.domain.Rotation
import lemon.mtl.domain.Selection
import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.vm.Tool
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The mutable inputs of the canvas gesture handler. A single instance is kept
 * for the life of the screen; the composable refreshes its fields on each
 * recomposition so the pointer loop always reads current state.
 */
class CanvasGestureHost(
    var page: Page,
    var tool: Tool,
    var selectedTexts: Set<String>,
    var brushSize: Float,
    val viewport: CanvasViewport,
    val interaction: CanvasInteraction,
) {
    var onSelect: (String?, Boolean) -> Unit = { _, _ -> }
    var onMove: (String, Float, Float) -> Unit = { _, _, _ -> }
    var onResize: (String, Box) -> Unit = { _, _ -> }
    var onRotate: (String, Float) -> Unit = { _, _ -> }
    var onCreateText: (Box) -> Unit = {}
    var onRemove: (List<Pair<Box, Float>>) -> Unit = {}
    var onPaint: (List<Pair<Box, Float>>, Boolean) -> Unit = { _, _ -> }
    var onPickColor: (Long) -> Unit = {}
    /** The page-bar eye is crossed: no text box is touchable at all (1.289). */
    var textHidden: Boolean = false
    var sample: (Offset) -> Long? = { null }
    /** Layer whose drawn text is at a page point, or null; see [hitText]. */
    var textAt: (Float, Float, Float) -> String? = { _, _, _ -> null }
    /** The layer whose inline editor is open, or null. A canvas gesture does
     *  not close it: the box can be dragged, resized, rotated, panned to or
     *  zoomed around while its text is typed; another box takes the editor. */
    var editingId: String? = null
    /** Commit the open editor but leave the canvas where it is. */
    var onHandOffEdit: () -> Unit = {}
    var onEditText: (String) -> Unit = {}
    /** Long press on a box: show its Select / Hide / Delete menu at a screen point. */
    var onLongPress: (String, Offset, Set<String>) -> Unit = { _, _, _ -> }
    /** Take the open long-press menu away, e.g. when the drag resumes. */
    var onDismissLayerMenu: () -> Unit = {}
    /** Select the union the menu's Select action asks for. */
    var onSelectMany: (Set<String>) -> Unit = {}
    /** Put a selection back without recording an edit (double-tap zoom). */
    var onRestoreSelection: (Set<String>) -> Unit = {}
    /** Remove a text box; the long-press menu, the run bar's trash and broom tap. */
    var onDeleteLayer: (String) -> Unit = {}
    /** Broom hold: remove a text box together with its cleanup area (1.390). */
    var onDeleteLayerWithCleanup: (String) -> Unit = {}
    /** Double tap on empty canvas: zoom in around a screen point. */
    var onZoomAt: (Offset) -> Unit = {}
    var lastTapAt: Long = 0L
    var lastTapLayer: String? = null
    /** Selection state of [lastTapLayer] before that tap: the second tap of a
     *  double tap edits only a box that was already selected. */
    var lastTapWasSelected: Boolean = false
    /** Selection before the first tap of a pair, restored when it zooms. */
    var lastTapBeforeSelection: Set<String> = emptySet()
    /** When the Text tool last created a box: the next tap types into it. */
    var lastTextTapAt: Long = 0L
    var lastEmptyTapAt: Long = 0L
}

private enum class Mode { NONE, PAN, DRAG, RESIZE, ROTATE, DRAFT, STROKE, PICK, BROOM, MARQUEE }

/** Text is easier to hit than the exact glyph bounds. */
private const val HIT_SLOP_DP = 10f
private const val HANDLE_TOUCH_DP = 16f
/** Under this much finger travel, a Text-tool press counts as a tap. */
private const val TAP_SLOP_DP = 10f
/**
 * How far outside a line of text a tap still counts as hitting it. Smaller
 * than the frame slop on purpose: the line is the target, and a wide margin
 * would re-create the overlap problem between neighbouring boxes.
 */
private const val TEXT_HIT_SLOP_DP = 6f
/** Two taps on the same box within this window open the inline editor. */
private const val DOUBLE_TAP_MS = 320L
/** How long a finger must rest on a box before its menu appears (1.407). */
private const val LONG_PRESS_MS = 200L
/**
 * While an inline editor is open, the hold waits longer (1.428) so typing,
 * tapping or a quick hold does not raise the layer menu by accident.
 */
private const val LONG_PRESS_EDIT_MS = 500L
/** Broom mode: how long a finger rests on a box before cleanup goes too (1.390, 200 ms restored in 1.415). */
private const val BROOM_HOLD_MS = 200L
/** Any travel past this cancels the long press, so a drag never opens it. */
private const val LONG_PRESS_SLOP_DP = 4f

fun Modifier.canvasGestures(host: CanvasGestureHost): Modifier =
    // The tool is read from the host when a touch begins, not a key: restarting
    // the pointer loop on every tool change dropped the first touch (and the
    // first few moves) after picking a brush, which read as a stroke that only
    // started once the finger had travelled. Only the page restarts it.
    this.pointerInput(host.page.id) {
        coroutineScope {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val viewport = host.viewport
            val interaction = host.interaction
            val startPage = viewport.toPage(down.position)
            var last = down.position
            var transformed = false
            var mode = Mode.NONE
            var layerId: String? = null
            var original: Box? = null
            var handle: ResizeHandle? = null
            var startAngle = 0f
            var grabAngle = 0f
            var moved = 0f
            var draftDragged = false
            /** Whether the box was already selected before this press. */
            var hitWasSelected = false
            /** Selection in force before this press, for the menu's Select. */
            val selectionAtDown = host.selectedTexts

            interaction.reset()

            when (host.tool) {
                // Select and Text press a box the same way (1.185): the rotate
                // grip, then a corner grip, then the drawn text, then the frame.
                // The only difference is what an empty canvas does - Select pans,
                // Text draws a new box there.
                Tool.SELECT, Tool.TEXT -> {
                    // A crossed eye hides every box and its grips.
                    val single = if (host.textHidden) null else host.selectedTexts.singleOrNull()
                    // The rotate grip sits above the box, so it is checked
                    // before the corner grips and the box itself.
                    val onRotateGrip = single != null && Selection.rotateHandleAt(
                        host.page,
                        single,
                        startPage.x,
                        startPage.y,
                        offset = ROTATE_GRIP_DP.dp.toPx() / viewport.scale,
                        radius = HANDLE_TOUCH_DP.dp.toPx() / viewport.scale,
                    )
                    if (onRotateGrip) {
                        val layer = host.page.text.firstOrNull { it.id == single }
                        if (layer != null) {
                            val frame = Frames.resolve(layer, host.page)
                            mode = Mode.ROTATE
                            layerId = single
                            startAngle = layer.angle
                            grabAngle = degreesTo(startPage, frame.centerX, frame.centerY)
                            hitWasSelected = true
                        }
                    }
                    val grip = if (mode == Mode.NONE) {
                        single?.let {
                            Selection.handleAt(
                                host.page,
                                it,
                                startPage.x,
                                startPage.y,
                                HANDLE_TOUCH_DP.dp.toPx() / viewport.scale,
                            )
                        }
                    } else {
                        null
                    }
                    if (grip != null && single != null) {
                        val layer = host.page.text.firstOrNull { it.id == single }
                        if (layer != null) {
                            mode = Mode.RESIZE
                            layerId = single
                            handle = grip
                            original = Frames.resolve(layer, host.page)
                            hitWasSelected = true
                        }
                    }
                    if (mode == Mode.NONE) {
                        // The drawn text is the target: when two boxes overlap,
                        // an empty part of the larger one's frame must not steal
                        // a tap from the line that is actually under the finger.
                        // A box with no text, or a tap on blank space inside one,
                        // still falls back to the frame.
                        val textId = if (host.textHidden) {
                            null
                        } else {
                            host.textAt(
                                startPage.x,
                                startPage.y,
                                TEXT_HIT_SLOP_DP.dp.toPx() / viewport.scale,
                            )
                        }
                        // A hidden box is not there as far as the finger is
                        // concerned: tapping it must pan, not select (1.289).
                        val hit = if (host.textHidden) {
                            null
                        } else {
                            textId?.let { id -> host.page.text.firstOrNull { it.id == id } }
                                ?: Selection.hitTest(
                                    host.page,
                                    startPage.x,
                                    startPage.y,
                                    HIT_SLOP_DP.dp.toPx() / viewport.scale,
                                    // The selected box wins over an unselected frame
                                    // that happens to sit on top of it, so the box the
                                    // user is working on can always be dragged.
                                    prefer = single,
                                )
                        }
                        if (hit != null) {
                            mode = Mode.DRAG
                            layerId = hit.id
                            original = Frames.resolve(hit, host.page)
                            hitWasSelected = hit.id in host.selectedTexts
                            // Selection happens on release, when the gesture is
                            // known to be a tap, or when a drag/long press
                            // becomes real. Selecting on the press made a double
                            // tap zoom leave the box selected.
                        } else if (host.tool == Tool.SELECT) {
                            // A fit-or-smaller page has no pan to protect, so
                            // an empty-canvas drag starts a marquee immediately;
                            // a second finger cancels it and pinches to zoom (1.404).
                            if (!host.textHidden && viewport.isFittedOrSmaller()) {
                                mode = Mode.MARQUEE
                                interaction.marquee = Rect(
                                    down.position.x,
                                    down.position.y,
                                    down.position.x,
                                    down.position.y,
                                )
                            } else {
                                mode = Mode.PAN
                            }
                        } else {
                            // Text draws a box on empty canvas. A tap makes a
                            // readable default box; a drag replaces it with the
                            // rectangle being drawn.
                            mode = Mode.DRAFT
                            draftDragged = false
                            interaction.draft = defaultTextBox(startPage, host.page)
                            interaction.draftAt = down.position
                        }
                    }
                }

                Tool.REMOVE, Tool.BRUSH, Tool.ERASER -> {
                    mode = Mode.STROKE
                    interaction.brushAt = down.position
                    interaction.strokeBoxes = listOf(boxAt(startPage, host.brushSize))
                }

                Tool.PICKER -> {
                    mode = Mode.PICK
                    interaction.pickAt = down.position
                }

                Tool.BROOM -> {
                    val textId = if (host.textHidden) {
                        null
                    } else {
                        host.textAt(
                            startPage.x,
                            startPage.y,
                            TEXT_HIT_SLOP_DP.dp.toPx() / viewport.scale,
                        )
                    }
                    val hit = if (host.textHidden) {
                        null
                    } else {
                        textId?.let { id -> host.page.text.firstOrNull { it.id == id } }
                            ?: Selection.hitTest(
                                host.page,
                                startPage.x,
                                startPage.y,
                                HIT_SLOP_DP.dp.toPx() / viewport.scale,
                            )
                    }
                    if (hit != null) {
                        mode = Mode.BROOM
                        layerId = hit.id
                    } else {
                        mode = Mode.PAN
                    }
                }
            }

            // A touch on the canvas keeps an open inline editor open. Dragging
            // pans or moves, a pinch and a double tap zoom, and the card stays
            // where it is; a tap on *another* box hands the editor over to it.
            // Closing is Done, Back, a tap outside the canvas, or leaving the
            // page - not a gesture aimed at the zoomed-in view.
            val editedId = host.editingId
            val onEditedBox = editedId != null && layerId == editedId
            // With the editor open, a press away from the edited box is decided
            // on *release*: landing on another box hands the editor over, and
            // anything else is left to the normal gesture.
            val leavingEdit = editedId != null && !onEditedBox

            // A press that rests on a box opens its menu, 200 ms after it lands
            // (1.407). While any inline editor is open the hold waits 500 ms
            // instead (1.428), so typing, tapping or a quick hold does not
            // raise the menu by accident; a full 500 ms hold still opens it on
            // whichever box was pressed. Outside editing the 200 ms hold is
            // unchanged. The job is a child of this pointer scope, so a pinch
            // or the end of the gesture cancels it with the gesture; any real
            // travel cancels it first, so a drag never opens the menu. The
            // budget is the small wobble of a resting thumb, not the 10 dp a
            // tap allows.
            var longPress: Job? = null
            var longPressed = false
            if (mode == Mode.DRAG && layerId != null) {
                val id = layerId!!
                val holdMs = if (host.editingId != null) LONG_PRESS_EDIT_MS else LONG_PRESS_MS
                longPress = launch {
                    delay(holdMs)
                    if (!transformed && moved < LONG_PRESS_SLOP_DP.dp.toPx()) {
                        longPressed = true
                        // The hold selected the box, so a drag that follows can
                        // move it: the press itself may have landed before the
                        // selection existed (1.318).
                        hitWasSelected = true
                        // The wobble that was tolerated must not stay on screen
                        // as a half-started drag once the menu opens.
                        interaction.draggingId = null
                        interaction.dragDelta = Offset.Zero
                        // Keep a multi-selection when the held box is already in
                        // it; otherwise the held box becomes the selection. The
                        // menu's Select/Deselect toggles only this held box
                        // against selectionAtDown, while its other actions
                        // target the selection (1.405, 1.406).
                        if (id !in selectionAtDown) host.onSelect(id, false)
                        host.onLongPress(id, down.position, selectionAtDown)
                    }
                }
            }
            // Broom mode: a 200 ms rest deletes the box together with its cleanup
            // area; a quick release deletes the box alone (1.390, restored in 1.415).
            var broomHold: Job? = null
            var broomFired = false
            if (mode == Mode.BROOM && layerId != null) {
                val id = layerId!!
                broomHold = launch {
                    delay(BROOM_HOLD_MS)
                    if (!transformed && moved < LONG_PRESS_SLOP_DP.dp.toPx()) {
                        broomFired = true
                        host.onDeleteLayerWithCleanup(id)
                    }
                }
            }
            while (true) {
                val event = awaitPointerEvent()
                val pressed = event.changes.count { it.pressed }
                if (pressed == 0) break
                if (pressed >= 2) {
                    if (!transformed) {
                        transformed = true
                        interaction.reset()
                        host.lastTapAt = 0L
                        host.lastTapLayer = null
                    }
                    viewport.applyGesture(event.zoom(), event.pan(), event.centroid())
                    event.changes.forEach { it.consume() }
                } else if (!transformed) {
                    // After a pinch the remaining finger must not pan or drag:
                    // that was the small "correction" the view made when the
                    // first finger lifted.
                    val change = event.changes.first()
                    val delta = change.position - last
                    last = change.position
                    moved += delta.getDistance()
                    if (moved > LONG_PRESS_SLOP_DP.dp.toPx()) {
                        longPress?.cancel()
                        broomHold?.cancel()
                    }
                    val total = change.position - down.position
                    // Moving after the menu opened takes the gesture back: the
                    // menu goes, and the release keeps the box where the finger
                    // leaves it instead of dropping the half-started drag and
                    // snapping the box home (1.318).
                    if (longPressed && total.getDistance() > 3f) {
                        longPressed = false
                        host.onDismissLayerMenu()
                    }
                    when (mode) {
                        Mode.PAN -> viewport.panBy(delta)
                        Mode.DRAG -> {
                            if (!hitWasSelected) {
                                // A box moves only once it is selected: a pan
                                // that happens to start on lettering pans the
                                // page instead of dragging the box with it.
                                viewport.panBy(delta)
                            } else {
                                interaction.dragDelta = total
                                // Hide the layer and draw it live only once the
                                // drag is real; a plain tap must not cost a
                                // re-render.
                                if (interaction.draggingId == null && total.getDistance() > 3f) {
                                    interaction.draggingId = layerId
                                }
                            }
                        }
                        Mode.RESIZE -> {
                            val base = original
                            val grip = handle
                            if (base != null && grip != null) {
                                // The grips turn with a rotated box, so the
                                // finger's travel is turned back into the box's
                                // own axes before it is applied.
                                val angle = host.page.text.firstOrNull { it.id == layerId }?.angle ?: 0f
                                val radians = Math.toRadians(-angle.toDouble())
                                val cos = kotlin.math.cos(radians).toFloat()
                                val sin = kotlin.math.sin(radians).toFloat()
                                val dx = (total.x * cos - total.y * sin) / viewport.scale
                                val dy = (total.x * sin + total.y * cos) / viewport.scale
                                // A rotated box grows around the grip opposite
                                // the one being dragged, which is how it looks
                                // on screen; the plain centre shift made a
                                // turned box slide away under the finger.
                                val resized = BoxMath.resizeRotated(base, grip, dx, dy, angle)
                                // Not clamped to the page: a box already past
                                // the edge would otherwise snap back inside the
                                // moment a grip was touched.
                                interaction.resizeBox = resized
                                interaction.resizingId = layerId
                                interaction.resizeHandle = grip
                            }
                        }
                        Mode.ROTATE -> {
                            val id = layerId
                            val layer = id?.let { host.page.text.firstOrNull { text -> text.id == it } }
                            if (layer != null) {
                                val frame = Frames.resolve(layer, host.page)
                                val current = degreesTo(viewport.toPage(change.position), frame.centerX, frame.centerY)
                                // Free angle, pulled onto 0/90/180/270 when close.
                                interaction.rotateAngle = Rotation.snap(startAngle + (current - grabAngle))
                                interaction.rotatingId = id
                            }
                        }
                        Mode.DRAFT -> {
                            // The loupe follows the finger even before the
                            // draft counts as a drag (1.354).
                            interaction.draftAt = change.position
                            if (!draftDragged && total.getDistance() > TAP_SLOP_DP.dp.toPx()) {
                                draftDragged = true
                            }
                            if (draftDragged) {
                                val point = viewport.toPage(change.position)
                                interaction.draft = Rect(
                                    min(startPage.x, point.x),
                                    min(startPage.y, point.y),
                                    max(startPage.x, point.x),
                                    max(startPage.y, point.y),
                                )
                            }
                        }
                        Mode.STROKE -> {
                            val point = viewport.toPage(change.position)
                            interaction.brushAt = change.position
                            // Every move adds a dab, however small. The old
                            // rule waited for a third of the brush radius,
                            // which left a dead zone: a short drag painted
                            // nothing until the finger had gone far enough.
                            // The guard only drops an event that repeats the
                            // last centre exactly, so a fast screen still
                            // cannot add the same box twice in a frame.
                            val last = interaction.strokeBoxes.lastOrNull()?.first
                            val far = last == null ||
                                kotlin.math.hypot(
                                    point.x - last.centerX,
                                    point.y - last.centerY,
                                ) > 0.05f
                            if (far) {
                                interaction.strokeBoxes = interaction.strokeBoxes + boxAt(point, host.brushSize)
                            }
                        }
                        // The loupe follows the finger; the release picks the
                        // colour under the crosshair, not under where it began.
                        Mode.PICK -> interaction.pickAt = change.position
                        Mode.BROOM -> Unit
                        Mode.MARQUEE -> {
                            val point = change.position
                            interaction.marquee = Rect(
                                min(down.position.x, point.x),
                                min(down.position.y, point.y),
                                max(down.position.x, point.x),
                                max(down.position.y, point.y),
                            )
                        }
                        Mode.NONE -> Unit
                    }
                    change.consume()
                }
            }

            if (!transformed && !longPressed) {
                when (mode) {
                    Mode.DRAG -> {
                        val id = layerId
                        val dx = interaction.dragDelta.x / viewport.scale
                        val dy = interaction.dragDelta.y / viewport.scale
                        if (id != null && hitWasSelected && (abs(dx) > 0.5f || abs(dy) > 0.5f)) {
                            host.onMove(id, dx, dy)
                        }
                    }
                    Mode.RESIZE -> {
                        val id = layerId
                        val box = interaction.resizeBox
                        if (id != null && box != null && box != original) host.onResize(id, box)
                    }
                    Mode.ROTATE -> {
                        val id = layerId
                        val angle = interaction.rotateAngle
                        if (id != null && angle != null && abs(angle - startAngle) > 0.01f) {
                            host.onRotate(id, angle)
                        }
                    }
                    Mode.DRAFT -> {
                        val rect = interaction.draft
                        if (rect != null) {
                            val bigEnough = rect.width * viewport.scale > 8f &&
                                rect.height * viewport.scale > 8f
                            // Tap: the default box. Drag: the drawn one, unless
                            // the finger barely moved and it would be a sliver.
                            if (!draftDragged || bigEnough) {
                                // A tap that lands on a box creates nothing, even
                                // when it began a few pixels off it: the release
                                // point is where the finger aimed.
                                val releasePage = viewport.toPage(last)
                                val onBox = !draftDragged && !host.textHidden && Selection.hitTest(
                                    host.page,
                                    releasePage.x,
                                    releasePage.y,
                                    HIT_SLOP_DP.dp.toPx() / viewport.scale,
                                ) != null
                                if (!onBox) {
                                    // The new box is created selected, so the
                                    // next tap on it opens its editor.
                                    host.onCreateText(Box(rect.left, rect.top, rect.right, rect.bottom))
                                    host.lastTextTapAt = SystemClock.uptimeMillis()
                                }
                            }
                        }
                    }
                    Mode.STROKE -> {
                        val boxes = interaction.strokeBoxes
                        if (boxes.isNotEmpty()) {
                            if (host.tool == Tool.REMOVE) host.onRemove(boxes) else host.onPaint(boxes, host.tool == Tool.ERASER)
                        }
                    }
                    Mode.PICK -> host.sample(viewport.toPage(last))?.let(host.onPickColor)
                    Mode.BROOM -> {
                        val id = layerId
                        if (id != null && !broomFired && moved < TAP_SLOP_DP.dp.toPx()) {
                            host.onDeleteLayer(id)
                        }
                    }
                    Mode.MARQUEE -> {
                        if (moved >= TAP_SLOP_DP.dp.toPx()) {
                            val startPage = viewport.toPage(down.position)
                            val endPage = viewport.toPage(last)
                            val area = Box(
                                min(startPage.x, endPage.x),
                                min(startPage.y, endPage.y),
                                max(startPage.x, endPage.x),
                                max(startPage.y, endPage.y),
                            )
                            val next = Selection.marqueeSelection(host.page, area, host.selectedTexts)
                            if (next != host.selectedTexts) host.onSelectMany(next)
                            host.lastEmptyTapAt = 0L
                        } else {
                            if (host.editingId == null) host.onSelect(null, false)
                            val now = SystemClock.uptimeMillis()
                            if (now - host.lastEmptyTapAt in 1..DOUBLE_TAP_MS) {
                                host.lastEmptyTapAt = 0L
                                host.onZoomAt(down.position)
                            } else {
                                host.lastEmptyTapAt = now
                            }
                        }
                        interaction.marquee = null
                    }
                    Mode.PAN -> {
                        // A tap on empty canvas deselects on release (a pan
                        // leaves the selection alone), then the second tap of
                        // a pair zooms in around the finger. With an inline
                        // editor open the tap is not a deselect: the editor
                        // stays, and the canvas is just being panned/zoomed.
                        if (moved < TAP_SLOP_DP.dp.toPx()) {
                            if (host.editingId == null) host.onSelect(null, false)
                            val now = SystemClock.uptimeMillis()
                            if (now - host.lastEmptyTapAt in 1..DOUBLE_TAP_MS) {
                                host.lastEmptyTapAt = 0L
                                host.onZoomAt(down.position)
                            } else {
                                host.lastEmptyTapAt = now
                            }
                        }
                    }
                    Mode.NONE -> Unit
                }

                val tapSlop = TAP_SLOP_DP.dp.toPx()
                val tappedLayer = layerId
                if (moved >= tapSlop) {
                    // Anything that travelled is not a tap; it must not pair
                    // with the next one.
                    host.lastTapAt = 0L
                    host.lastTapLayer = null
                } else if (tappedLayer != null &&
                    (mode == Mode.DRAG || mode == Mode.RESIZE || mode == Mode.ROTATE)
                ) {
                    // A press-and-release on a box is a tap even when it began
                    // on a resize or rotate grip: on a small box the centre is
                    // inside a handle's touch radius, so otherwise the second
                    // tap of a double tap would be swallowed by RESIZE and the
                    // editor could never open. A grip that actually moved is
                    // not a tap, and was handled above.
                    host.lastEmptyTapAt = 0L
                    val now = SystemClock.uptimeMillis()
                    val paired = host.lastTapLayer == tappedLayer &&
                        now - host.lastTapAt in 1..DOUBLE_TAP_MS
                    // A box the Text tool just made is already selected, so the
                    // next tap on it types into it: the same pair as two quick
                    // taps, without the tap in between that only re-selects.
                    val fresh = host.tool == Tool.TEXT &&
                        now - host.lastTextTapAt in 1..DOUBLE_TAP_MS &&
                        tappedLayer == host.selectedTexts.singleOrNull()
                    if (paired || fresh) {
                        host.lastTapAt = 0L
                        host.lastTapLayer = null
                        host.lastTextTapAt = 0L
                        // Editing needs a box that was already selected when
                        // the first tap landed. A double tap on an unselected
                        // box is a zoom, like a map: the first tap selected
                        // it on release, so the zoom puts that selection back.
                        // The Text tool is the exception: there a double tap
                        // on any box types into it, because that is the tool's
                        // job and it has no zoom-on-tap of its own (1.185).
                        if (host.lastTapWasSelected || host.tool == Tool.TEXT) {
                            // A tap or drag on the edited box keeps its
                            // editor open, so a second tap must neither
                            // restart it nor take a new viewport snapshot.
                            if (host.editingId != tappedLayer) host.onEditText(tappedLayer)
                        } else {
                            host.onRestoreSelection(host.lastTapBeforeSelection)
                            host.onZoomAt(down.position)
                        }
                    } else {
                        // Select on release: a tap that pairs into a zoom
                        // must not leave the box selected.
                        host.onSelect(tappedLayer, false)
                        host.lastTapAt = now
                        host.lastTapLayer = tappedLayer
                        host.lastTapWasSelected = hitWasSelected
                        host.lastTapBeforeSelection = selectionAtDown
                    }
                } else if (tappedLayer == null) {
                    // A tap on empty space must not pair with an earlier tap.
                    host.lastTapAt = 0L
                    host.lastTapLayer = null
                }
            }

            if (leavingEdit && !longPressed) {
                val id = host.editingId
                if (id != null) {
                    // The finger may have landed beside the box it aimed at; the
                    // release point is what decides, with the same slops a tap
                    // uses.
                    val releasePage = viewport.toPage(last)
                    val slop = HIT_SLOP_DP.dp.toPx() / viewport.scale
                    val target = if (!host.textHidden && moved < TAP_SLOP_DP.dp.toPx()) {
                        host.textAt(releasePage.x, releasePage.y, slop)
                            ?: Selection.hitTest(host.page, releasePage.x, releasePage.y, slop)?.id
                    } else {
                        null
                    }
                    if (target != null && target != id) {
                        // Commit the draft but keep the zoom: the next box's
                        // editor opens in the same view.
                        host.onHandOffEdit()
                        host.onSelect(target, false)
                        host.onEditText(target)
                    }
                    // Anything else - artwork, a pan, a pinch, a double-tap zoom
                    // - leaves the editor open. It is how the box is inspected
                    // while the text is typed, not a request to finish.
                }
            }

            longPress?.cancel()
            broomHold?.cancel()
            interaction.reset()
        }
        }
    }

private fun boxAt(point: Offset, diameter: Float): Pair<Box, Float> {
    val radius = diameter / 2f
    return Box(point.x - radius, point.y - radius, point.x + radius, point.y + radius) to radius
}

/** Degrees from a box centre to a pointer, clockwise from the positive x axis. */
private fun degreesTo(point: Offset, cx: Float, cy: Float): Float =
    Math.toDegrees(kotlin.math.atan2((point.y - cy).toDouble(), (point.x - cx).toDouble())).toFloat()

/**
 * The box a plain tap creates: a rectangle twice as wide as it is tall — about
 * a quarter of the page's shorter side wide — centred on the tap and kept
 * inside the page. Dragging overrides it.
 */
private fun defaultTextBox(point: Offset, page: Page): Rect {
    val width = (min(page.width, page.height) * 0.24f).coerceIn(64f, 480f)
    val height = (width / 2f).coerceAtLeast(32f)
    val halfW = width / 2f
    val halfH = height / 2f
    val cx = point.x.coerceIn(halfW, (page.width - halfW).coerceAtLeast(halfW))
    val cy = point.y.coerceIn(halfH, (page.height - halfH).coerceAtLeast(halfH))
    return Rect(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
}

/**
 * Pinch maths, written here rather than imported: the foundation helpers that
 * do this are internal to the transformable detector in this Compose version.
 */
private fun PointerEvent.zoom(): Float {
    if (changes.size < 2) return 1f
    val first = changes[0]
    val second = changes[1]
    val current = (first.position - second.position).getDistance()
    val previous = (first.previousPosition - second.previousPosition).getDistance()
    return if (previous <= 0f || current <= 0f) 1f else current / previous
}

private fun PointerEvent.pan(): Offset {
    if (changes.isEmpty()) return Offset.Zero
    var sum = Offset.Zero
    for (change in changes) sum += change.position - change.previousPosition
    return sum / changes.size.toFloat()
}

private fun PointerEvent.centroid(): Offset {
    if (changes.isEmpty()) return Offset.Zero
    var sum = Offset.Zero
    for (change in changes) sum += change.position
    return sum / changes.size.toFloat()
}
