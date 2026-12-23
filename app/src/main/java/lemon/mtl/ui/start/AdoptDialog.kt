package lemon.mtl.ui.start

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.TextButton
import lemon.mtl.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lemon.mtl.data.AdoptSort
import lemon.mtl.data.ProjectRepository
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.components.AlertDialog
import lemon.mtl.ui.components.DialogContentMaxHeight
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip

/**
 * The Adopt window (1.512): the folders sitting in `Projects/` that are not
 * projects yet, with the images they hold. Importing one turns it into a
 * project in place - or, when it holds subfolders of images, into a group with
 * one project per subfolder - so a chapter copied in with a file manager
 * reaches the list without being copied again.
 */
@Stable
class AdoptDialogState {
    var open by mutableStateOf(false)
    var selected by mutableStateOf<Set<String>>(emptySet())
    var selecting by mutableStateOf(false)
    var scroll by mutableStateOf(androidx.compose.foundation.ScrollState(0))
        private set

    fun prepareOpen() {
        open = true
        selected = emptySet()
        selecting = false
        scroll = androidx.compose.foundation.ScrollState(0)
    }

    fun close() {
        open = false
        selected = emptySet()
        selecting = false
    }
}

/**
 * Lists [entries] (the strays) with a tick each: the row's three-dot menu
 * imports every ticked folder when that row is ticked, or its own folder
 * alone, and `Import all` does the whole list.
 */
@Composable
fun AdoptDialog(
    state: AdoptDialogState,
    entries: List<ProjectRepository.Adoptable>,
    sort: AdoptSort,
    onSort: (AdoptSort) -> Unit,
    onAdopt: (List<ProjectRepository.Adoptable>) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!state.open) return
    val colors = LocalLemon.current
    val sorted = sort.sorted(entries)
    val selectedEntries = sorted.filter { it.folder.absolutePath in state.selected }
    val drag = rememberDragSelect(
        itemCount = sorted.size,
        selectedIds = state.selected,
        idAt = { index -> sorted.getOrNull(index)?.folder?.absolutePath },
        onSelection = { state.selected = it },
        scrollBy = { state.scroll.scrollBy(it) },
    )

    fun adopt(targets: List<ProjectRepository.Adoptable>) {
        if (targets.isEmpty()) return
        state.selected = state.selected - targets.map { it.folder.absolutePath }.toSet()
        onAdopt(targets)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Adopt", style = LemonType.heading) },
        text = {
            Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                Text(
                    "Folders with images in **Lemon MTL/Projects**. Select and import them to add " +
                        "them to the project list.",
                    style = LemonType.body,
                    color = colors.foreground,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SortMenu(
                        currentLabel = sort.label,
                        choices = AdoptSort.entries.map { it.label },
                        enabled = sorted.isNotEmpty(),
                        onSelect = { index -> onSort(AdoptSort.entries[index]) },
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
                        color = if (sorted.isEmpty()) {
                            colors.mutedForeground.copy(alpha = 0.45f)
                        } else {
                            colors.primary
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = sorted.isNotEmpty()) { state.selecting = true }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .scrollIndicator(state.scroll)
                        .padding(start = 14.dp)
                        .dragSelectSurface(drag)
                        .verticalScroll(state.scroll, enabled = !drag.active),
                ) {
                    if (sorted.isEmpty()) {
                        Text(
                            "Nothing to adopt. A folder copied into **Lemon MTL/Projects** appears here.",
                            style = LemonType.body,
                            color = colors.mutedForeground,
                        )
                    }
                    sorted.forEachIndexed { index, entry ->
                        val path = entry.folder.absolutePath
                        val ticked = path in state.selected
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
                                        state.selected = if (ticked) {
                                            state.selected - path
                                        } else {
                                            state.selected + path
                                        }
                                    }
                                },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    entry.name,
                                    style = LemonType.body,
                                    color = colors.foreground,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.MiddleEllipsis,
                                )
                                Text(
                                    buildList {
                                        if (entry.pages > 0) add(pluralize(entry.pages, "page"))
                                        if (entry.children.isNotEmpty()) {
                                            add(pluralize(entry.children.size, "project"))
                                        }
                                        entry.group?.let { add("in $it") }
                                    }.joinToString(" · "),
                                    style = LemonType.tiny,
                                    color = colors.mutedForeground,
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            val targets = if (ticked) selectedEntries else listOf(entry)
                            RowActionMenu(
                                contentDescription = "Folder actions",
                                enabled = !drag.clickMuted,
                                actions = listOf(
                                    RowMenuItem(
                                        label = if (ticked && targets.size > 1) {
                                            "Import ${pluralize(targets.size, "folder")}"
                                        } else {
                                            "Import"
                                        },
                                    ) { adopt(targets) },
                                ),
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    adopt(sorted)
                    onDismiss()
                },
                enabled = sorted.isNotEmpty(),
            ) {
                Text(
                    "Import all",
                    color = if (sorted.isEmpty()) colors.mutedForeground else colors.primary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = colors.primary) }
        },
        containerColor = colors.popover,
    )

    if (state.selecting) {
        SelectRangeDialog(
            title = "Select folders",
            nouns = "folder" to "folders",
            total = sorted.size,
            selectedCount = selectedEntries.size,
            onAll = { state.selected = sorted.mapTo(HashSet()) { it.folder.absolutePath } },
            onNone = { state.selected = emptySet() },
            onInvert = {
                val all = sorted.mapTo(HashSet()) { it.folder.absolutePath }
                state.selected = all - (state.selected intersect all)
            },
            onRange = { positions ->
                val before = selectedEntries.mapTo(HashSet()) { it.folder.absolutePath }
                val (next, added) = lemon.mtl.domain.ListSelection.addRange(
                    before,
                    sorted.map { it.folder.absolutePath },
                    positions,
                )
                state.selected = next
                added
            },
            onDismiss = { state.selecting = false },
        )
    }
}
