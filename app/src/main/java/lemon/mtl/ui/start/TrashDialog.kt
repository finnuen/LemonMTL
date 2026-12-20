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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.data.ProjectRepository
import lemon.mtl.data.TrashSort
import lemon.mtl.domain.ListSelection
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.components.DeleteSelectedDialog
import lemon.mtl.ui.components.ProjectMeta
import lemon.mtl.ui.components.ReservedHeightBox
import lemon.mtl.ui.components.RowActionMenu
import lemon.mtl.ui.components.RowMenuItem
import lemon.mtl.ui.components.RowTickAndNumber
import lemon.mtl.ui.components.SelectRangeDialog
import lemon.mtl.ui.components.SortMenu
import lemon.mtl.ui.components.Text
import lemon.mtl.ui.components.dragSelectItem
import lemon.mtl.ui.components.dragSelectSurface
import lemon.mtl.ui.components.rememberDragSelect
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The projects waiting in `Lemon MTL/Trash/Projects`, with a way back.
 *
 * Android's own recycle bin covers media through MediaStore; a project is a
 * folder of JSON, images, overlays and masks, which no public API can move to
 * that bin. The app keeps its own next to the projects instead, and this window
 * is the restore path. Its rows, ticks, drag selection, sorting and batch
 * Restore match [ArchivedDialog]; its three-dot row menu offers Restore and
 * Delete forever (asking first), and the footer can empty the bin (1.445).
 */
@Composable
internal fun TrashDialog(
    entries: List<ProjectRepository.Trashed>,
    /** App language defaults for a chapter that follows Settings. */
    defaultSource: String,
    defaultTarget: String,
    sort: TrashSort,
    onSort: (TrashSort) -> Unit,
    /** Restores the targets; the callback gets the folder paths that succeeded. */
    onRestore: (List<ProjectRepository.Trashed>, (Set<String>) -> Unit) -> Unit,
    /** Permanently deletes the targets; the callback gets the folder paths removed. */
    onForget: (List<ProjectRepository.Trashed>, (Set<String>) -> Unit) -> Unit,
    onEmpty: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val scroll = rememberScrollState()
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var selecting by remember { mutableStateOf(false) }
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf<List<ProjectRepository.Trashed>?>(null) }
    val sorted = remember(entries, sort) { sort.sorted(entries) }
    val selectedEntries = sorted.filter { it.folder.absolutePath in selected }
    LaunchedEffect(entries) {
        val paths = entries.mapTo(HashSet()) { it.folder.absolutePath }
        selected = selected intersect paths
    }
    val drag = rememberDragSelect(
        itemCount = sorted.size,
        selectedIds = selected,
        idAt = { index -> sorted.getOrNull(index)?.folder?.absolutePath },
        onSelection = { selected = it },
        scrollBy = { scroll.scrollBy(it) },
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Recycle bin", style = LemonType.heading) },
        text = {
            Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                Text(
                    "A deleted project or group waits here instead of being removed, so a mistaken " +
                        "delete can be undone.",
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
                        choices = TrashSort.entries.map { it.label },
                        enabled = hasEntries,
                        onSelect = { index -> onSort(TrashSort.entries[index]) },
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
                        "Select.",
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
                        .dragSelectSurface(drag)
                        .verticalScroll(scroll, enabled = !drag.active),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        if (sorted.isEmpty()) {
                            Text(
                                "Recycle bin is empty.",
                                style = LemonType.body,
                                color = colors.mutedForeground,
                            )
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
                                            verb = "deleted",
                                            at = entry.deletedAt,
                                            translated = entry.translated,
                                            showDate = sort == TrashSort.NEWEST_DELETED ||
                                                sort == TrashSort.OLDEST_DELETED,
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
                                        RowMenuItem(
                                            label = if (rowSelected && targets.size > 1) {
                                                val unit = if (targets.any { it.isGroup }) {
                                                    "entry" to "entries"
                                                } else {
                                                    "project" to "projects"
                                                }
                                                "Delete ${pluralize(targets.size, unit.first, unit.second)} forever"
                                            } else {
                                                "Delete forever"
                                            },
                                            destructive = true,
                                        ) {
                                            confirmForget = targets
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
        dismissButton = {
            TextButton(
                enabled = entries.isNotEmpty(),
                onClick = { confirmEmpty = true },
            ) {
                Text(
                    "Empty bin",
                    color = if (entries.isEmpty()) colors.mutedForeground else colors.destructive,
                )
            }
        },
        containerColor = colors.popover,
    )

    if (selecting) {
        SelectRangeDialog(
            title = "Select trashed projects",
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

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text("Empty bin?", style = LemonType.heading) },
            text = {
                val anyGroup = entries.any { it.isGroup }
                Text(
                    if (anyGroup) {
                        "The ${pluralize(entries.size, "entry", "entries")} in the **Recycle bin** will " +
                            "be removed from this device, along with every project and page inside. This cannot be undone."
                    } else {
                        "The ${pluralize(entries.size, "project folder")} in the **Recycle bin** will " +
                            "be removed from this device, along with the pages inside. This cannot be undone."
                    },
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    onEmpty()
                    confirmEmpty = false
                }) { Text("Empty bin", color = colors.destructive) }
            },
            confirmButton = {
                TextButton(onClick = { confirmEmpty = false }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    confirmForget?.let { targets ->
        if (targets.size == 1) {
            val entry = targets.single()
            AlertDialog(
                onDismissRequest = { confirmForget = null },
                title = { Text("Delete forever?", style = LemonType.heading) },
                text = {
                    Text(
                        if (entry.isGroup) {
                            "Deleting removes the group **${literalText(entry.name)}**, its " +
                                "${pluralize(entry.projectCount, "project")} and all their pages from this " +
                                "device. This cannot be undone."
                        } else {
                            "Deleting removes **${literalText(entry.name)}** and all of its pages from this " +
                                "device. This cannot be undone."
                        },
                        style = LemonType.body,
                    )
                },
                dismissButton = {
                    TextButton(onClick = {
                        onForget(targets) { forgotten -> selected = selected - forgotten }
                        confirmForget = null
                    }) { Text("Delete forever", color = colors.destructive) }
                },
                confirmButton = {
                    TextButton(onClick = { confirmForget = null }) { Text("Cancel") }
                },
                containerColor = colors.popover,
            )
        } else {
            val anyGroup = targets.any { it.isGroup }
            DeleteSelectedDialog(
                title = if (anyGroup) {
                    "Delete ${pluralize(targets.size, "entry", "entries")} forever?"
                } else {
                    "Delete ${pluralize(targets.size, "project", "projects")} forever?"
                },
                note = if (anyGroup) {
                    "These groups and project folders and all their pages are removed from this device. This cannot be undone."
                } else {
                    "These folders and all their pages are removed from this device. This cannot be undone."
                },
                items = targets.map { it.name },
                confirmLabel = "Delete forever",
                destructive = true,
                onConfirm = {
                    onForget(targets) { forgotten -> selected = selected - forgotten }
                    confirmForget = null
                },
                onDismiss = { confirmForget = null },
            )
        }
    }
}
