package lemon.mtl.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lemon.mtl.model.Typography
import lemon.mtl.ui.components.ColorRow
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
    Row(verticalAlignment = Alignment.CenterVertically) {
        ZoomStep(Icons.Filled.Remove, "Zoom out") { viewport.zoomBy(1f / 1.3f) }
        Text(
            "${viewport.zoomPercent}%",
            style = LemonType.tiny,
            color = colors.foreground,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .width(44.dp)
                .clickable { viewport.fit() }
                .padding(vertical = 8.dp),
        )
        ZoomStep(Icons.Filled.Add, "Zoom in") { viewport.zoomBy(1.3f) }
    }
}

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
    maskOpacity: Float = 0.5f,
    onMaskOpacity: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalLemon.current
    val showSize = tool != Tool.PICKER
    val showColor = tool == Tool.BRUSH || tool == Tool.PICKER
    val showMask = tool == Tool.ERASER || tool == Tool.REMOVE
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
            Text("Hold to pick", style = LemonType.tiny, color = colors.mutedForeground)
        }
        if (showMask) {
            // Right of the size, behind a divider: how strongly the red mask
            // layer sits over the cleanup and the artwork, so the hole can be
            // read without losing the page under it. The slider takes the rest
            // of the row (1.239).
            Box(
                Modifier
                    .width(1.dp)
                    .height(16.dp)
                    .background(colors.foreground.copy(alpha = 0.15f)),
            )
            Text("Mask", style = LemonType.tiny, color = colors.mutedForeground)
            var draft by remember(maskOpacity) { mutableFloatStateOf(maskOpacity) }
            Slider(
                value = draft,
                // Live, like the eye's slider: the overlay follows the thumb
                // rather than a frame after it lifts (1.171).
                onValueChange = {
                    draft = it
                    onMaskOpacity(it)
                },
                valueRange = 0f..1f,
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp),
                colors = SliderDefaults.colors(
                    thumbColor = colors.primary,
                    activeTrackColor = colors.primary,
                    inactiveTrackColor = colors.muted,
                ),
            )
            Text(
                "${(draft * 100).toInt()}%",
                style = LemonType.tiny,
                color = colors.mutedForeground,
                modifier = Modifier.width(34.dp),
                textAlign = TextAlign.End,
            )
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
    /** The held repeats: [onStrokeStep] moves each box's border, the fine font step moves one point (1.305). */
    onStrokeStep: (Float) -> Unit = { delta ->
        onStroke((typography.strokeWidth + delta).coerceIn(0f, 32f))
    },
    onFontSizeStepFine: (Int) -> Unit = onFontSizeStep,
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
                onRepeat = { onStrokeStep(-1f) },
            ) { onStroke((outline - 1f).coerceIn(0f, 32f)) }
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
                onRepeat = { onStrokeStep(1f) },
            ) { onStroke((outline + 1f).coerceIn(0f, 32f)) }

            // The box's actual font size. 0 returns to auto-fit; any other
            // value resizes the box so the text is drawn at that size.
            StepButton(
                label = "<",
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp),
                onRepeat = { onFontSizeStepFine(-1) },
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
                onRepeat = { onFontSizeStepFine(1) },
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