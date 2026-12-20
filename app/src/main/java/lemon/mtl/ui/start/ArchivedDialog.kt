package lemon.mtl.ui.start

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import lemon.mtl.ui.components.AlertDialog
import lemon.mtl.ui.components.DialogContentMaxHeight
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.data.ArchiveSort
import lemon.mtl.data.ProjectRepository
import lemon.mtl.domain.ListSelection
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.components.ProjectMeta
import lemon.mtl.ui.components.ReservedHeightBox
import lemon.mtl.ui.components.RowActionMenu
import lemon.mtl.ui.components.RowMenuItem
import lemon.mtl.ui.components.RowTickAndNumber
import lemon.mtl.ui.components.SelectRangeDialog
import lemon.mtl.ui.components.SortMenu
import lemon.mtl.ui.components.dragSelectItem
import lemon.mtl.ui.components.dragSelectSurface
import lemon.mtl.ui.components.rememberDragSelect
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The finished projects kept in `Lemon MTL/Archived`, out of the working list.
 *
 * Archiving is not deleting: a project is moved here intact and can be restored,
 * so the list stays short without losing a chapter that is done. The window
 * restores only; an archived project that should go for good is restored first
 * and deleted from the list, which keeps one confirmed delete rather than two
 * (1.241).
 *
 * Each row is numbered and ticked like a text layer (1.368), with the shared
 * `Select…` dialog; the row's three-dot menu restores every ticked entry when
 * that row is ticked, or its own entry alone otherwise (1.435, 1.445).
 */
