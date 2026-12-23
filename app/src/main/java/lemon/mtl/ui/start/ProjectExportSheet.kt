package lemon.mtl.ui.start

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
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.components.DropdownField
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.NumberField
import lemon.mtl.ui.components.PrimaryButton
import lemon.mtl.ui.components.RadioRow
import lemon.mtl.ui.components.StepButton
import lemon.mtl.ui.components.ToggleRow
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.SettingsState

/**
 * Export from the project list: the same choices as the editor's sheet, minus
 * the page scope, because the ticked projects are the scope. Each project
 * contributes all of its pages and lands under its own name.
 */
/** One tap of the quality stepper, in percent (1.182). */
private const val QUALITY_STEP = 5

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ProjectExportSheet(
    projectCount: Int,
    pageCount: Int,
    /**
     * The group the card names: set only when projects were ticked directly
     * and all live in one group. A ticked group row passes null - the group is
     * already part of each project's own path.
     */
    group: String?,
    settings: SettingsState,
    onDismiss: () -> Unit,
    onPickFolder: () -> Unit,
    onResetFolder: () -> Unit,
    onExport: (ExportFormat, ExportImageFormat, Int, Boolean) -> Unit,
) {
    val colors = LocalLemon.current
    // A step starts from the number in the box, not from a draft the field is
    // still holding (1.186); see ExportSheet.
    val focus = LocalFocusManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val maxContentHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
        (androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height * 0.72f).toDp()
    }
    val sheetScroll = rememberScrollState()
    var format by remember { mutableStateOf(ExportFormat.of(settings.exportFormat)) }
    var imageFormat by remember { mutableStateOf(ExportImageFormat.of(settings.exportImageFormat)) }
    var quality by remember { mutableIntStateOf(settings.exportQuality) }
    // Only the project archive can carry the undo stacks; remembered like the
    // format and the quality.
    var includeHistory by remember { mutableStateOf(settings.exportHistory) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.popover,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .scrollIndicator(sheetScroll)
                .heightIn(max = maxContentHeight)
                .verticalScroll(sheetScroll)
                .padding(horizontal = 16.dp),
        ) {
            Text("Export projects", style = LemonType.heading, color = colors.foreground)
            Spacer(Modifier.height(2.dp))
            Text(
                "${pluralize(projectCount, "project")}, ${pluralize(pageCount, "page")} total. Every ticked project exports all its pages.",
                style = LemonType.small,
                color = colors.mutedForeground,
            )
            Spacer(Modifier.height(14.dp))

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
                        if (settings.exportTreeUri.isBlank()) "Tap to choose a folder" else "Tap to change folder",
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                }
                GhostIconButton(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "Reset to default",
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
                        // Narrower than the whole row: the 5 % stepper and its
                        // number sit beside it (1.182).
                        modifier = Modifier.weight(1f),
                        onSelect = { imageFormat = it },
                    )
                    if (imageFormat == ExportImageFormat.PNG) {
                        Text("lossless", style = LemonType.tiny, color = colors.mutedForeground)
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

            // The slot the image format takes for the picture formats.
            if (format == ExportFormat.ZIP) {
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "Include undo history",
                    description = "Imported zips keep undo and redo history: up to " +
                        "20 steps plus the overlay images the history needs, so each file can be " +
                        "several megabytes larger.",
                    checked = includeHistory,
                    onCheckedChange = { includeHistory = it },
                )
            }

            Spacer(Modifier.height(14.dp))
            PrimaryButton(
                text = "Export ${pluralize(projectCount, "project")}",
                enabled = projectCount > 0 && pageCount > 0,
                onClick = { onExport(format, imageFormat, quality, includeHistory) },
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}
