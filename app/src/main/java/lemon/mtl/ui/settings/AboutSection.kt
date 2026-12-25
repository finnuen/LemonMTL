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

/**
 * The two actions under About → Logs. Android has no folder intent that every
 * device answers, so a folder no file manager opens says so in place rather
 * than doing nothing. Before file access is granted the logs are in the app's
 * private storage, which no file manager can browse, so the folder button is
 * left out and the card says why.
 */
@Composable
internal fun LogActions(hasStorageAccess: Boolean) {
    val colors = LocalLemon.current
    val context = LocalContext.current
    var notice by remember { mutableStateOf<String?>(null) }
    val logFolder = remember { LogFiles.folder() }
    val browsable = remember { LogFiles.browsableFolder() }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlineButton(text = "Open current log", compact = true) {
            notice = if (LogFiles.openCurrent(context)) null else "No text viewer could open the log."
        }
        if (browsable != null) {
            OutlineButton(text = "Open log folder", compact = true) {
                notice = if (LogFiles.openFolder(context)) null else "No file manager could open the folder."
            }
        }
    }
    val note = when {
        browsable != null -> null
        logFolder == null -> "The log folder is not available for this launch."
        hasStorageAccess ->
            "This launch is still logging to the app's private folder; the public folder starts " +
                "with the next launch."
        else ->
            "Logs stay in the app's private storage until file access is granted, so no file " +
                "manager can open the folder."
    }
    note?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, style = LemonType.tiny, color = colors.mutedForeground)
    }
    notice?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, style = LemonType.tiny, color = colors.destructive)
    }
}

/**
 * The battery-optimisation switch, in the Processing card.
 *
 * A foreground service is not a blank cheque: Doze and an OEM freezer can still
 * park its threads or stop its network. The allow-list is the only switch a
 * user can give, so its state is read again whenever the screen resumes from
 * the system dialog.
 */
@Composable
internal fun BackgroundPerformanceRow() {
    val colors = LocalLemon.current
    val context = LocalContext.current
    var unrestricted by remember { mutableStateOf(BackgroundPerformance.isUnrestricted(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                unrestricted = BackgroundPerformance.isUnrestricted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (unrestricted) {
        Text(
            "Unrestricted background use is allowed: Android will not stop this app's " +
                "network or pause its threads while a run continues with the screen off.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
    } else {
        Text(
            "Android may slow or stop a background run when the screen is off. Allow " +
                "unrestricted background use so a chapter keeps going after you leave the app.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(8.dp))
        OutlineButton(text = "Allow background use") {
            BackgroundPerformance.requestUnrestricted(context)
        }
    }
}

/**
 * About → Run timing summary: one collapsible row per finished run, newest first.
 * Closed by default so twenty runs do not turn the About tab into a wall of
 * timings.
 */
@Composable
internal fun RunTimingSummaryCard(summaries: List<RunSummary>, onClear: () -> Unit) {
    val colors = LocalLemon.current
    var confirmClear by remember { mutableStateOf(false) }
    val stamp = remember {
        java.text.SimpleDateFormat("dd-MM-yyyy, HH:mm", java.util.Locale.getDefault())
    }
    Card {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Run timing summary",
                style = LemonType.label,
                color = colors.foreground,
                modifier = Modifier.weight(1f),
            )
            OutlineButton(
                text = "Clear",
                compact = true,
                enabled = summaries.isNotEmpty(),
                onClick = { confirmClear = true },
            )
        }
        if (confirmClear) {
            AlertDialog(
                onDismissRequest = { confirmClear = false },
                title = { Text("Clear run timing summary?", style = LemonType.heading) },
                text = {
                    Text(
                        "Removes every saved run timing entry, including project names, text box " +
                            "counts and stage times. This cannot be undone.",
                        style = LemonType.body,
                        color = colors.foreground,
                    )
                },
                dismissButton = {
                    TextButton(onClick = {
                        confirmClear = false
                        onClear()
                    }) { Text("Clear", color = colors.destructive) }
                },
                confirmButton = {
                    TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
                },
                containerColor = colors.popover,
            )
        }
        Spacer(Modifier.height(4.dp))
        if (summaries.isEmpty()) {
            Text(
                "No finished runs yet. A completed run records its stage times here.",
                style = LemonType.small,
                color = colors.mutedForeground,
            )
            return@Card
        }
        Text(
            "Tap a run to see its project, text box count and stage times.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(6.dp))
        summaries.forEachIndexed { index, summary ->
            var expanded by remember(summary.at, summary.durationMs) {
                mutableStateOf(false)
            }
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { expanded = !expanded }
                        .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (expanded) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = if (expanded) "Collapse run" else "Expand run",
                        tint = colors.mutedForeground,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "run ${stamp.format(java.util.Date(summary.at))}",
                        style = LemonType.small,
                        color = colors.foreground,
                    )
                }
                if (expanded) {
                    Column(Modifier.padding(start = 22.dp, bottom = 8.dp)) {
                        val lines = buildList {
                            add("Finished in ${formatDuration(summary.durationMs, comma = true)}")
                            addAll(summary.projects)
                            add(pluralize(summary.textBoxes, "text box", "text boxes"))
                            add("detector: ${summary.detectorCount}, ${formatHms(summary.detectorMs)}")
                            add("bubble: ${summary.bubbleCount}, ${formatHms(summary.bubbleMs)}")
                            add("masking: ${summary.maskingCount}, ${formatHms(summary.maskingMs)}")
                            add("inpaint: ${summary.inpaintCount}, ${formatHms(summary.inpaintMs)}")
                            add("OCR: ${summary.ocrCount}, ${formatHms(summary.ocrMs)}")
                            add("translator: ${summary.translatorCount}, ${formatHms(summary.translatorMs)}")
                        }
                        lines.forEach { line ->
                            Text(
                                literalText(line),
                                style = LemonType.tiny,
                                color = if (line.startsWith("Finished")) {
                                    colors.foreground
                                } else {
                                    colors.mutedForeground
                                },
                            )
                        }
                    }
                }
                if (index != summaries.lastIndex) Divider()
            }
        }
    }
}

/**
 * One label/value line in the About tab: the label in the muted colour and the
 * value allowed to wrap, so a long pipeline list or path reads in place.
 */
@Composable
internal fun AboutLine(label: String, value: String) {
    val colors = LocalLemon.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            style = LemonType.small,
            color = colors.mutedForeground,
            modifier = Modifier.width(108.dp),
        )
        Text(
            literalText(value),
            style = LemonType.small,
            color = colors.foreground,
            modifier = Modifier.weight(1f),
        )
    }
}
