package lemon.mtl.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import lemon.mtl.ui.components.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import lemon.mtl.ai.ModelChoice
import lemon.mtl.ai.StageModels
import lemon.mtl.model.GuidanceSource
import lemon.mtl.model.Languages
import lemon.mtl.model.ModelLibrary
import lemon.mtl.model.RunChoices
import lemon.mtl.ai.Providers
import lemon.mtl.domain.RunScope
import lemon.mtl.domain.Untitled
import lemon.mtl.model.Scope
import lemon.mtl.model.Stage
import lemon.mtl.ui.components.NoOverscroll
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.components.DropUpStartOrDownPosition
import lemon.mtl.ui.components.DropUpPosition
import lemon.mtl.ui.components.DropdownField
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.ModelPicker
import lemon.mtl.ui.components.PrimaryButton
import lemon.mtl.ui.components.RadioRow
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.settings.InstructionProfilesDialog
import lemon.mtl.ui.settings.InstructionsEditor
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.LemonViewModel
import lemon.mtl.vm.RunStatus
import lemon.mtl.vm.SettingsState
import lemon.mtl.vm.UiState

/**
 * The run's mask dilation, under the masking models in their drop-up.
 *
 * With *one run* checked the slider is a draft for the next successful fill
 * and is not written to the global setting; unchecked, it edits the global
 * setting Settings → Pipeline shows.
 */
