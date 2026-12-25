package lemon.mtl.ui.start

import androidx.compose.foundation.ScrollState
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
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
import lemon.mtl.ui.components.Text
import lemon.mtl.ui.components.dragSelectItem
import lemon.mtl.ui.components.dragSelectSurface
import lemon.mtl.ui.components.rememberDragSelect
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import java.io.File

/**
 * The Adopt window (1.512): the folders sitting in `Projects/` that are not
 * projects yet, with the images they hold. Adopting one turns it into a
 * project in place - or, when it holds subfolders of images, into a group with
 * one project per subfolder - so a chapter copied in with a file manager
 * reaches the list without being copied again.
 *
 * A container can be entered (1.525) to adopt one of its folders as a root
 * project; a folder holding `pages/` is a damaged project, offered for recovery
 * instead (root-level, inside a group, or inside an entered container, 1.551).
 * Recovering from an entered container moves the folder out to the root
 * (1.552).
 */
@Stable
class AdoptDialogState {
    var open by mutableStateOf(false)
    /** A container being browsed; null at the root list. */
    var openedGroupPath by mutableStateOf<String?>(null)
    /** What the entered container holds, loaded by the caller. */
    var children by mutableStateOf<List<ProjectRepository.Adoptable>>(emptyList())
    var selected by mutableStateOf<Set<String>>(emptySet())
    var selecting by mutableStateOf(false)
    var scroll by mutableStateOf(ScrollState(0))
        private set

    fun prepareOpen() {
        open = true
        openedGroupPath = null
        children = emptyList()
        selected = emptySet()
        selecting = false
        scroll = ScrollState(0)
    }

    fun enter(path: String) {
        openedGroupPath = path
        children = emptyList()
        selected = emptySet()
        selecting = false
        scroll = ScrollState(0)
    }

    fun leave() {
        openedGroupPath = null
        children = emptyList()
        selected = emptySet()
        selecting = false
        scroll = ScrollState(0)
    }

    fun close() {
        open = false
        leave()
    }
}

/**
 * Lists [entries] (the strays) with a tick each: the row's three-dot menu adopts
 * every ticked folder when that row is ticked, or its own folder alone; the
 * footer does the ticked entries after a confirmation, or the whole visible
 * list (`Adopt all`) when nothing is ticked (1.540).
 */
