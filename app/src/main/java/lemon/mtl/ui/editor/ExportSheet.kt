package lemon.mtl.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import lemon.mtl.ui.components.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.export.ExportFormat
import lemon.mtl.export.ExportImageFormat
import lemon.mtl.export.MIN_EXPORT_QUALITY
import lemon.mtl.export.ExportLocation
import lemon.mtl.export.ExportScope
import lemon.mtl.export.ExportSelection
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.components.DropdownField
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.NoOverscroll
import lemon.mtl.ui.components.NumberField
import lemon.mtl.ui.components.PrimaryButton
import lemon.mtl.ui.components.RadioRow
import lemon.mtl.ui.components.StepButton
import lemon.mtl.ui.components.ToggleRow
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.SettingsState
import lemon.mtl.vm.UiState

/** One tap of the quality stepper, in percent (1.182). */
private const val QUALITY_STEP = 5

/**
 * Export sheet: which pages, which container, and where it lands. The folder
 * is picked with the system file picker and persisted, so the next export goes
 * to the same place without asking again.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(
    state: UiState,
    settings: SettingsState,
    onDismiss: () -> Unit,
    onPickFolder: () -> Unit,
    onResetFolder: () -> Unit,
    onExport: (ExportFormat, ExportScope, ExportImageFormat, Int, Boolean) -> Unit,
) {
    val colors = LocalLemon.current
    // The open project's group - or, for an archived or recycled preview, the
    // group it came from - so the card names where the export really lands.
    val group = state.openedReadOnlyGroup ?: state.project?.let { project ->
        state.groups.firstOrNull { project.id in it.projectIds }?.name
    }
    // A step starts from the number in the box, not from a draft the field is
    // still holding: without this the field's next commit put its own text back
    // and a tap on < or > looked like it did nothing (1.186).
    val focus = LocalFocusManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val maxContentHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
        (androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height * 0.72f).toDp()
    }
    val sheetScroll = rememberScrollState()
    var format by remember { mutableStateOf(ExportFormat.of(settings.exportFormat)) }
    var imageFormat by remember { mutableStateOf(ExportImageFormat.of(settings.exportImageFormat)) }
    var quality by remember { mutableIntStateOf(settings.exportQuality) }
    // Only the project archive can carry the undo stacks; the sheet reopens
    // with the last answer, like the format and the quality.
    var includeHistory by remember { mutableStateOf(settings.exportHistory) }
    var scope by remember {
        mutableStateOf(if (state.selectedPages.isEmpty()) ExportScope.ALL_PAGES else ExportScope.SELECTED_PAGES)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.popover,
    ) {
        NoOverscroll {
            Column(
                Modifier
                    .fillMaxWidth()
                    .scrollIndicator(sheetScroll)
                    .heightIn(max = maxContentHeight)
                    .verticalScroll(sheetScroll)
                    .padding(horizontal = 16.dp),
            ) {
                Text("Export", style = LemonType.heading, color = colors.foreground)
                Spacer(Modifier.height(2.dp))
                Text(
                    "Saves the rendered pages to the folder below.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
                Spacer(Modifier.height(14.dp))

                FieldLabel("Pages")
                Spacer(Modifier.height(4.dp))
                ExportScope.values().forEach { option ->
                    val available = ExportSelection.available(state.project, state.page, state.selectedPages, option)
                    RadioRow(
                        label = option.label,
                        detail = when (option) {
                            ExportScope.CURRENT_PAGE ->
                                state.page?.label?.let(::literalText) ?: "No page open"
                            ExportScope.SELECTED_PAGES ->
                                "${pluralize(state.selectedPages.size, "page", "pages")} ticked in the pages rail"
                            ExportScope.ALL_PAGES ->
                                "${pluralize(state.project?.pages?.size ?: 0, "page", "pages")} in this project"
                        },
                        selected = scope == option,
                        enabled = available,
                        onClick = { scope = option },
                    )
                }

                Spacer(Modifier.height(10.dp))
                Divider()
                Spacer(Modifier.height(10.dp))

                FieldLabel("Format")
                Spacer(Modifier.height(4.dp))
                ExportFormat.values().forEach { option ->
                    RadioRow(
                        label = option.title(archiveAsZip = settings.exportArchiveAsZip),
                        detail = option.description(archiveAsZip = settings.exportArchiveAsZip),
                        selected = format == option,
                        onClick = { format = option },
                    )
                }

                Spacer(Modifier.height(10.dp))
                Divider()
                Spacer(Modifier.height(10.dp))

                FieldLabel("Save location")
                Spacer(Modifier.height(6.dp))
                // The reset sits inside the folder card, at its right end: one row
                // for the whole choice, as the reference layout has it.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.background)
                        .border(1.dp, colors.input, RoundedCornerShape(8.dp))
                        .clickable { onPickFolder() }
                        .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Folder,
                        contentDescription = null,
                        tint = colors.mutedForeground,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            literalText(ExportLocation.label(settings.exportTreeUri, format, group)),
                            style = LemonType.body,
                            color = colors.foreground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (settings.exportTreeUri.isBlank()) {
                                "Tap to choose a folder"
                            } else {
                                "Tap to change folder"
                            },
                            style = LemonType.tiny,
                            color = colors.mutedForeground,
                        )
                    }
                    GhostIconButton(
                        icon = Icons.Filled.Refresh,
                        contentDescription = "Reset to default folder",
                        enabled = settings.exportTreeUri.isNotBlank(),
                        onClick = onResetFolder,
                    )
                }

                if (format == ExportFormat.IMAGES || format == ExportFormat.CBZ) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DropdownField(
                            value = imageFormat.label,
                            options = ExportImageFormat.entries.map { it to it.label },
                            // Narrower than the whole row: the 5 % stepper and
                            // its number sit beside it (1.182).
                            modifier = Modifier.weight(1f),
                            onSelect = { imageFormat = it },
                        )
                        if (imageFormat == ExportImageFormat.PNG) {
                            // A PNG has no quality: Android ignores the number and
                            // writes the same bytes, so say so instead of showing a
                            // control that does nothing.
                            Text(
                                "Lossless",
                                style = LemonType.tiny,
                                color = colors.mutedForeground,
                            )
                        } else {
                            StepButton("<", Modifier.width(30.dp).height(30.dp)) {
                                focus.clearFocus()
                                quality = (quality - QUALITY_STEP).coerceAtLeast(MIN_EXPORT_QUALITY)
                            }
                            NumberField(
                                value = quality.toFloat(),
                                onCommit = { quality = it.toInt().coerceIn(MIN_EXPORT_QUALITY, 100) },
                                modifier = Modifier.width(72.dp),
                                min = MIN_EXPORT_QUALITY.toFloat(),
                                max = 100f,
                                // The unit lives in the box, so the row reads
                                // `< 100% >` (1.183).
                                suffix = "%",
                            )
                            StepButton(">", Modifier.width(30.dp).height(30.dp)) {
                                focus.clearFocus()
                                quality = (quality + QUALITY_STEP).coerceAtMost(100)
                            }
                        }
                    }
                }

                // The slot the image format takes for the picture formats: a
                // project archive has no pixels of its own, but it can carry
                // the undo history.
                if (format == ExportFormat.ZIP) {
                    Spacer(Modifier.height(8.dp))
                    ToggleRow(
                        title = "Include undo history",
                        description = "Keeps **Undo** and **Redo** history when this project is imported. " +
                            "Up to 20 steps and the overlays they need are included, so the file can be " +
                            "several megabytes larger.",
                        checked = includeHistory,
                        onCheckedChange = { includeHistory = it },
                    )
                }

                Spacer(Modifier.height(14.dp))
                PrimaryButton(
                    text = "Export",
                    enabled = ExportSelection.available(state.project, state.page, state.selectedPages, scope),
                    onClick = { onExport(format, scope, imageFormat, quality, includeHistory) },
                )
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}