@Composable
internal fun MaskDilationRuns(vm: LemonViewModel, settings: SettingsState) {
    val colors = LocalLemon.current
    val oneRun = settings.maskDilationOneRun
    val shown = when {
        !oneRun -> settings.maskDilation
        settings.maskDilationPending >= 0 -> settings.maskDilationPending
        else -> settings.maskDilation
    }
    // The thumb follows the finger; the value is written when it lifts, like
    // the global slider in Settings.
    var draft by remember(shown, oneRun) { mutableFloatStateOf(shown.toFloat()) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Mask dilation", style = LemonType.small, color = colors.foreground)
            Spacer(Modifier.weight(1f))
            // A 13 dp box with a wider tap area: Material's Checkbox keeps
            // its 48 dp touch target and read as a giant tick beside this
            // row's tiny type.
            Row(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { vm.setMaskDilationOneRun(!oneRun) }
                    .padding(start = 2.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(13.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (oneRun) colors.primary else colors.background)
                        .border(
                            1.dp,
                            if (oneRun) colors.primary else colors.mutedForeground,
                            RoundedCornerShape(3.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (oneRun) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            tint = colors.primaryForeground,
                            modifier = Modifier.size(9.dp),
                        )
                    }
                }
                Spacer(Modifier.width(5.dp))
                Text("Next run only", style = LemonType.tiny, color = colors.foreground)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (draft <= 0f) "Off" else "${draft.toInt()} px",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
        }
        Slider(
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = {
                val value = draft.toInt()
                if (oneRun) {
                    vm.setPendingMaskDilation(value)
                } else {
                    vm.updateSettings { it.copy(maskDilation = value) }
                }
            },
            valueRange = 0f..12f,
            // One mask cell is two page pixels, so the steps are two pixels.
            steps = 5,
            modifier = Modifier.fillMaxWidth().height(28.dp),
        )
        Text(
            if (oneRun) {
                "Applies to the next fill, then reverts to the global value."
            } else {
                "Changes the global setting, also shown in **Settings → Pipeline**."
            },
            style = LemonType.tiny,
            color = colors.mutedForeground,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
internal fun StageOption(
    number: Int,
    label: String,
    detail: String,
    selected: Boolean,
    enabled: Boolean,
    runEnabled: Boolean,
    /** The stage's downloaded models; empty means a plain Run button. */
    models: List<ModelChoice> = emptyList(),
    selectedModel: String = "",
    sectionLabel: String = "Model",
    onPickModel: (ModelChoice) -> Unit = {},
    /** The bubble models shown under a divider in detection's drop-up (1.225). */
    bubbleModels: List<ModelChoice> = emptyList(),
    bubbleSelected: String = "",
    onPickBubble: (ModelChoice) -> Unit = {},
    /** Extra content under the model list, inside its drop-up. */
    footer: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
    onRun: (() -> Unit)?,
) {
    val colors = LocalLemon.current
    val labelColor = if (enabled) colors.foreground else colors.mutedForeground.copy(alpha = 0.55f)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (selected && enabled) colors.primary.copy(alpha = 0.16f) else colors.foreground.copy(alpha = 0.05f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "$number",
                style = LemonType.tiny,
                color = if (selected && enabled) colors.primary else colors.mutedForeground,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = LemonType.body, color = labelColor)
            Text(
                detail,
                style = LemonType.tiny,
                color = colors.mutedForeground,
                // Leave a little air before the tick: a long description used
                // to end hard against it and read as if it were underlined.
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        if (selected && enabled) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = colors.primary, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
        }
        // Both sheets carry per-stage Run controls; only the project list's
        // wraps them in a confirmation before running the ticked projects.
        if (onRun != null) {
            if (models.isEmpty()) {
                OutlineButton("Run", enabled = runEnabled, onClick = { onRun() })
            } else {
                StageRunControl(
                    models = models,
                    selectedId = selectedModel,
                    sectionLabel = sectionLabel,
                    bubbleModels = bubbleModels,
                    bubbleSelectedId = bubbleSelected,
                    onPickBubble = onPickBubble,
                    runEnabled = runEnabled,
                    onPick = onPickModel,
                    onRun = onRun,
                    footer = footer,
                )
            }
        }
    }
}

/**
 * `[▼ | Run]`: the arrow switches the stage's model among the ones already
 * downloaded, and Run starts the stage on its own.
 */
@Composable
internal fun StageRunControl(
    models: List<ModelChoice>,
    selectedId: String,
    runEnabled: Boolean,
    onPick: (ModelChoice) -> Unit,
    onRun: () -> Unit,
    sectionLabel: String = "Model",
    /** The bubble models shown under a divider in detection's drop-up (1.225). */
    bubbleModels: List<ModelChoice> = emptyList(),
    bubbleSelectedId: String = "",
    onPickBubble: (ModelChoice) -> Unit = {},
    /** Extra controls under the model list, inside the drop-up. */
    footer: (@Composable () -> Unit)? = null,
) {
    val colors = LocalLemon.current
    var open by remember { mutableStateOf(false) }
    // The menu is as wide as its longest name plus its size, not a fixed 240
    // dp: a name was cut to "Manga OCR CharSpot sm..." on a 240 dp menu. The
    // width is measured at the same styles the rows use, kept at least 240 dp
    // and inside the window.
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val windowWidth = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val menuChoices = models + bubbleModels
    val menuWidth = remember(menuChoices, measurer, density, windowWidth) {
        val extra = with(density) { (15.dp + 24.dp + 8.dp + 16.dp).toPx() }
        val widest = menuChoices.maxOfOrNull { choice ->
            val bytes = ModelLibrary.entriesNamed(choice.files).sumOf { it.bytes }
            val name = measurer.measure(AnnotatedString(choice.name), style = LemonType.body).size.width
            val size = if (bytes > 0) {
                measurer.measure(
                    AnnotatedString(ModelLibrary.sizeLabel(bytes)),
                    style = LemonType.small,
                ).size.width + with(density) { 8.dp.toPx() }
            } else {
                0f
            }
            name + size
        } ?: 0f
        val max = (windowWidth - 24.dp).coerceAtLeast(240.dp)
        with(density) { (widest + extra).toDp() }.coerceIn(240.dp, max)
    }
    Row(
        Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, colors.border, RoundedCornerShape(8.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Box(
                Modifier
                    .width(30.dp)
                    .height(34.dp)
                    .clickable { open = true },
                contentAlignment = Alignment.Center,
            ) {
                Text("\u25BC", style = LemonType.tiny, color = colors.foreground)
            }
            if (open) {
                // A drop-up, always: the sheet sits at the bottom of the
                // window, and Compose's DropdownMenu flipped per row — the
                // second row had enough space below it and opened downward
                // while the rest opened upward. The popup's bottom edge is
                // pinned to the arrow's top edge instead.
                Popup(
                    popupPositionProvider = DropUpPosition,
                    onDismissRequest = { open = false },
                    properties = PopupProperties(focusable = true),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        // One step darker than the sheet's popover, or the menu
                        // reads as part of the run sheet instead of on top of it.
                        color = colors.background,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .width(menuWidth)
                            .border(1.dp, colors.border, RoundedCornerShape(8.dp)),
                    ) {
                        Column {
                            ModelSectionLabel(sectionLabel)
                            models.forEach { choice ->
                                ModelMenuItem(
                                    choice = choice,
                                    selected = choice.id == selectedId,
                                ) {
                                    open = false
                                    onPick(choice)
                                }
                            }
                            if (bubbleModels.isNotEmpty()) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(colors.border),
                                )
                                ModelSectionLabel("Bubble detector")
                                bubbleModels.forEach { choice ->
                                    ModelMenuItem(
                                        choice = choice,
                                        selected = choice.id == bubbleSelectedId,
                                    ) {
                                        open = false
                                        onPickBubble(choice)
                                    }
                                }
                            }
                            if (footer != null) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(colors.border),
                                )
                                footer()
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.width(1.dp).height(18.dp).background(colors.border))
        Box(
            Modifier
                .height(34.dp)
                .clickable(enabled = runEnabled) { onRun() }
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "Run",
                style = LemonType.label,
                color = if (runEnabled) colors.foreground else colors.mutedForeground,
            )
        }
    }
}