@Composable
fun AdoptDialog(
    state: AdoptDialogState,
    entries: List<ProjectRepository.Adoptable>,
    sort: AdoptSort,
    onSort: (AdoptSort) -> Unit,
    onAdopt: (List<ProjectRepository.Adoptable>) -> Unit,
    onAdoptToRoot: (List<ProjectRepository.Adoptable>) -> Unit,
    onRecover: (List<ProjectRepository.Adoptable>) -> Unit,
    onEnterGroup: (File) -> Unit,
    onLeaveGroup: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!state.open) return
    val colors = LocalLemon.current
    val inside = state.openedGroupPath
    val source = if (inside == null) entries else state.children
    val sorted = sort.sorted(source)
    val selectedEntries = sorted.filter { it.folder.absolutePath in state.selected }
    var confirmAll by remember { mutableStateOf(false) }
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
        if (inside == null) onAdopt(targets) else onAdoptToRoot(targets)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (inside == null) "Adopt" else File(inside).name, style = LemonType.heading) },
        text = {
            Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                if (inside == null) {
                    Text(
                        "Folders with images in **Lemon MTL/Projects**. Select and adopt them to add " +
                            "them to the project list.",
                        style = LemonType.body,
                        color = colors.foreground,
                    )
                } else {
                    Text(
                        "Adopt a folder to move it out to the project list. The container is left as it is.",
                        style = LemonType.small,
                        color = colors.mutedForeground,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "\u2190 Adopt",
                        style = LemonType.tiny,
                        color = colors.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onLeaveGroup() }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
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
                            if (inside == null) {
                                "Nothing to adopt. A folder copied into **Lemon MTL/Projects** appears here."
                            } else {
                                "Nothing to adopt in this folder."
                            },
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
                                    overflow = TextOverflow.MiddleEllipsis,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable(
                                            enabled = entry.isGroup && inside == null &&
                                                !drag.clickMuted,
                                        ) { onEnterGroup(entry.folder) },
                                )
                                Text(
                                    buildList {
                                        if (entry.damaged) {
                                            add("scene missing")
                                        } else if (entry.children.isNotEmpty()) {
                                            add(pluralize(entry.children.size, "project"))
                                        }
                                        if (entry.pages > 0) add(pluralize(entry.pages, "page"))
                                        entry.group?.let { add("in $it") }
                                    }.joinToString(" · "),
                                    style = LemonType.tiny,
                                    color = if (entry.damaged) colors.destructive else colors.mutedForeground,
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            val targets = if (ticked) selectedEntries else listOf(entry)
                            RowActionMenu(
                                contentDescription = "Folder actions",
                                enabled = !drag.clickMuted,
                                actions = if (entry.damaged) {
                                    listOf(
                                        RowMenuItem(
                                            label = if (ticked && targets.size > 1) {
                                                "Recover ${targets.size}"
                                            } else {
                                                "Recover"
                                            },
                                        ) {
                                            // Inside an entered container recovery
                                            // must move the folder out to the root
                                            // (1.552), which is what onAdoptToRoot
                                            // does for a damaged entry too.
                                            if (inside == null) onRecover(targets) else adopt(targets)
                                        },
                                    )
                                } else {
                                    listOf(
                                        RowMenuItem(
                                            label = if (ticked && targets.size > 1) {
                                                "Adopt ${targets.size}"
                                            } else {
                                                "Adopt"
                                            },
                                        ) { adopt(targets) },
                                    )
                                },
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = { confirmAll = true },
                enabled = sorted.isNotEmpty(),
            ) {
                val selectedAllDamaged = selectedEntries.isNotEmpty() && selectedEntries.all { it.damaged }
                val allDamaged = sorted.isNotEmpty() && sorted.all { it.damaged }
                val label = when {
                    selectedEntries.isNotEmpty() -> if (selectedAllDamaged) "Recover selected" else "Adopt selected"
                    allDamaged -> "Recover all"
                    else -> "Adopt all"
                }
                Text(
                    label,
                    color = if (sorted.isEmpty()) colors.mutedForeground else colors.primary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = colors.primary) }
        },
        containerColor = colors.popover,
    )

    if (confirmAll) {
        val confirmTargets = if (selectedEntries.isNotEmpty()) selectedEntries else sorted
        val damaged = confirmTargets.count { it.damaged }
        val adoptCount = confirmTargets.size - damaged
        val allDamaged = confirmTargets.isNotEmpty() && damaged == confirmTargets.size
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            title = {
                Text(
                    when {
                        selectedEntries.isNotEmpty() && allDamaged -> "Recover selected?"
                        selectedEntries.isNotEmpty() -> "Adopt selected?"
                        allDamaged -> "Recover all?"
                        else -> "Adopt all?"
                    },
                    style = LemonType.heading,
                )
            },
            text = {
                Text(
                    buildList {
                        if (adoptCount > 0) add("Adopt ${pluralize(adoptCount, "folder")}")
                        if (damaged > 0) add("recover ${pluralize(damaged, "damaged project")}")
                    }.joinToString(" and ").replaceFirstChar { it.uppercase() } + "?",
                    style = LemonType.body,
                    color = colors.foreground,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmAll = false
                    adopt(confirmTargets)
                }) { Text(if (allDamaged) "Recover" else "Adopt", color = colors.primary) }
            },
            confirmButton = {
                TextButton(onClick = { confirmAll = false }) { Text("Cancel", color = colors.primary) }
            },
            containerColor = colors.popover,
        )
    }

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