@Composable
internal fun ArchivedDialog(
    entries: List<ProjectRepository.Archived>,
    /** App language defaults for a chapter that follows Settings. */
    defaultSource: String,
    defaultTarget: String,
    sort: ArchiveSort,
    onSort: (ArchiveSort) -> Unit,
    /** Restores the targets; the callback gets the folder paths that succeeded (1.389). */
    onRestore: (List<ProjectRepository.Archived>, (Set<String>) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val scroll = rememberScrollState()
    // Folder paths, not positions: a tick survives a re-sort and the list
    // shrinking after a restore.
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var selecting by remember { mutableStateOf(false) }
    val sorted = remember(entries, sort) { sort.sorted(entries) }
    val selectedEntries = sorted.filter { it.folder.absolutePath in selected }
    // Long-press a row and slide: the same selection gesture as the project,
    // page and layer lists (1.370).
    val drag = rememberDragSelect(
        itemCount = sorted.size,
        selectedIds = selected,
        idAt = { index -> sorted.getOrNull(index)?.folder?.absolutePath },
        onSelection = { selected = it },
        scrollBy = { scroll.scrollBy(it) },
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Archived", style = LemonType.heading) },
        text = {
            // The explanation stays; only the archived projects scroll (1.247).
            Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                Text(
                    "Finished projects and groups in this list are hidden from the project list. " +
                        "Restore a project or group to keep working on it.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                    modifier = Modifier.padding(start = 14.dp),
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Sort", style = LemonType.tiny, color = colors.mutedForeground)
                    Spacer(Modifier.width(6.dp))
                    val hasEntries = sorted.isNotEmpty()
                    SortMenu(
                        currentLabel = sort.label,
                        choices = ArchiveSort.entries.map { it.label },
                        enabled = hasEntries,
                        onSelect = { index -> onSort(ArchiveSort.entries[index]) },
                    )
                    Spacer(Modifier.weight(1f))
                    if (selectedEntries.isNotEmpty()) {
                        Text(
                            "${selectedEntries.size} selected",
                            style = LemonType.tiny,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        "Select…",
                        style = LemonType.tiny,
                        color = if (hasEntries) colors.primary else colors.mutedForeground.copy(alpha = 0.45f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = hasEntries) { selecting = true }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .scrollIndicator(scroll)
                        .padding(start = 14.dp)
                        // The surface is the visible list, not the tall content
                        // inside it, so the edge zones are at the top and bottom
                        // of what the finger can see and a drag near an edge
                        // scrolls the list (1.371).
                        .dragSelectSurface(drag)
                        .verticalScroll(scroll, enabled = !drag.active),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        if (sorted.isEmpty()) {
                            Text("Nothing archived.", style = LemonType.body, color = colors.mutedForeground)
                        }
                        sorted.forEachIndexed { index, entry ->
                            val path = entry.folder.absolutePath
                            val ticked = path in selected
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .dragSelectItem(drag, index)
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RowTickAndNumber(
                                    position = index + 1,
                                    selected = ticked,
                                    contentDescription = if (ticked) {
                                        "Deselect ${entry.name}"
                                    } else {
                                        "Select ${entry.name}"
                                    },
                                    onToggle = {
                                        if (!drag.clickMuted) {
                                            selected = if (ticked) selected - path else selected + path
                                        }
                                    },
                                )
                                ReservedHeightBox(
                                    modifier = Modifier.weight(1f),
                                    reserve = {
                                        Column {
                                            Text("M", style = LemonType.body, maxLines = 1)
                                            Text("M", style = LemonType.tiny, maxLines = 1)
                                            Text("M", style = LemonType.tiny, maxLines = 1)
                                        }
                                    },
                                ) {
                                    Column(Modifier.fillMaxWidth()) {
                                        Text(
                                            literalText(entry.name),
                                            style = LemonType.body,
                                            color = colors.foreground,
                                            maxLines = 1,
                                            // The dialog is narrower than the project list;
                                            // keep the end of a long name visible rather
                                            // than clipping it under the Restore button.
                                            overflow = TextOverflow.MiddleEllipsis,
                                        )
                                        val groupLanguage = if (entry.isGroup) {
                                            entry.groupLanguage(defaultSource, defaultTarget)
                                        } else {
                                            entry.language(defaultSource, defaultTarget)
                                        }
                                        ProjectMeta(
                                            pages = entry.pages,
                                            language = groupLanguage,
                                            verb = "archived",
                                            at = entry.archivedAt,
                                            translated = entry.translated,
                                            showDate = sort == ArchiveSort.LAST_ARCHIVED,
                                            isGroup = entry.isGroup,
                                            projectCount = entry.projectCount,
                                        )
                                    }
                                }
                                val rowSelected = path in selected
                                val targets = if (rowSelected) selectedEntries else listOf(entry)
                                RowActionMenu(
                                    contentDescription = "Project actions",
                                    enabled = !drag.clickMuted,
                                    actions = listOf(
                                        RowMenuItem(
                                            label = if (rowSelected && targets.size > 1) {
                                                val unit = if (targets.any { it.isGroup }) {
                                                    "entry" to "entries"
                                                } else {
                                                    "project" to "projects"
                                                }
                                                "Restore ${pluralize(targets.size, unit.first, unit.second)}"
                                            } else {
                                                "Restore"
                                            },
                                        ) {
                                            onRestore(targets) { restored ->
                                                selected = selected - restored
                                            }
                                        },
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = colors.primary) }
        },
        containerColor = colors.popover,
    )

    if (selecting) {
        SelectRangeDialog(
            title = "Select archived projects",
            unit = "project",
            total = sorted.size,
            selectedCount = selectedEntries.size,
            onAll = { selected = sorted.mapTo(HashSet()) { it.folder.absolutePath } },
            onNone = { selected = emptySet() },
            onInvert = {
                val all = sorted.mapTo(HashSet()) { it.folder.absolutePath }
                selected = all - (selected intersect all)
            },
            onRange = { positions ->
                val before = selectedEntries.mapTo(HashSet()) { it.folder.absolutePath }
                val (next, added) = ListSelection.addRange(
                    before,
                    sorted.map { it.folder.absolutePath },
                    positions,
                )
                selected = next
                added
            },
            onDismiss = { selecting = false },
        )
    }
}
