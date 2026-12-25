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
internal fun AppearanceSection(settings: SettingsState, update: ((SettingsState) -> SettingsState) -> Unit) {
    val colors = LocalLemon.current
    val context = LocalContext.current
    Card {
        FieldLabel("Theme")
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("light" to "Light", "dark" to "Dark", "system" to "System").forEach { (value, label) ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (settings.theme == value) colors.primary else colors.muted)
                        .clickable { update { it.copy(theme = value) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = LemonType.small,
                        color = if (settings.theme == value) colors.primaryForeground else colors.foreground,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Divider()
        Spacer(Modifier.height(10.dp))
        FieldLabel("Palette")
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LemonThemes.labels.forEach { (id, label) ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (settings.palette == id) colors.primary else colors.muted)
                        .clickable { update { it.copy(palette = id) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = LemonType.tiny,
                        color = if (settings.palette == id) colors.primaryForeground else colors.foreground,
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Card {
        FieldLabel("Completion sound")
        Spacer(Modifier.height(2.dp))
        Text(
            "Plays when a run, a single-page inpaint or an export finishes. " +
                "Finishes of 5 seconds or less stay quiet while the app is open; " +
                "background finishes and failures always play it. Imports stay silent.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(8.dp))
        val sounds = remember { CompletionSound.choices(context) }
        DropdownField(
            value = sounds.firstOrNull { it.first == settings.notificationSound }?.second
                ?: "Default notification",
            options = sounds.map { it.second to it.second },
            modifier = Modifier.fillMaxWidth(),
            onSelect = { label ->
                val uri = sounds.firstOrNull { it.second == label }?.first ?: "default"
                update { it.copy(notificationSound = uri) }
                CompletionSound.play(context, uri, settings.notificationVolume)
            },
        )
        Spacer(Modifier.height(10.dp))
        FieldLabel("Volume")
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                0f to "Mute", 0.25f to "25%", 0.5f to "50%", 0.75f to "75%", 1f to "100%",
            ).forEach { (level, label) ->
                val selected = kotlin.math.abs(settings.notificationVolume - level) < 0.02f
                Box(
                    Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) colors.primary else colors.muted)
                        .clickable { update { it.copy(notificationVolume = level) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = LemonType.tiny,
                        color = if (selected) colors.primaryForeground else colors.foreground,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlineButton("Preview") {
            CompletionSound.play(context, settings.notificationSound, settings.notificationVolume)
        }
    }
}

/**
 * The bubble box sizing: the switch, the percentage and the project action.
 *
 * The slider is applied right after the bubble detector during Detection; the
 * project action re-fits existing boxes without re-running Detection. It lives
 * in Fonts, next to the minimum size, because both decide how large a
 * translation is drawn. The balloon model itself is chosen in Pipeline →
 * Bubble detection; this card only says what to do with the balloons.
 */
@Composable
internal fun AutoFitBubbleCard(
    settings: SettingsState,
    projectName: String?,
    textCount: Int,
    onUpdate: ((SettingsState) -> SettingsState) -> Unit,
    onApply: () -> Unit,
) {
    val colors = LocalLemon.current
    // The thumb follows the finger and the setting is written on release; a
    // touch that slides off leaves the percentage alone.
    var draft by remember(settings.bubbleFitPercent) { mutableFloatStateOf(settings.bubbleFitPercent) }
    var confirming by remember { mutableStateOf(false) }
    Card {
        Text("Auto-fit to bubble", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        Text(
            "During Detection, the bubble detector sizes each text box inside a balloon to the " +
                "percentage below and saves that bubble frame hidden, so translated text auto-fits " +
                "inside it. A box trims to its text when it leaves focus; the hidden frame stays for " +
                "**Apply to this project**. The tight detector box stays hidden for masking, " +
                "inpainting and OCR. This does not fit every balloon perfectly — a curved outline, " +
                "a long word or two merged balloons can still leave gaps — but it works for most.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(6.dp))
        ToggleRow(
            title = "Auto-fit to bubble",
            description = "After the bubble detector runs in Detection, size each lone dialogue " +
                "box to the percentage below. A box trims to its text when it leaves focus; " +
                "**Apply to this project** re-fits the open project from the saved bubble frame " +
                "to the current size and trims each box back to its text.",
            checked = settings.autoFitToBubble,
            onCheckedChange = { checked -> onUpdate { it.copy(autoFitToBubble = checked) } },
        )
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Text box size",
                style = LemonType.small,
                color = if (settings.autoFitToBubble) colors.foreground else colors.mutedForeground,
                modifier = Modifier.width(104.dp),
            )
            androidx.compose.material3.Slider(
                value = draft,
                onValueChange = { draft = it },
                onValueChangeFinished = {
                    onUpdate { state -> state.copy(bubbleFitPercent = draft) }
                },
                valueRange = BubbleFit.MIN_PERCENT..BubbleFit.MAX_PERCENT,
                enabled = settings.autoFitToBubble,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${draft.toInt()}%",
                style = LemonType.small,
                color = colors.mutedForeground,
                textAlign = TextAlign.End,
                modifier = Modifier.width(44.dp),
            )
        }
        Text(
            "100% is the balloon's inner frame, 50% is half of that, and 150% reaches past the " +
                "outline. Text stays at least **Minimum font size** when that is larger than the fit, " +
                "and **Auto** leaves the fit unchanged. The hidden detector box is what masking, " +
                "inpainting and OCR use.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(8.dp))
        OutlineButton(
            text = "Apply to this project",
            enabled = settings.autoFitToBubble && projectName != null && textCount > 0,
            onClick = { confirming = true },
        )
        Spacer(Modifier.height(2.dp))
        Text(
            when {
                !settings.autoFitToBubble ->
                    "Turn on **Auto-fit to bubble** to change the percentage and apply it to a project."
                projectName == null ->
                    "Open a project to apply the fit to every balloon in it."
                else ->
                    "Re-sizes every text box inside a balloon in **${literalText(projectName)}** from its " +
                        "saved hidden bubble frame to the current percentage, then trims each box back to " +
                        "its text without re-running Detection; this is one undo step."
            },
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
    }
    if (confirming && settings.autoFitToBubble && projectName != null) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Apply bubble size?", style = LemonType.heading) },
            text = {
                Text(
                    "Every bubble text box in **${literalText(projectName)}** will be re-sized from " +
                        "its saved bubble frame to ${settings.bubbleFitPercent.toInt()}% of its balloon, " +
                        "then trimmed back to its text. Masking, OCR and inpainting keep using the " +
                        "hidden detector box. One undo restores the previous boxes.",
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        onApply()
                    },
                ) { Text("Apply", color = colors.primary) }
            },
            confirmButton = {
                TextButton(onClick = { confirming = false }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }
}
