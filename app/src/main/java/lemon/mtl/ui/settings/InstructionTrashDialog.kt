package lemon.mtl.ui.settings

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
import lemon.mtl.data.InstructionTrashSort
import lemon.mtl.data.ProjectRepository
import lemon.mtl.domain.ListSelection
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.components.DeleteSelectedDialog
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The instructions profiles waiting in `Lemon MTL/Trash/Instructions`, with a
 * way back.
 *
 * It is opened from the profiles window, so it sits on top of that window. It
 * matches [TrashDialog] and [ArchivedDialog]: sorted, numbered and ticked rows
 * with drag selection and batch Restore; its three-dot row menus delete forever
 * after confirmation, and its footer reads Empty bin with no ticks or Delete
 * selected with ticks (permanently deleting only those) and touches only
 * guidance files (1.445, 1.540).
 */
@Composable
internal fun InstructionTrashDialog(
    entries: List<ProjectRepository.TrashedInstruction>,
    sort: InstructionTrashSort,
    onSort: (InstructionTrashSort) -> Unit,
    /** Restores the targets; the callback gets the file paths restored. */
    onRestore: (List<ProjectRepository.TrashedInstruction>, (Set<String>) -> Unit) -> Unit,
    /** Permanently deletes the targets; the callback gets the file paths removed. */
    onForget: (List<ProjectRepository.TrashedInstruction>, (Set<String>) -> Unit) -> Unit,
    onEmpty: () -> Unit,
    onRefresh: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val scroll = rememberScrollState()
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var selecting by remember { mutableStateOf(false) }
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmForget by remember {
        mutableStateOf<List<ProjectRepository.TrashedInstruction>?>(null)
    }
    // The list may be stale-empty when the window opens; read the folder once
    // so the footer buttons act on real entries (1.545).
    LaunchedEffect(Unit) { onRefresh() }
    val date = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    val sorted = remember(entries, sort) { sort.sorted(entries) }
    val selectedEntries = sorted.filter { it.file.absolutePath in selected }
    LaunchedEffect(entries) {
        val paths = entries.mapTo(HashSet()) { it.file.absolutePath }
        selected = selected intersect paths
    }
    val drag = rememberDragSelect(
        itemCount = sorted.size,
        selectedIds = selected,
        idAt = { index -> sorted.getOrNull(index)?.file?.absolutePath },
        onSelection = { selected = it },
        scrollBy = { scroll.scrollBy(it) },
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Recycle bin", style = LemonType.heading) },
        text = {
            Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                Text(
                    "Deleted instruction profiles wait here so a wrong delete can be undone.",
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
                        choices = InstructionTrashSort.entries.map { it.label },
                        enabled = hasEntries,
                        onSelect = { index -> onSort(InstructionTrashSort.entries[index]) },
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
                                "The recycle bin is empty.",
                                style = LemonType.body,
                                color = colors.mutedForeground,
                            )
                        }
                        sorted.forEachIndexed { index, entry ->
                            val path = entry.file.absolutePath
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
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        literalText(entry.name),
                                        style = LemonType.body,
                                        color = colors.foreground,
                                        maxLines = 1,
                                        overflow = TextOverflow.MiddleEllipsis,
                                    )
                                    Text(
                                        "Deleted ${date.format(Date(entry.deletedAt))} \u00B7 " +
                                            pluralize(entry.words, "word"),
                                        style = LemonType.tiny,
                                        color = colors.mutedForeground,
                                    )
                                }
                                val rowSelected = path in selected
                                val targets = if (rowSelected) selectedEntries else listOf(entry)
                                RowActionMenu(
                                    contentDescription = "Profile actions",
                                    enabled = !drag.clickMuted,
                                    actions = listOf(
                                        RowMenuItem(
                                            label = if (rowSelected && targets.size > 1) {
                                                "Restore ${pluralize(targets.size, "profile", "profiles")}"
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
                                                "Delete ${pluralize(targets.size, "profile", "profiles")} forever"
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
                    if (selectedEntries.isNotEmpty()) "Delete selected" else "Empty bin",
                    color = if (entries.isEmpty()) colors.mutedForeground else colors.destructive,
                )
            }
        },
        containerColor = colors.popover,
    )

    if (selecting) {
        SelectRangeDialog(
            title = "Select trashed profiles",
            nouns = "profile" to "profiles",
            total = sorted.size,
            selectedCount = selectedEntries.size,
            onAll = { selected = sorted.mapTo(HashSet()) { it.file.absolutePath } },
            onNone = { selected = emptySet() },
            onInvert = {
                val all = sorted.mapTo(HashSet()) { it.file.absolutePath }
                selected = all - (selected intersect all)
            },
            onRange = { positions ->
                val before = selectedEntries.mapTo(HashSet()) { it.file.absolutePath }
                val (next, added) = ListSelection.addRange(
                    before,
                    sorted.map { it.file.absolutePath },
                    positions,
                )
                selected = next
                added
            },
            onDismiss = { selecting = false },
        )
    }

    if (confirmEmpty) {
        val emptyTargets = if (selectedEntries.isNotEmpty()) selectedEntries else entries
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = {
                Text(
                    if (selectedEntries.isNotEmpty()) "Delete selected?" else "Empty bin?",
                    style = LemonType.heading,
                )
            },
            text = {
                Text(
                    if (selectedEntries.isNotEmpty()) {
                        "${pluralize(emptyTargets.size, "selected guidance file")} will be " +
                            "permanently deleted from this device. This cannot be undone."
                    } else {
                        "${pluralize(emptyTargets.size, "guidance file")} in the **Recycle bin** will be " +
                            "permanently deleted from this device. This cannot be undone."
                    },
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmEmpty = false
                    if (selectedEntries.isNotEmpty()) {
                        onForget(emptyTargets) { forgotten -> selected = selected - forgotten }
                    } else {
                        onEmpty()
                    }
                }) {
                    Text(
                        if (selectedEntries.isNotEmpty()) "Delete selected" else "Empty bin",
                        color = colors.destructive,
                    )
                }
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
                        "**${literalText(entry.name)}** will be permanently deleted from this device. This cannot be undone.",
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
            DeleteSelectedDialog(
                title = "Delete ${pluralize(targets.size, "profile", "profiles")} forever?",
                note = "These guidance files are permanently deleted from this device. This cannot be undone.",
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
