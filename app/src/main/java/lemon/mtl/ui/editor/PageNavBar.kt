package lemon.mtl.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.LastPage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import lemon.mtl.ui.components.EyeIcon
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * Page navigation above the bottom toolbar: `«  ‹  current/total  ›  »`.
 *
 * The single arrows are wide targets - they are the ones used all the time -
 * while the jump-to-first/last arrows are deliberately small and muted so a
 * thumb aiming for "next" cannot land on "last". The counter opens "Go to page".
 * Holding an inner arrow for 400 ms marks the current page reviewed before
 * turning the page; a reviewed page shows a short primary bar over the counter.
 * The bar is the toolbar's height so the two read as one control area.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PageNavBar(
    index: Int,
    count: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** The current page is marked reviewed; shown as a small theme-coloured bar above the counter. */
    reviewed: Boolean = false,
    /** Marks the current page reviewed before the held next/previous button turns the page. */
    onMarkReviewed: () -> Unit = {},
    hidden: Boolean = false,
    onToggleHidden: () -> Unit = {},
    /** The cleanup opacity row is open under the eye: a tap closes it. */
    opacityOpen: Boolean = false,
    onToggleOpacity: () -> Unit = {},
    bordersShown: Boolean = false,
    onToggleBorders: () -> Unit = {},
    /** A page chosen in the Go-to dialog fits the page to the screen. */
    onGoTo: ((Int) -> Unit)? = null,
    /** Selected text boxes: the bar nudges them instead of changing pages. */
    selectionCount: Int = 0,
    onNudge: (dx: Float, dy: Float) -> Unit = { _, _ -> },
    /** One more step of a held move arrow: the hold is one undo entry (1.200). */
    onNudgeHeld: (dx: Float, dy: Float) -> Unit = { _, _ -> },
    /** How far one rotate press turns the selected boxes, in degrees. */
    rotateStep: Float = 5f,
    /** Turns the selected boxes by this many degrees: the arrows' neighbours. */
    onRotate: (degrees: Float) -> Unit = {},
    /** One more step of a pressed rotate arrow: the press is one undo entry (1.202). */
    onRotateHeld: (degrees: Float) -> Unit = {},
) {
    if (count <= 0) return
    val colors = LocalLemon.current
    val last = count - 1
    var goTo by remember { mutableStateOf(false) }
    var value by remember(index) { mutableStateOf((index + 1).toString()) }
    // Held progress is shared by the two end buttons: holding either one fills
    // the ring on both, so the gesture reads the same whichever thumb reaches
    // which end, and neither idle button carries a ring of its own.
    var holdProgress by remember { mutableFloatStateOf(0f) }

    Box(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(colors.toolbar),
    ) {
        // Peek at the artwork: a tap hides every textbox and the cleanup
        // overlay; a hold opens the cleanup opacity row instead, and while it
        // is open a tap closes it rather than hiding the page.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 6.dp)
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .combinedClickable(
                    onClick = { if (opacityOpen) onToggleOpacity() else onToggleHidden() },
                    onLongClick = onToggleOpacity,
                ),
            contentAlignment = Alignment.Center,
        ) {
            // One eye for the whole app: the lens with the gapped slash when
            // the layers are hidden (1.176).
            EyeIcon(
                crossed = hidden,
                contentDescription = if (hidden) "Show all layers" else "Hide all layers",
                tint = if (hidden || opacityOpen) colors.primary else colors.mutedForeground,
                modifier = Modifier.size(15.dp),
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionCount > 0) {
                // A text box is selected, so the bar moves and turns it rather
                // than changing pages: the rotate buttons sit in the same group
                // as the arrows, spaced like them, so nothing reaches the eye
                // or the borders button at the ends (1.175).
                NudgeButton(
                    Icons.Filled.RotateLeft,
                    "Rotate selection left",
                    onClick = { onRotate(-rotateStep) },
                    onRepeat = { onRotateHeld(-rotateStep) },
                )
                Spacer(Modifier.width(8.dp))
                NudgeButton(Icons.AutoMirrored.Filled.ArrowBack, "Move selection left",
                    onClick = { onNudge(-1f, 0f) },
                    onRepeat = { onNudgeHeld(-1f, 0f) },
                )
                Spacer(Modifier.width(8.dp))
                NudgeButton(Icons.Filled.ArrowUpward, "Move selection up",
                    onClick = { onNudge(0f, -1f) },
                    onRepeat = { onNudgeHeld(0f, -1f) },
                )
                Spacer(Modifier.width(8.dp))
                NudgeButton(Icons.Filled.ArrowDownward, "Move selection down",
                    onClick = { onNudge(0f, 1f) },
                    onRepeat = { onNudgeHeld(0f, 1f) },
                )
                Spacer(Modifier.width(8.dp))
                NudgeButton(Icons.AutoMirrored.Filled.ArrowForward, "Move selection right",
                    onClick = { onNudge(1f, 0f) },
                    onRepeat = { onNudgeHeld(1f, 0f) },
                )
                Spacer(Modifier.width(8.dp))
                NudgeButton(
                    Icons.Filled.RotateRight,
                    "Rotate selection right",
                    onClick = { onRotate(rotateStep) },
                    onRepeat = { onRotateHeld(rotateStep) },
                )
            } else {
                HoldPageButton(
                    icon = Icons.Filled.FirstPage,
                    description = "Hold to go to first page",
                    enabled = index > 0,
                    progress = holdProgress,
                    onProgress = { holdProgress = it },
                ) { onSelect(0) }
                PageButton(
                    icon = Icons.Filled.ChevronLeft,
                    description = "Previous page",
                    enabled = index > 0,
                    width = 88.dp,
                    iconSize = 22.dp,
                    onClick = { onSelect(index - 1) },
                    onHold = {
                        onMarkReviewed()
                        onSelect(index - 1)
                    },
                )
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            value = (index + 1).toString()
                            goTo = true
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (reviewed) {
                        Box(
                            Modifier
                                .align(Alignment.TopCenter)
                                .offset(y = (-4).dp)
                                .width(28.dp)
                                .height(2.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(colors.primary),
                        )
                    }
                    Text(
                        "${index + 1}/$count",
                        style = LemonType.label,
                        color = colors.foreground,
                    )
                }
                PageButton(
                    icon = Icons.Filled.ChevronRight,
                    description = "Next page",
                    enabled = index < last,
                    width = 88.dp,
                    iconSize = 22.dp,
                    onClick = { onSelect(index + 1) },
                    onHold = {
                        onMarkReviewed()
                        onSelect(index + 1)
                    },
                )
                HoldPageButton(
                    icon = Icons.Filled.LastPage,
                    description = "Hold to go to last page",
                    enabled = index < last,
                    progress = holdProgress,
                    onProgress = { holdProgress = it },
                ) { onSelect(last) }
            }
        }
        // The textbox outline switch lives here now, opposite the hide eye: a
        // dashed square, the same size as the page buttons' glyphs.
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp)
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable { onToggleBorders() }
                .semantics {
                    contentDescription = if (bordersShown) "Hide text box borders" else "Show text box borders"
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(17.dp)) {
                val stroke = 1.4.dp.toPx()
                drawRect(
                    color = if (bordersShown) colors.primary else colors.mutedForeground,
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(
                        width = stroke,
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(3.dp.toPx(), 2.dp.toPx()),
                        ),
                    ),
                )
            }
        }
    }

    if (goTo) {
        AlertDialog(
            onDismissRequest = { goTo = false },
            title = { Text("Go to page", style = LemonType.heading) },
            text = {
                Column {
                    Text("1–$count", style = LemonType.tiny, color = colors.mutedForeground)
                    Spacer(Modifier.height(6.dp))
                    LemonTextField(
                        value = value,
                        onValueChange = { raw -> value = raw.filter { it.isDigit() }.take(4) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                goTo = false
                                value.toIntOrNull()?.let { (onGoTo ?: onSelect)((it - 1).coerceIn(0, last)) }
                            },
                        ),
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    goTo = false
                    value.toIntOrNull()?.let { (onGoTo ?: onSelect)((it - 1).coerceIn(0, last)) }
                }) { Text("Go") }
            },
            confirmButton = {
                TextButton(onClick = { goTo = false }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }
}

/**
 * The jump-to-first/last buttons: hold for [HOLD_MS] while a ring fills, then
 * the jump happens once. A plain tap does nothing, so a thumb that grazes the
 * small end button while aiming for "next" cannot throw the reader to the end
 * of the chapter. The ring is drawn only while the hold is under way.
 */
@Composable
private fun HoldPageButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    progress: Float,
    onProgress: (Float) -> Unit,
    onClick: () -> Unit,
) {
    val colors = LocalLemon.current
    Box(
        Modifier
            .width(30.dp)
            .height(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .semantics { contentDescription = description }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        coroutineScope {
                            val started = System.currentTimeMillis()
                            val ticker = launch {
                                while (true) {
                                    val fraction = (System.currentTimeMillis() - started) / HOLD_MS.toFloat()
                                    onProgress(fraction.coerceIn(0f, 1f))
                                    if (fraction >= 1f) {
                                        onProgress(0f)
                                        onClick()
                                        break
                                    }
                                    delay(16)
                                }
                            }
                            try {
                                tryAwaitRelease()
                            } finally {
                                // A page change can disable this button mid-hold
                                // and cancel the gesture; the ring must not stay
                                // half filled on the new page.
                                ticker.cancel()
                                onProgress(0f)
                            }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(28.dp)) {
            // The ring exists only while the button is held. A permanent track
            // on both end buttons read as a progress circle that was already
            // used, which is not what an idle button should look like; the arc
            // appears with the press and disappears on release.
            if (progress > 0f) {
                drawArc(
                    color = colors.mutedForeground.copy(alpha = 0.28f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
                drawArc(
                    color = colors.primary,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            }
        }
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) {
                colors.mutedForeground.copy(alpha = 0.8f)
            } else {
                colors.mutedForeground.copy(alpha = 0.3f)
            },
            modifier = Modifier.size(14.dp),
        )
    }
}

/** How long the first/last buttons must be held. */
private const val HOLD_MS = 1000L

/** The gap between two auto-repeat steps of a pressed move arrow (1.201). */
private const val NUDGE_REPEAT_MS = 100L

/**
 * A page-step button: the wide inner arrows, on a faint plate so the pair reads
 * as one control in the bar's centre. A tap turns the page on release; holding
 * for [PAGE_REVIEW_HOLD_MS] runs [onHold] once, which marks the current page
 * reviewed and then turns the page. The normal press ripple remains; no hold
 * progress ring is drawn.
 */
@Composable
private fun PageButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    width: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
    onHold: () -> Unit,
) {
    val colors = LocalLemon.current
    val newestTap by rememberUpdatedState(onClick)
    val newestHold by rememberUpdatedState(onHold)
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        Modifier
            .width(width)
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.foreground.copy(alpha = 0.06f))
            .indication(interactionSource, LocalIndication.current)
            .semantics {
                contentDescription = description
                role = Role.Button
                if (enabled) {
                    onClick(label = description) {
                        newestTap()
                        true
                    }
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = { pressOffset ->
                        val press = PressInteraction.Press(pressOffset)
                        interactionSource.tryEmit(press)
                        var fired = false
                        var released = false
                        try {
                            coroutineScope {
                                val hold = launch {
                                    delay(PAGE_REVIEW_HOLD_MS)
                                    fired = true
                                    newestHold()
                                }
                                released = tryAwaitRelease()
                                hold.cancel()
                                if (released && !fired) newestTap()
                            }
                        } finally {
                            interactionSource.tryEmit(
                                if (released) {
                                    PressInteraction.Release(press)
                                } else {
                                    PressInteraction.Cancel(press)
                                },
                            )
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) colors.foreground else colors.mutedForeground.copy(alpha = 0.3f),
            modifier = Modifier.size(iconSize),
        )
    }
}

/** How long the next/previous buttons must be held to mark the current page reviewed. */
private const val PAGE_REVIEW_HOLD_MS = 400L

/**
 * A nudge arrow: it moves the selected text boxes by the step set in
 * Settings → Fonts, on the same faint plate as a page button.
 *
 * A press moves once at once and then every [NUDGE_REPEAT_MS] until the
 * release (1.201), so a quick tap is one step and a hold keeps stepping. The
 * press is one undo entry: [onRepeat] steps do not record their own. The rotate
 * arrows take the same gesture at the configured rotate step (1.202, 1.434).
 */
@Composable
private fun NudgeButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    onRepeat: (() -> Unit)? = null,
) {
    val colors = LocalLemon.current
    val tap = onClick
    // The lambdas are recreated on every recomposition of the bar, and a
    // recomposition happens during a hold (the box moves). The gesture must not
    // restart under the finger, so it reads the newest actions instead of
    // keying on them.
    val newestTap by rememberUpdatedState(tap)
    val newestRepeat by rememberUpdatedState(onRepeat)
    val gesture = if (onRepeat == null) {
        Modifier
            .clickable { newestTap() }
            .semantics { contentDescription = description }
    } else {
        Modifier
            .semantics {
                contentDescription = description
                role = Role.Button
                onClick(label = description) {
                    newestTap()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        coroutineScope {
                            // The first step is the press itself, then one
                            // every NUDGE_REPEAT_MS until the release:
                            // predictable from the first touch, with no hold
                            // threshold (1.201).
                            newestTap()
                            val repeat = launch {
                                while (true) {
                                    delay(NUDGE_REPEAT_MS)
                                    newestRepeat?.invoke()
                                }
                            }
                            try {
                                tryAwaitRelease()
                            } finally {
                                repeat.cancel()
                            }
                        }
                    },
                )
            }
    }
    Box(
        Modifier
            .width(44.dp)
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.foreground.copy(alpha = 0.06f))
            .then(gesture),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = colors.foreground,
            modifier = Modifier.size(20.dp),
        )
    }
}
