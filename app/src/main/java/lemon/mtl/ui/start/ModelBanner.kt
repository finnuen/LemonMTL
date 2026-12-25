package lemon.mtl.ui.start

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import lemon.mtl.ui.components.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import lemon.mtl.data.ProjectRepository
import lemon.mtl.model.ModelLibrary
import lemon.mtl.model.Project
import lemon.mtl.model.ProjectGroup
import lemon.mtl.model.ProjectSort
import lemon.mtl.model.languages
import lemon.mtl.model.sortedGroups
import lemon.mtl.export.ExportFormat
import lemon.mtl.export.ExportImageFormat
import lemon.mtl.ui.components.CountPill
import lemon.mtl.ui.components.DeleteSelectedDialog
import lemon.mtl.ui.components.DialogContentMaxHeight
import lemon.mtl.ui.components.DropUpOrDownPosition
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.RowTick
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.PrimaryButton
import lemon.mtl.ui.components.ReservedHeightBox
import lemon.mtl.ui.components.SelectRangeDialog
import lemon.mtl.ui.components.SortMenu
import lemon.mtl.ui.components.dragSelectItem
import lemon.mtl.ui.components.dragSelectSurface
import lemon.mtl.ui.components.rememberDragSelect
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.editor.InferenceSheet
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.editor.ProcessingPanel
import lemon.mtl.domain.ListSelection
import lemon.mtl.domain.RenameTarget
import lemon.mtl.domain.ReplaceScope
import lemon.mtl.domain.groupLanguageSummary
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.domain.selectionNoun
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.LemonViewModel
import lemon.mtl.vm.RunStatus
import lemon.mtl.vm.SettingsState
import java.io.File
import lemon.mtl.vm.UiState

/**
 * The model notice at the top of the project page: what is missing, what it
 * costs, and that the app is still usable without it. Dismissing hides it for
 * this launch only, so someone who forgets why a run stops still sees it later.
 */
@Composable
internal fun ModelBanner(
    count: Int,
    bytes: Long,
    defaultMissing: Int,
    defaultBytes: Long,
    progress: Float?,
    label: String,
    granted: Boolean,
    onDownloadDefaults: () -> Unit,
    onUseDefaults: () -> Unit,
    onDownloadModels: () -> Unit,
    onChooseModels: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val size = ModelLibrary.sizeLabel(bytes)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel)
            .border(1.dp, colors.border.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
            .padding(14.dp),
    ) {
        Row {
            Column(Modifier.weight(1f)) {
                Text(
                    if (count == 1) "1 model file is missing" else "$count model files are missing",
                    style = LemonType.label,
                    color = colors.foreground,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    if (granted) {
                        if (progress != null) {
                            "Detection, OCR and inpainting use models that are not downloaded yet. " +
                                "The download is in progress; **Cancel** stops it. " +
                                "Pages, text boxes, fonts and exports work without models."
                        } else if (defaultMissing > 0) {
                            "Detection, OCR and inpainting use models that are not downloaded yet. " +
                                "**Download defaults** selects the default models and fetches them now, " +
                                "or choose models in **Settings → Pipeline**; a run downloads what it needs. " +
                                "Pages, text boxes, fonts and exports work without models."
                        } else {
                            "Detection, OCR and inpainting use models that are not downloaded yet. " +
                                "**Download models** fetches the selected models now, or **Use defaults** " +
                                "switches to the default models already on the phone; a run downloads what it needs. " +
                                "Pages, text boxes, fonts and exports work without models."
                        }
                    } else {
                        // Without the grant the app cannot see Lemon MTL/Models, so a
                        // returning user would download the models a second time.
                        "Choose the models in **Settings → Pipeline**. If you have used Lemon MTL " +
                            "before, grant file access first — the models may already be in phone " +
                            "storage. Pages, text boxes, fonts and exports work without models."
                    },
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
            }
            GhostIconButton(
                Icons.Filled.Close,
                "Dismiss",
                size = 26,
                tint = colors.mutedForeground,
                onClick = onDismiss,
            )
        }
        Spacer(Modifier.height(10.dp))
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = colors.primary,
                trackColor = colors.muted,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Downloading ${label.ifBlank { "models" }} · ${(progress * 100).toInt()}%",
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Cancel",
                    style = LemonType.tiny,
                    color = colors.accentForeground,
                    modifier = Modifier
                        .clickable { onCancel() }
                        .padding(6.dp),
                )
            }
        } else if (defaultMissing > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PrimaryButton(
                    text = "Download defaults · ${ModelLibrary.sizeLabel(defaultBytes)}",
                    modifier = Modifier.weight(1f),
                    compact = true,
                    onClick = onDownloadDefaults,
                )
                OutlineButton(
                    text = "Choose models",
                    modifier = Modifier.weight(1f),
                    compact = true,
                    onClick = onChooseModels,
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlineButton(
                    text = "Use defaults",
                    modifier = Modifier.weight(1f),
                    compact = true,
                    onClick = onUseDefaults,
                )
                PrimaryButton(
                    text = "Download models · $size",
                    modifier = Modifier.weight(1f),
                    compact = true,
                    onClick = onDownloadModels,
                )
            }
        }
    }
}
