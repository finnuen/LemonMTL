package lemon.mtl.ui.settings

import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import lemon.mtl.ui.components.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import lemon.mtl.BuildConfig
import lemon.mtl.data.LogFiles
import lemon.mtl.data.UpdateState
import lemon.mtl.domain.BubbleFit
import lemon.mtl.domain.MAX_UNION_COVERAGE
import lemon.mtl.domain.MIN_UNION_COVERAGE
import lemon.mtl.domain.Untitled
import lemon.mtl.domain.formatDuration
import lemon.mtl.domain.formatHms
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.model.RunSummary
import lemon.mtl.export.MAX_EXPORT_DIGITS
import lemon.mtl.export.MIN_EXPORT_DIGITS
import lemon.mtl.model.Fonts
import lemon.mtl.model.FontCatalog
import lemon.mtl.ai.ThreadMode
import lemon.mtl.ai.Provider
import lemon.mtl.ai.ProviderFallback
import lemon.mtl.ai.Providers
import lemon.mtl.ai.ModelChoice
import lemon.mtl.ai.ModelKind
import lemon.mtl.ai.Reasoning
import lemon.mtl.ai.StageModels
import lemon.mtl.ai.Threading
import lemon.mtl.ai.cleanCredential
import lemon.mtl.model.Languages
import lemon.mtl.model.ModelLibrary
import lemon.mtl.render.TextFit
import lemon.mtl.service.BackgroundPerformance
import lemon.mtl.service.CompletionSound
import lemon.mtl.ui.components.ColorRow
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.components.boldMarked
import lemon.mtl.ui.components.DropdownField
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.FontPicker
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.ModelPicker
import lemon.mtl.ui.components.NumberField
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.StageModelPicker
import lemon.mtl.ui.components.StepButton
import lemon.mtl.ui.components.ToggleRow
import lemon.mtl.ui.theme.LemonThemes
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.LemonViewModel
import lemon.mtl.vm.SettingsState

