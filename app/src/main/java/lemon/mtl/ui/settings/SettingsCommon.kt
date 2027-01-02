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
 * Paste and clear inside a field's right edge, the arrangement the editor's
 * source and translation fields use for paste and copy. Both the API key and
 * the base URL carry it; the key cannot be copied out, so the second action is
 * Clear rather than Copy.
 *
 * The clipboard is sanitised with [cleanCredential] before it is applied: a key
 * or URL pasted with a line break is rejected by the HTTP client as an invalid
 * header, and the field would then look filled but never work.
 */
@Composable
internal fun PasteClearActions(
    pasteLabel: String,
    clearLabel: String,
    clearEnabled: Boolean = true,
    onPaste: (String) -> Unit,
    onClear: () -> Unit,
) {
    val colors = LocalLemon.current
    val context = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }
    val isKey = clearLabel.contains("key", ignoreCase = true)
    Row(verticalAlignment = Alignment.CenterVertically) {
        GhostIconButton(Icons.Filled.ContentPaste, pasteLabel, size = 30) {
            val pasted = context.getSystemService(ClipboardManager::class.java)
                ?.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(context)
                ?.toString()
                ?.cleanCredential()
            if (!pasted.isNullOrEmpty()) onPaste(pasted)
        }
        Box(
            Modifier
                .width(1.dp)
                .height(16.dp)
                .background(colors.border),
        )
        GhostIconButton(Icons.Filled.Close, clearLabel, size = 30, enabled = clearEnabled) {
            confirmClear = true
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = {
                Text(if (isKey) "Clear API key?" else "Clear base URL?", style = LemonType.heading)
            },
            text = {
                Text(
                    if (isKey) {
                        "The API key will be removed from this provider. Paste or type it again to use the provider."
                    } else {
                        "The base URL will be removed from this endpoint. Enter or paste a URL before using it."
                    },
                    style = LemonType.body,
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
}

@Composable
internal fun Card(content: @Composable () -> Unit) {
    val colors = LocalLemon.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.panel)
            .border(1.dp, colors.border.copy(alpha = 0.8f), RoundedCornerShape(14.dp))
            .padding(14.dp),
    ) {
        content()
    }
}
