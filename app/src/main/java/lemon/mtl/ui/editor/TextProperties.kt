package lemon.mtl.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import lemon.mtl.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lemon.mtl.domain.Rotation
import lemon.mtl.model.Align
import lemon.mtl.model.FontCatalog
import lemon.mtl.model.Fonts
import lemon.mtl.model.TextLayer
import lemon.mtl.model.Typography
import lemon.mtl.model.WritingMode
import lemon.mtl.ui.components.ColorRow
import lemon.mtl.ui.components.DropdownField
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.FontPicker
import lemon.mtl.ui.components.NumberField
import lemon.mtl.ui.components.StepButton
import lemon.mtl.ui.components.formatNumber
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.LemonViewModel

/**
 * Type controls for the selected layers. Every control writes through
 * [LemonViewModel.updateTypography], which applies the change to the whole
 * selection and records one undo entry.
 *
 * The layout is deliberately dense, two fields per row where they fit, so the
 * type block does not push the layer list out of reach.
 *
 * The colours edited here are always the layer's own; the defaults in Settings
 * only seed new text and never override these.
 */
@Composable
fun TextProperties(
    vm: LemonViewModel,
    primary: TextLayer?,
    /** The size the box is drawn at when its own floor is 0 (auto). */
    effectiveSize: Float = 0f,
    favorites: Set<String> = emptySet(),
    /** Settings → Fonts' Border width step, for the outline stepper (1.526). */
    borderWidthStep: Int = 1,
) {
    val colors = LocalLemon.current
    // Nothing selected (1.374): the block stays in place, dimmed and blank,
    // so selecting a box never pushes the layer list down.
    val enabled = primary != null
    val typography = primary?.typography ?: Typography()
    val shownSize = effectiveSize
    val sizeLabel = if (shownSize <= 0f) "Auto" else formatNumber(shownSize, 1)

    FieldLabel("Font")
    Spacer(Modifier.height(3.dp))
    FontPicker(
        value = if (enabled) typography.font else "",
        // The whole library plus the imported files; the picker searches them.
        fonts = FontCatalog.ids(),
        favorites = favorites,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        onSelect = { family -> vm.updateTypography { it.copy(font = family) } },
        onToggleFavorite = vm::toggleFavoriteFont,
    )
    Spacer(Modifier.height(6.dp))

    FieldLabel("Colour")
    Spacer(Modifier.height(3.dp))
    ColorRow(
        value = if (enabled) typography.color else 0L,
        enabled = enabled,
        onChange = { color -> vm.updateTypography { it.copy(color = color) } },
    )
    Spacer(Modifier.height(6.dp))

    FieldLabel("Font size")
    Spacer(Modifier.height(3.dp))
    // The dropdown and the stepper group split the row like the two columns
    // below, so the number is exactly Border width's width and the two `<`, `>`
    // pairs line up (1.198).
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DropdownField(
            value = if (enabled) sizeLabel else "",
            placeholder = "",
            options = listOf(0f to "Auto") + SIZE_STEPS.map { it to it.toInt().toString() },
            modifier = Modifier.weight(1f),
            enabled = enabled,
            onSelect = { size ->
                // An exact size: the box is resized to the size that draws at
                // this font size. 0 returns to auto-fit.
                vm.setFontSize(size)
            },
        )
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Four points a tap, the selection bar's step: each selected box steps
            // from its own drawn size (1.197).
            StepButton(
                "<",
                Modifier.width(30.dp).height(34.dp),
                enabled = enabled,
                onRepeat = { vm.stepFontSize(-1) },
            ) { vm.stepFontSize(-1) }
            NumberField(
                value = typography.sizeOverride,
                displayValue = shownSize,
                min = 0f,
                max = 300f,
                decimals = 0,
                // A legacy size can be 25.5; focusing it must not round it just
                // by leaving the field.
                focusDecimals = 1,
                modifier = Modifier.weight(1f),
                placeholder = "Auto",
                enabled = enabled,
                // Typing waits for Done or focus loss; a half-typed number
                // would resize the box once per digit.
                onCommit = { },
                onCommitFinished = { size -> vm.setFontSize(size) },
                onEditingChanged = { focused ->
                    if (focused) vm.beginSizeEdit() else vm.endSizeEdit()
                },
            )
            StepButton(
                ">",
                Modifier.width(30.dp).height(34.dp),
                enabled = enabled,
                onRepeat = { vm.stepFontSize(1) },
            ) { vm.stepFontSize(1) }
        }
    }
    Spacer(Modifier.height(6.dp))

    // Two columns from here: alignment beside direction, rotation beside the
    // border width.
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Equal columns, and the chips fill theirs, so the Alignment block and
        // the Direction box are the same width.
        Column(Modifier.weight(1f)) {
            FieldLabel("Alignment")
            Spacer(Modifier.height(3.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(Align.START, Align.CENTER).forEach { align ->
                    PropertyChip(
                        label = when (align) {
                            Align.START -> "Start"
                            Align.CENTER -> "Center"
                            Align.END -> "End"
                            Align.JUSTIFY -> "Justify"
                        },
                        selected = enabled && typography.alignment == align,
                        dense = true,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        onClick = { vm.updateTypography { it.copy(alignment = align) } },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(Align.END, Align.JUSTIFY).forEach { align ->
                    PropertyChip(
                        label = when (align) {
                            Align.START -> "Start"
                            Align.CENTER -> "Center"
                            Align.END -> "End"
                            Align.JUSTIFY -> "Justify"
                        },
                        selected = enabled && typography.alignment == align,
                        dense = true,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        onClick = { vm.updateTypography { it.copy(alignment = align) } },
                    )
                }
            }
        }
        Column(Modifier.weight(1f)) {
            FieldLabel("Writing direction")
            Spacer(Modifier.height(3.dp))
            DropdownField(
                value = if (!enabled) {
                    ""
                } else {
                    when (typography.writingMode) {
                        WritingMode.AUTO -> "Auto"
                        WritingMode.HORIZONTAL -> "Horizontal"
                        WritingMode.VERTICAL -> "Vertical"
                    }
                },
                placeholder = "",
                options = listOf(
                    WritingMode.AUTO to "Auto",
                    WritingMode.HORIZONTAL to "Horizontal",
                    WritingMode.VERTICAL to "Vertical",
                ),
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                onSelect = { mode -> vm.updateTypography { it.copy(writingMode = mode) } },
            )
        }
    }
    Spacer(Modifier.height(6.dp))

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            FieldLabel("Rotation")
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (primary != null) "${Rotation.normalize(primary.angle).toInt()}\u00B0" else "",
                    style = LemonType.small,
                    color = colors.foreground,
                )
                PropertyChip(
                    label = "Reset to 0°",
                    selected = false,
                    dense = true,
                    enabled = enabled,
                    onClick = { primary?.let { vm.resetLayerAngle(it.id) } },
                )
            }
        }
        Column(Modifier.weight(1f)) {
            FieldLabel("Border width")
            Spacer(Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // One press moves by the Border width step (Settings → Fonts).
                StepButton(
                    "<",
                    Modifier.width(30.dp).height(34.dp),
                    enabled = enabled,
                    onRepeat = { vm.stepStrokeWidth(-borderWidthStep.toFloat()) },
                ) {
                    vm.stepStrokeWidth(-borderWidthStep.toFloat())
                }
                NumberField(
                    value = typography.strokeWidth,
                    min = 0f,
                    max = 32f,
                    decimals = 1,
                    modifier = Modifier.weight(1f),
                    placeholder = "0",
                    enabled = enabled,
                    onCommit = { stroke -> vm.updateTypography { it.copy(strokeWidth = stroke) } },
                    onEditingChanged = { focused ->
                        if (focused) vm.beginSizeEdit() else vm.endSizeEdit()
                    },
                )
                StepButton(
                    ">",
                    Modifier.width(30.dp).height(34.dp),
                    enabled = enabled,
                    onRepeat = { vm.stepStrokeWidth(borderWidthStep.toFloat()) },
                ) {
                    vm.stepStrokeWidth(borderWidthStep.toFloat())
                }
            }
        }
    }
    Spacer(Modifier.height(6.dp))

    FieldLabel("Border colour")
    Spacer(Modifier.height(3.dp))
    ColorRow(
        value = if (enabled) typography.strokeColor else 0L,
        enabled = enabled,
        onChange = { color -> vm.updateTypography { it.copy(strokeColor = color) } },
    )
}
