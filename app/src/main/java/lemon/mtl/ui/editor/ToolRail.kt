package lemon.mtl.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Icon
import lemon.mtl.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import lemon.mtl.model.Typography
import lemon.mtl.ui.components.ColorRow
import lemon.mtl.ui.components.DragPercent
import lemon.mtl.ui.components.NumberField
import lemon.mtl.ui.components.StepButton
import lemon.mtl.ui.editor.canvas.CanvasViewport
import lemon.mtl.ui.icons.EraserIcon
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.Tool

/**
 * The bottom bar: every tool on the left, zoom on the right. A phone has no
 * room for a floating rail, and the thumb reaches the bottom edge.
 */
@Composable
fun EditorToolbar(
    tool: Tool,
    onTool: (Tool) -> Unit,
    viewport: CanvasViewport,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLemon.current
    val tools = listOf(
        Tool.SELECT to Icons.Filled.NearMe,
        Tool.TEXT to Icons.Filled.TextFields,
        Tool.BRUSH to Icons.Filled.Brush,
        Tool.ERASER to EraserIcon,
        Tool.PICKER to Icons.Filled.Colorize,
        Tool.REMOVE to Icons.Filled.AutoFixHigh,
    )
    Row(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(colors.toolbar)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The tools take the slack so the divider and the zoom keep one place,
        // whichever bar is showing (this one or TextSizeBar).
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            tools.forEach { (item, icon) ->
                val active = tool == item
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) colors.accent else Color.Transparent)
                        .clickable { onTool(item) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon,
                        contentDescription = item.label,
                        tint = if (active) colors.accentForeground else colors.mutedForeground,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .width(1.dp)
                .height(24.dp)
                .background(colors.border),
        )
        Spacer(Modifier.width(4.dp))
        ZoomControl(viewport)
    }
}