@Composable
internal fun PipelineSection(
    settings: SettingsState,
    update: ((SettingsState) -> SettingsState) -> Unit,
    missingModels: Int,
    missingModelBytes: Long,
    missingAllModels: Int,
    missingAllBytes: Long,
    modelDownload: Float?,
    modelDownloadLabel: String,
    onDownloadModels: () -> Unit,
    onDownloadAllModels: () -> Unit,
    onCancelModelDownload: () -> Unit,
    onDeleteModel: (ModelChoice) -> Unit,
    onClearHistory: () -> Unit,
) {
    val colors = LocalLemon.current
    var confirmClearHistory by remember { mutableStateOf(false) }
    val modelRevision by ModelLibrary.revision.collectAsState()
    val downloadedModelBytes = remember(modelRevision) { ModelLibrary.downloadedBytes() }
    Card {
        ToggleRow(
            title = "Keep undo history",
            description = "Undo and redo still work after you close and reopen Lemon MTL. Up to " +
                "20 steps per project are kept in its folder; this can add a few megabytes to a " +
                "project, and some file managers may list those undo files.",
            checked = settings.persistHistory,
            onCheckedChange = { checked -> update { it.copy(persistHistory = checked) } },
        )
        Spacer(Modifier.height(4.dp))
        OutlineButton(
            text = "Clear all undo history files",
            modifier = Modifier.fillMaxWidth(),
            onClick = { confirmClearHistory = true },
        )
        if (confirmClearHistory) {
            AlertDialog(
                onDismissRequest = { confirmClearHistory = false },
                title = { Text("Clear all undo history files?", style = LemonType.heading) },
                text = {
                    Text(
                        "Saved undo history is deleted for every project, including archived and " +
                            "trashed ones, and the open project's undo stack is cleared. " +
                            "New edits start a fresh history while **Keep undo history** is on.",
                        style = LemonType.body,
                        color = colors.foreground,
                    )
                },
                dismissButton = {
                    TextButton(onClick = {
                        confirmClearHistory = false
                        onClearHistory()
                    }) { Text("Clear", color = colors.destructive) }
                },
                confirmButton = {
                    TextButton(onClick = { confirmClearHistory = false }) { Text("Cancel") }
                },
                containerColor = colors.popover,
            )
        }
        Spacer(Modifier.height(4.dp))

        Divider()
        Spacer(Modifier.height(10.dp))
        Text("Threading", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        Text(
            "How much CPU processing may use. More is faster; fewer run cooler and " +
                "leave the rest of the phone alone. Takes effect on the next run.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(8.dp))
        DropdownField(
            value = Threading.label(settings.threadMode),
            options = ThreadMode.values().map { it to Threading.label(it) },
            modifier = Modifier.fillMaxWidth(),
            onSelect = { mode -> update { it.copy(threadMode = mode) } },
        )

        Divider()
        Spacer(Modifier.height(10.dp))
        ToggleRow(
            title = "Keep screen on while processing",
            description = "Turn this on for long jobs, such as a bulk project run or a chapter " +
                "with many pages. The display stays awake only while a run or export is working, " +
                "then sleeps as usual.",
            checked = settings.keepScreenOn,
            onCheckedChange = { checked -> update { it.copy(keepScreenOn = checked) } },
        )

        Divider()
        Spacer(Modifier.height(10.dp))
        ToggleRow(
            title = "Skip failed pages",
            description = "If a stage fails on a page, mark that page as failed and continue with " +
                "the next one. The page stays unfinished, so resuming or a later run retries it; " +
                "turn this off to stop the whole run at the first failure.",
            checked = settings.skipFailedPages,
            onCheckedChange = { checked -> update { it.copy(skipFailedPages = checked) } },
        )

        Divider()
        Spacer(Modifier.height(10.dp))
        Text("Models", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        Text(
            "The models each pipeline stage uses. A model downloads the first time a stage needs it; " +
                "the project list shows how much is still missing.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "As a rule, a bigger model is slower and more accurate. On a slow phone, choose a " +
                "smaller model for the next chapter instead.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(10.dp))
        Text("Detection", style = LemonType.small, color = colors.foreground)
        Spacer(Modifier.height(4.dp))
        val detector = StageModels.detector(settings.detectorModel)
        StageModelPicker(
            choice = detector,
            choices = StageModels.DETECTORS,
            modifier = Modifier.fillMaxWidth(),
            onSelect = { picked -> update { it.copy(detectorModel = picked.id) } },
            onDelete = onDeleteModel,
        )
        Spacer(Modifier.height(4.dp))
        ModelNote(detector)
        Spacer(Modifier.height(10.dp))
        // The layout model's thresholds. AnimeText carries its own inside each
        // model size, so the whole block is hidden for a detector without them.
        val tuned = detector.kind == ModelKind.LAYOUT
        if (tuned) {
            Text("Detection thresholds", style = LemonType.small, color = colors.foreground)
            Spacer(Modifier.height(2.dp))
            Text(
                "Lower values detect more regions; higher values are stricter.",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
            Spacer(Modifier.height(4.dp))
            ThresholdRow("Text", settings.textThreshold) {
                update { s -> s.copy(textThreshold = it) }
            }
            ThresholdRow("Bubble", settings.bubbleThreshold) {
                update { s -> s.copy(bubbleThreshold = it) }
            }
            ThresholdRow("Panel", settings.panelThreshold) {
                update { s -> s.copy(panelThreshold = it) }
            }
            Spacer(Modifier.height(6.dp))
            OutlineButton("Reset to default") {
                update {
                    it.copy(
                        textThreshold = 0.25f,
                        bubbleThreshold = 0.5f,
                        panelThreshold = 0.4f,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        // A detector's own post-filter, so it sits with detection rather than
        // with the masking stage below.
        ToggleRow(
            title = "Remove combined text boxes",
            checked = settings.removeCombinedBoxes,
            onCheckedChange = { checked -> update { it.copy(removeCombinedBoxes = checked) } },
        )
        Text(
            "Sometimes the detector draws one box around two neighbouring lines as well as the " +
                "two separate boxes. This removes the combined box and keeps the two, so each line " +
                "gets its own translation.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
        CombinedBoxCoverageRow(
            value = settings.combinedBoxCoverage,
            enabled = settings.removeCombinedBoxes,
            onChange = { coverage -> update { it.copy(combinedBoxCoverage = coverage) } },
        )
        Spacer(Modifier.height(10.dp))
        Text("Bubble detection", style = LemonType.small, color = colors.foreground)
        Spacer(Modifier.height(4.dp))
        val bubble = StageModels.bubble(settings.bubbleModel)
        StageModelPicker(
            choice = bubble,
            choices = StageModels.BUBBLE_DETECTORS,
            modifier = Modifier.fillMaxWidth(),
            onSelect = { picked -> update { it.copy(bubbleModel = picked.id) } },
            onDelete = onDeleteModel,
        )
        Spacer(Modifier.height(4.dp))
        ModelNote(bubble)
        Spacer(Modifier.height(2.dp))
        Text(
            "Runs after detection, only while **Auto-fit to bubble** is on in **Settings → Fonts**. " +
                "It finds the balloons; the slider then sizes each dialogue text box to its balloon " +
                "during Detection.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(10.dp))
        Text("Masking", style = LemonType.small, color = colors.foreground)
        Spacer(Modifier.height(4.dp))
        val masker = StageModels.masker(settings.maskModel)
        StageModelPicker(
            choice = masker,
            choices = StageModels.MASKERS,
            modifier = Modifier.fillMaxWidth(),
            onSelect = { picked -> update { it.copy(maskModel = picked.id) } },
            onDelete = onDeleteModel,
        )
        Spacer(Modifier.height(4.dp))
        ModelNote(masker)
        Spacer(Modifier.height(4.dp))
        MaskDilationRow(settings.maskDilation) { px ->
            update { it.copy(maskDilation = px) }
        }
        Spacer(Modifier.height(10.dp))
        Text("Inpainting", style = LemonType.small, color = colors.foreground)
        Spacer(Modifier.height(4.dp))
        val inpainter = StageModels.inpaint(settings.inpaintModel)
        StageModelPicker(
            choice = inpainter,
            choices = StageModels.INPAINTERS,
            modifier = Modifier.fillMaxWidth(),
            onSelect = { picked -> update { it.copy(inpaintModel = picked.id) } },
            onDelete = onDeleteModel,
        )
        Spacer(Modifier.height(4.dp))
        ModelNote(inpainter)
        Spacer(Modifier.height(10.dp))
        Text("OCR", style = LemonType.small, color = colors.foreground)
        Spacer(Modifier.height(4.dp))
        val reader = StageModels.ocr(settings.ocrModel)
        StageModelPicker(
            choice = reader,
            choices = StageModels.OCRS,
            modifier = Modifier.fillMaxWidth(),
            onSelect = { picked -> update { it.copy(ocrModel = picked.id) } },
            onDelete = onDeleteModel,
        )
        Spacer(Modifier.height(4.dp))
        ModelNote(reader)
        Spacer(Modifier.height(12.dp))
        Divider()
        Spacer(Modifier.height(10.dp))
        // The banner on the project list sends the user here, so the download
        // has to be here: it fetches exactly the selected models' files, and a
        // run would otherwise start the same transfer on its own.
        Text("Downloads", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        if (modelDownload != null) {
            Text(
                "Downloading ${modelDownloadLabel.ifBlank { "models" }} · " +
                    "${(modelDownload * 100).toInt()}%",
                style = LemonType.small,
                color = colors.mutedForeground,
            )
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { modelDownload.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = colors.primary,
                trackColor = colors.muted,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Cancel",
                style = LemonType.small,
                color = colors.accentForeground,
                modifier = Modifier.clickable { onCancelModelDownload() }.padding(vertical = 4.dp),
            )
        } else {
            if (missingModels > 0) {
                Text(
                    if (missingModels == 1) {
                        "1 file is not downloaded yet — a run will fetch it too."
                    } else {
                        "$missingModels files are not downloaded yet — a run will fetch them too."
                    },
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
                Spacer(Modifier.height(8.dp))
            }
            // Two buttons in one row: what the selected models need, and
            // the rest of the catalogue. The buttons stay when there is
            // nothing to fetch, dimmed, so the state is readable rather
            // than a control that vanished.
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlineButton(
                    text = if (missingModels > 0) {
                        "Download · " + ModelLibrary.sizeLabel(missingModelBytes)
                    } else {
                        "Selected model is downloaded"
                    },
                    modifier = Modifier.weight(1f),
                    enabled = missingModels > 0,
                    compact = true,
                    onClick = onDownloadModels,
                )
                OutlineButton(
                    text = if (missingAllModels > 0) {
                        "Download all models · " + ModelLibrary.sizeLabel(missingAllBytes)
                    } else {
                        "All models are downloaded"
                    },
                    modifier = Modifier.weight(1f),
                    enabled = missingAllModels > 0,
                    compact = true,
                    onClick = onDownloadAllModels,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "**Download all models** fetches every detection, bubble, masking, OCR and " +
                    "inpainting model in the catalogue.",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Total downloaded model: ${ModelLibrary.sizeLabel(downloadedModelBytes)}",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
            // Breathing room before the rule that starts Exports: the caption
            // otherwise sat on the divider (1.266).
            Spacer(Modifier.height(10.dp))
        }

        Divider()
        Spacer(Modifier.height(10.dp))
        Text("Exports", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        val digits = settings.exportNameDigits.coerceIn(MIN_EXPORT_DIGITS, MAX_EXPORT_DIGITS)
        val numbered = digits > 0
        // The examples follow the width in use. At zero digits there is no
        // number, and the page name is the only name left.
        val example1 = "1".padStart(digits, '0')
        val example2 = "2".padStart(digits, '0')
        val later = "10".padStart(digits, '0')
        val setDigits: (Int) -> Unit = { next ->
            update {
                val width = next.coerceIn(MIN_EXPORT_DIGITS, MAX_EXPORT_DIGITS)
                it.copy(
                    exportNameDigits = width,
                    // Without a page number the page name is the only name left,
                    // so the option that removes it has nothing to remove.
                    removeOriginalName = if (width == 0) false else it.removeOriginalName,
                )
            }
        }
        ToggleRow(
            title = "Export archive as ZIP",
            description = "Write a **Comic archive** as **.zip** instead of **.cbz**. The pages and " +
                "their order are unchanged; use this when other software only opens **.zip** files.",
            checked = settings.exportArchiveAsZip,
            onCheckedChange = { checked -> update { it.copy(exportArchiveAsZip = checked) } },
        )
        ToggleRow(
            title = "Remove original name",
            description = if (numbered) {
                "Name exported images and archive entries by page order " +
                    "(**${literalText(example1)}**, **${literalText(example2)}**) instead of **${literalText(example1)}_<original name>**."
            } else {
                "Requires at least one page number digit; at zero digits the page name is the only name left."
            },
            checked = settings.removeOriginalName,
            enabled = numbered,
            onCheckedChange = { checked -> update { it.copy(removeOriginalName = checked) } },
        )
        Spacer(Modifier.height(2.dp))
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Page number digits", style = LemonType.small, color = colors.foreground)
                Text(
                    if (numbered) {
                        "Zero-padded, so **${literalText(example1)}** sorts before **${literalText(later)}**. At 0 there is no number, " +
                            "and the file uses the page's original name."
                    } else {
                        "At 0 there is no number, and the exported file uses the page's " +
                            "original name."
                    },
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                )
            }
            // Steps one at a time like the Properties border width. Zero is a
            // real value: no number, the page name alone.
            Row(
                Modifier.width(148.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepButton("<", Modifier.width(30.dp).height(34.dp)) {
                    setDigits(digits - 1)
                }
                NumberField(
                    value = digits.toFloat(),
                    min = MIN_EXPORT_DIGITS.toFloat(),
                    max = MAX_EXPORT_DIGITS.toFloat(),
                    decimals = 0,
                    modifier = Modifier.weight(1f),
                    onCommit = { value -> setDigits(value.toInt()) },
                )
                StepButton(">", Modifier.width(30.dp).height(34.dp)) {
                    setDigits(digits + 1)
                }
            }
        }
    }
}

/** What the selected model is good at, and the licence its weights carry. */
@Composable
internal fun ModelNote(choice: ModelChoice) {
    val colors = LocalLemon.current
    Text(choice.note, style = LemonType.tiny, color = colors.mutedForeground)
    if (choice.licence.isNotBlank()) {
        Spacer(Modifier.height(2.dp))
        Text(
            "Source: ${choice.licence}",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
    }
}

@Composable
internal fun MaskDilationRow(value: Int, onChange: (Int) -> Unit) {
    val colors = LocalLemon.current
    // The thumb follows the finger; the setting is written when it lifts, like
    // the thresholds above.
    var draft by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Mask dilation", style = LemonType.small, color = colors.foreground)
            Spacer(Modifier.weight(1f))
            Text(
                if (draft <= 0f) "off" else "${draft.toInt()} px",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
        }
        androidx.compose.material3.Slider(
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = { onChange(draft.toInt()) },
            valueRange = 0f..12f,
            // One mask cell is two page pixels, so the steps are two pixels.
            steps = 5,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Expands every mask by this many page pixels on all sides. At 0 the mask stays tight " +
                "to the lettering; larger values may reach balloon outlines and panel rules.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
    }
}

/**
 * How much of a combined box the smaller pieces must fill before the combined
 * box is removed. Dimmed while the toggle above is off, like the model
 * thresholds, so the control never disappears.
 */
@Composable
internal fun CombinedBoxCoverageRow(
    value: Float,
    enabled: Boolean,
    onChange: (Float) -> Unit,
) {
    val colors = LocalLemon.current
    // The thumb follows the finger; the setting is written when it lifts, like
    // the other thresholds.
    var draft by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Coverage needed",
                style = LemonType.small,
                color = if (enabled) colors.foreground else colors.mutedForeground,
            )
            Spacer(Modifier.weight(1f))
            Text(
                "${(draft * 100f).roundToInt()}%",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
        }
        androidx.compose.material3.Slider(
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = { onChange(draft) },
            valueRange = MIN_UNION_COVERAGE..MAX_UNION_COVERAGE,
            // 5-point steps from 50% to 95%, including the 75% default.
            steps = 8,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "How much of a combined box the smaller boxes together must fill for it to be " +
                "removed. Lower values remove more borderline boxes; 75% is the default.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
    }
}

@Composable
internal fun ThresholdRow(
    label: String,
    value: Float,
    enabled: Boolean = true,
    onChange: (Float) -> Unit,
) {
    val colors = LocalLemon.current
    // The thumb follows the finger, but the setting is written when it lifts:
    // a touch that slides off the slider leaves the threshold alone.
    var draft by remember(value) { mutableFloatStateOf(value) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        // Dimmed, not hidden: a hidden knob reads as a removed feature, and
        // the detector can be switched back in two taps.
        Text(
            label,
            style = LemonType.small,
            color = if (enabled) colors.foreground else colors.mutedForeground,
            modifier = Modifier.width(64.dp),
        )
        androidx.compose.material3.Slider(
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = { onChange(draft) },
            valueRange = 0.05f..0.95f,
            enabled = enabled,
            modifier = Modifier.weight(1f),
        )
        Text(
            String.format(java.util.Locale.US, "%.2f", draft),
            style = LemonType.tiny,
            color = colors.mutedForeground,
            modifier = Modifier.width(38.dp),
        )
    }
}
