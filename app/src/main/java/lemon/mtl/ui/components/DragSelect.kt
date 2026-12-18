package lemon.mtl.ui.components

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Slide-to-select over a list: long-press a row, then drag up or down.
 *
 * The press picks the anchor row and its new state (selected if it was not, the
 * reverse if it was). Every row between the anchor and the finger takes that
 * state, and the whole range is rebuilt from the snapshot taken at the press,
 * so sliding back restores the rows the finger has left. The range, not the
 * rows hovered, is applied: a fast flick that skips move events still selects
 * every row in between.
 *
 * Rows report their window bounds with [dragSelectItem], so the same helper
 * works on a LazyColumn, where only visible rows exist, and on a plain scrolling
 * Column, where every row is composed. Holding the finger near the top or
 * bottom edge scrolls through [scrollBy]; the pointer is re-hit-tested on each
 * frame, so rows that arrive under it join the range without moving further.
 *
 * A list using this must pass `userScrollEnabled = !state.active` (LazyColumn) so
 * its own scroll does not steal the first move, and must not act on a row click
 * while [DragSelectState.clickMuted] is true: the finger that started the drag
 * is still on that row when it lifts.
 */
@Stable
class DragSelectState internal constructor() {

    /** A drag-select gesture is running: the list must not scroll under it. */
    var active by mutableStateOf(false)
        internal set

    /** Just after a drag: the row under the finger must not also fire its click. */
    var clickMuted by mutableStateOf(false)
        internal set

    internal val rects = HashMap<Int, Rect>()
    internal var origin = Offset.Zero
    internal var height = 0f
    internal var pointerY = 0f
    internal var moved = false
    internal var anchor = -1
    internal var hover = -1
    internal var target = true
    internal var before: Set<String> = emptySet()

    internal var itemCount = 0
    internal var idAt: (Int) -> String? = { null }
    internal var selectionOf: () -> Set<String> = { emptySet() }
    internal var applySelection: (Set<String>) -> Unit = {}
    internal var scroll: (suspend (Float) -> Unit)? = null
    internal var haptic: () -> Unit = {}
    internal var onBegin: () -> Unit = {}
    internal var onFinish: () -> Unit = {}

    internal fun indexAt(windowY: Float): Int? = rects.entries
        .firstOrNull { windowY >= it.value.top && windowY < it.value.bottom }
        ?.key

    internal fun begin(index: Int) {
        val id = idAt(index) ?: return
        before = selectionOf()
        anchor = index
        hover = index
        target = id !in before
        onBegin()
        applySelection(if (target) before + id else before - id)
        active = true
        clickMuted = true
        moved = false
        haptic()
    }

    internal fun hoverTo(index: Int?) {
        if (index == null || index == hover || anchor < 0) return
        hover = index
        val next = before.toMutableSet()
        for (position in minOf(anchor, index)..maxOf(anchor, index)) {
            val id = idAt(position) ?: continue
            if (target) next.add(id) else next.remove(id)
        }
        applySelection(next)
    }

    internal fun end() {
        if (active) onFinish()
        active = false
        anchor = -1
        hover = -1
    }
}

/**
 * The drag state for a list of [itemCount] rows whose ids come from [idAt].
 *
 * [onSelection] receives the whole selection on every change, so a caller with a
 * plain state setter (pages, projects) just assigns it. [scrollBy] scrolls the
 * list that owns the rows, which is the sheet's own scroll for a plain Column.
 */
@Composable
fun rememberDragSelect(
    itemCount: Int,
    selectedIds: Set<String>,
    idAt: (Int) -> String?,
    onSelection: (Set<String>) -> Unit,
    scrollBy: suspend (Float) -> Unit,
    onBegin: () -> Unit = {},
    onFinish: () -> Unit = {},
): DragSelectState {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val state = remember { DragSelectState() }
    SideEffect {
        state.itemCount = itemCount
        state.idAt = idAt
        state.selectionOf = { selectedIds }
        state.applySelection = onSelection
        state.scroll = scrollBy
        state.onBegin = onBegin
        state.onFinish = onFinish
        state.haptic = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
    }
    val edgePx = with(density) { 56.dp.toPx() }
    val maxScrollPx = with(density) { 18.dp.toPx() }
    LaunchedEffect(state.active) {
        if (!state.active) return@LaunchedEffect
        while (state.active) {
            if (state.moved) {
                val top = state.origin.y
                val bottom = state.origin.y + state.height
                val y = state.pointerY
                val delta = when {
                    y < top + edgePx ->
                        -(((top + edgePx - y) / edgePx).coerceIn(0f, 1f)) * maxScrollPx
                    y > bottom - edgePx ->
                        (((y - (bottom - edgePx)) / edgePx).coerceIn(0f, 1f)) * maxScrollPx
                    else -> 0f
                }
                if (delta != 0f) {
                    state.scroll?.invoke(delta)
                    state.hoverTo(state.indexAt(y))
                }
            }
            withFrameNanos { }
        }
    }
    // The release that ends a drag must not also open the row. Keying on
    // clickMuted as well clears it even when active goes true -> false before
    // composition observes true, which otherwise left every list tap muted
    // until the screen was recreated (1.452).
    LaunchedEffect(state.active, state.clickMuted) {
        if (state.active || !state.clickMuted) return@LaunchedEffect
        delay(180)
        if (!state.active) state.clickMuted = false
    }
    return state
}

/** The scrolling surface the gesture is read from; wrap the list itself. */
fun Modifier.dragSelectSurface(state: DragSelectState): Modifier = this
    .onGloballyPositioned { coordinates ->
        state.origin = coordinates.positionInWindow()
        state.height = coordinates.size.height.toFloat()
    }
    .pointerInput(state) {
        detectDragGesturesAfterLongPress(
            onDragStart = { offset ->
                state.pointerY = state.origin.y + offset.y
                state.indexAt(state.pointerY)?.let { state.begin(it) }
            },
            onDrag = { change, _ ->
                if (state.active) {
                    change.consume()
                    state.moved = true
                    state.pointerY = state.origin.y + change.position.y
                    state.hoverTo(state.indexAt(state.pointerY))
                }
            },
            onDragEnd = { state.end() },
            onDragCancel = { state.end() },
        )
    }

/** Puts a row's window bounds where the surface's hit test can find them. */
fun Modifier.dragSelectItem(state: DragSelectState, index: Int): Modifier =
    onGloballyPositioned { state.rects[index] = it.boundsInWindow() }