@Composable
private fun ZoomControl(viewport: CanvasViewport) {
    val colors = LocalLemon.current
    var holdProgress by remember { mutableFloatStateOf(0f) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        ZoomStep(Icons.Filled.Remove, "Zoom out") { viewport.zoomBy(1f / 1.3f) }
        // Tap fits the page; holding for 400 ms toggles the lock that keeps the
        // fit ratio when turning pages. The ring draws only during the hold,
        // matching the first/last page buttons.
        Box(
            Modifier
                .width(44.dp)
                .height(32.dp)
                .semantics {
                    contentDescription = if (viewport.lockAcrossPages) {
                        "Zoom ${viewport.zoomPercent}%, zoom locked across pages"
                    } else {
                        "Zoom ${viewport.zoomPercent}%, tap to fit, hold to lock zoom across pages"
                    }
                }
                .pointerInput(viewport) {
                    detectTapGestures(
                        onPress = {
                            var fired = false
                            coroutineScope {
                                val started = System.currentTimeMillis()
                                val ticker = launch {
                                    while (true) {
                                        val fraction =
                                            (System.currentTimeMillis() - started) / LOCK_ZOOM_HOLD_MS.toFloat()
                                        holdProgress = fraction.coerceIn(0f, 1f)
                                        if (fraction >= 1f) {
                                            holdProgress = 0f
                                            fired = true
                                            viewport.toggleLockAcrossPages()
                                            break
                                        }
                                        delay(16)
                                    }
                                }
                                try {
                                    val released = tryAwaitRelease()
                                    ticker.cancel()
                                    holdProgress = 0f
                                    if (released && !fired) viewport.fit()
                                } finally {
                                    ticker.cancel()
                                    holdProgress = 0f
                                }
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(31.dp)) {
                if (holdProgress > 0f) {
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
                        sweepAngle = 360f * holdProgress,
                        useCenter = false,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
            Text(
                "${viewport.zoomPercent}%",
                style = LemonType.tiny,
                color = if (viewport.lockAcrossPages) colors.primary else colors.foreground,
                textAlign = TextAlign.Center,
            )
        }
        ZoomStep(Icons.Filled.Add, "Zoom in") { viewport.zoomBy(1.3f) }
    }
}

/** How long the zoom percentage must be held to toggle the page zoom lock. */
private const val LOCK_ZOOM_HOLD_MS = 400L

@Composable
private fun ZoomStep(icon: ImageVector, description: String, onClick: () -> Unit) {
    val colors = LocalLemon.current
    Box(
        Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = colors.mutedForeground,
            modifier = Modifier.size(15.dp),
        )
    }
}

/** Sizes the brush strip steps through, in page pixels. */
val BRUSH_STEPS = listOf(8f, 16f, 32f, 48f, 64f, 96f, 128f, 160f)

/**
 * The strip above the toolbar. Brush, eraser and the remove brush need a size;
 * only the brush and the eyedropper take a colour — erasing and inpainting do
 * not read `brushColor`, so showing swatches there did nothing.
 *
 * The colour row is the same history the Properties sheet uses (a separate
 * brush role): fixed black/white, the colours this user picked, and a `+`
 * that opens the full colour box.
 */
@Composable
fun BrushBar(
    tool: Tool,
    size: Float,
    color: Long,
    onSize: (Float) -> Unit,
    onColor: (Long) -> Unit,
    cleanupOpacity: Float = 0.8f,
    onCleanupOpacity: (Float) -> Unit = {},
    maskOpacity: Float = 0.5f,
    onMaskOpacity: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalLemon.current
    val showSize = tool != Tool.PICKER
    val showColor = tool == Tool.BRUSH || tool == Tool.PICKER
    val showOpacity = tool == Tool.ERASER || tool == Tool.REMOVE
    val index = BRUSH_STEPS.indexOfFirst { it >= size }.let { if (it < 0) BRUSH_STEPS.lastIndex else it }
    Row(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(colors.toolbar)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (showSize) {
            Text("Size", style = LemonType.tiny, color = colors.mutedForeground)
            StepButton("−", modifier = Modifier.size(22.dp)) { onSize(BRUSH_STEPS[(index - 1 + BRUSH_STEPS.size) % BRUSH_STEPS.size]) }
            Text(
                "${size.toInt()}",
                style = LemonType.tiny,
                color = colors.foreground,
                modifier = Modifier.width(28.dp),
                textAlign = TextAlign.Center,
            )
            StepButton("+", modifier = Modifier.size(22.dp)) { onSize(BRUSH_STEPS[(index + 1) % BRUSH_STEPS.size]) }
        }
        if (tool == Tool.PICKER) {
            Text("Hold to pick a colour", style = LemonType.tiny, color = colors.mutedForeground)
        }
        if (showOpacity) {
            // Right of the size, behind a divider: the two layers the filling
            // tools draw, each with its own level (1.347). The boxes slide
            // under a drag like finnCrop's volume box; a slider would not fit
            // beside the size controls.
            Box(
                Modifier
                    .width(1.dp)
                    .height(16.dp)
                    .background(colors.foreground.copy(alpha = 0.15f)),
            )
            Text("Opacity", style = LemonType.tiny, color = colors.mutedForeground)
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DragPercent(
                    label = "Cleanup",
                    value = cleanupOpacity,
                    onChange = onCleanupOpacity,
                    modifier = Modifier.weight(1f),
                )
                DragPercent(
                    label = "Mask",
                    value = maskOpacity,
                    onChange = onMaskOpacity,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (showColor) {
            ColorRow(
                value = color,
                compact = true,
                onChange = onColor,
            )
        }
    }
}


/**
 * The bottom bar while Select has a textbox selected: it replaces the tool
 * row, keeping the zoom control on the right. Two step groups - outline width
 * (1 point a tap) then the box's font size (4 points a tap) - each
 * `[<] [number] [>]`; the fields take typed values.
 *
 * The number shows the size the box is drawn at, not a stored 0 that hides it:
 * the auto-fit result, or the floor when it is larger. It updates with the
 * box and the text. The stored floor is shown only while the field is being
 * edited; typing 0 clears it back to auto. A step lands on a whole number
 * (see [FontSteps]). Changing the size resizes the box - up or down - so the
 * lettering reaches the requested size instead of overflowing the frame.
 */
@Composable
fun TextSizeBar(
    typography: Typography,
    /** The size the box is drawn at; follows the fit and the box in real time. */
    effectiveSize: Float,
    onStroke: (Float) -> Unit,
    /** +1 or -1: step each selected box from its own size. */
    onFontSizeStep: (Int) -> Unit,
    /** Settings → Fonts' Border width step: what one press moves (1.526). */
    borderWidthStep: Int = 1,
    /** The held repeats: [onStrokeStep] moves each box's border, [onFontSizeStep] the size (1.305). */
    onStrokeStep: (Float) -> Unit = { delta ->
        onStroke((typography.strokeWidth + delta).coerceIn(0f, 32f))
    },
    /** A typed value, Done or focus loss: set this exact size on the selection. */
    onFontSizeCommit: (Float) -> Unit,
    /** A size number field took the keyboard, or released it. */
    onSizeFocus: (Boolean) -> Unit = {},
    viewport: CanvasViewport,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLemon.current
    val outline = typography.strokeWidth
    val size = typography.sizeOverride

    Row(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(colors.toolbar)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The step groups take the slack, so the divider and the zoom sit where
        // they do in the tool rail: switching between the two bars must not
        // move the separator.
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Outline width, in the place the old size dropdown had.
            StepButton(
                label = "<",
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp),
                onRepeat = { onStrokeStep(-borderWidthStep.toFloat()) },
            ) { onStroke((outline - borderWidthStep).coerceIn(0f, 32f)) }
            NumberField(
                value = outline,
                onCommit = { value -> onStroke(value.coerceIn(0f, 32f)) },
                modifier = Modifier.width(54.dp),
                min = 0f,
                max = 32f,
                decimals = 1,
                onEditingChanged = onSizeFocus,
            )
            StepButton(
                label = ">",
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp),
                onRepeat = { onStrokeStep(borderWidthStep.toFloat()) },
            ) { onStroke((outline + borderWidthStep).coerceIn(0f, 32f)) }

            // The box's actual font size. 0 returns to auto-fit; any other
            // value resizes the box so the text is drawn at that size.
            StepButton(
                label = "<",
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp),
                onRepeat = { onFontSizeStep(-1) },
            ) { onFontSizeStep(-1) }
            NumberField(
                value = size,
                displayValue = effectiveSize,
                // Typing waits for Done or focus loss: applying a half-typed
                // number live would resize the box once per digit.
                onCommit = { },
                onCommitFinished = { value -> onFontSizeCommit(value.coerceIn(0f, 300f)) },
                modifier = Modifier.width(54.dp),
                min = 0f,
                max = 300f,
                decimals = 0,
                // A legacy size can be 25.5; focusing it must not turn that into
                // 26 just by leaving the field untouched.
                focusDecimals = 1,
                placeholder = "Auto",
                onEditingChanged = onSizeFocus,
            )
            StepButton(
                label = ">",
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp),
                onRepeat = { onFontSizeStep(1) },
            ) { onFontSizeStep(1) }
        }

        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .width(1.dp)
                .height(24.dp)
                .background(colors.border),
        )
        Spacer(Modifier.width(4.dp))
        ZoomControl(viewport)
    }
}