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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Stable
import lemon.mtl.ai.PipelineLog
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
import lemon.mtl.domain.selectionNoun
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
 * State of the Recycle bin window kept in `LemonApp` so a read-only project
 * preview can open over it and leave the dialog, entered group, scroll and
 * ticks in place when Back returns (1.492).
 */
@Stable
class TrashDialogState {
    var open by mutableStateOf(false)
    var openedGroupPath by mutableStateOf<String?>(null)
    var loadedGroupPath by mutableStateOf<String?>(null)
    var children by mutableStateOf<List<ProjectRepository.Trashed>>(emptyList())
    var loadingGroup by mutableStateOf(false)
    var groupError by mutableStateOf(false)
    var selected by mutableStateOf<Set<String>>(emptySet())
    var selecting by mutableStateOf(false)
    var scroll by mutableStateOf(ScrollState(0))
        private set

    /** Starts a fresh opening: root list, no ticks, top scroll. */
    fun prepareOpen() {
        open = true
        openedGroupPath = null
        loadedGroupPath = null
        children = emptyList()
        loadingGroup = false
        groupError = false
        selected = emptySet()
        selecting = false
        scroll = ScrollState(0)
    }

    /** Ticks or unticks one row; ticks persist across levels until cleared. */
    fun toggleTick(path: String) {
        selected = if (path in selected) selected - path else selected + path
    }

    /** Drops ticks the caller knows are gone (restored, deleted). */
    fun untick(paths: Set<String>) {
        selected = selected - paths
    }

    /** Replaces the ticks from the `Select…` dialog. */
    fun setTicks(paths: Set<String>) {
        selected = paths
    }

    /** Opens the window directly inside the group at [path], from a search result (1.493). */
    fun openGroup(path: String) {
        prepareOpen()
        openedGroupPath = path
        loadingGroup = true
    }

    /** Returns from an entered group to the root list; the ticks stay. */
    fun leaveGroup() {
        openedGroupPath = null
        loadedGroupPath = null
        children = emptyList()
        loadingGroup = false
        groupError = false
        selecting = false
    }

    fun close() {
        open = false
        leaveGroup()
        selected = emptySet()
    }
}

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
    state: TrashDialogState,
    entries: List<ProjectRepository.Trashed>,
    /** App language defaults for a chapter that follows Settings. */
    defaultSource: String,
    defaultTarget: String,
    sort: TrashSort,
    onSort: (TrashSort) -> Unit,
    /** Reads the projects inside a trashed group when its row is opened (1.489). */
    loadChildren: suspend (ProjectRepository.Trashed) -> List<ProjectRepository.Trashed>,
    /** Opens a project in the read-only editor without restoring it (1.490). */
    onOpen: (ProjectRepository.Trashed) -> Unit,
    /** Restores the targets; the callback gets the folder paths that succeeded. */
    onRestore: (List<ProjectRepository.Trashed>, (Set<String>) -> Unit) -> Unit,
    /** Permanently deletes the targets; the callback gets the folder paths removed. */
    onForget: (List<ProjectRepository.Trashed>, (Set<String>) -> Unit) -> Unit,
    onEmpty: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val scroll = state.scroll
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf<List<ProjectRepository.Trashed>?>(null) }
    val openedGroupPath = state.openedGroupPath
    val openedGroup = openedGroupPath?.let { path ->
        entries.firstOrNull { it.isGroup && it.folder.absolutePath == path }
    }
    LaunchedEffect(openedGroupPath) {
        val path = openedGroupPath
        val group = openedGroup
        if (path == null || group == null) return@LaunchedEffect
        if (state.loadedGroupPath == path) return@LaunchedEffect
        state.loadingGroup = true
        state.groupError = false
        try {
            state.children = loadChildren(group)
            state.loadedGroupPath = path
        } catch (error: Throwable) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            PipelineLog.line("trash group ${group.name}: could not read projects: ${error.message}")
            state.children = emptyList()
            state.groupError = true
        } finally {
            state.loadingGroup = false
        }
    }
    LaunchedEffect(entries, openedGroupPath) {
        val path = openedGroupPath ?: return@LaunchedEffect
        if (entries.none { it.isGroup && it.folder.absolutePath == path }) {
            state.leaveGroup()
        }
    }
    val sourceEntries = if (openedGroupPath == null) entries else state.children
    val sorted = remember(sourceEntries, sort) { sort.sorted(sourceEntries) }
    val selectedEntries = sorted.filter { it.folder.absolutePath in state.selected }
    // Ticks persist across entering and leaving a group - they belong to no
    // level - and are cleared only by the user, a restore/delete callback, or
    // closing the window. The row menu still acts on this visible level only.
    val drag = rememberDragSelect(
        itemCount = sorted.size,
        selectedIds = state.selected,
        idAt = { index -> sorted.getOrNull(index)?.folder?.absolutePath },
        onSelection = { state.selected = it },
        scrollBy = { scroll.scrollBy(it) },
    )

    AlertDialog(
        onDismissRequest = {
            if (openedGroupPath != null) {
                state.leaveGroup()
            } else {
                onDismiss()
            }
        },
        title = {
            Text(
                if (openedGroupPath == null) "Recycle bin" else literalText(openedGroup?.name.orEmpty()),
                style = LemonType.heading,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        },
        text = {
            Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                if (openedGroupPath == null) {
                    Text(
                        "A deleted project or group waits here instead of being removed, so a mistaken " +
                            "delete can be undone. Tap a project to open it read-only, or restore it to edit.",
                        style = LemonType.small,
                        color = colors.mutedForeground,
                        modifier = Modifier.padding(start = 14.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                } else {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "\u2190 Recycle bin",
                            style = LemonType.small,
                            color = colors.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { state.leaveGroup() }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }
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
                        "Select…",
                        style = LemonType.tiny,
                        color = if (hasEntries) colors.primary else colors.mutedForeground.copy(alpha = 0.45f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = hasEntries) { state.selecting = true }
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
                        if (state.loadingGroup) {
                            Text(
                                "Reading projects\u2026",
                                style = LemonType.body,
                                color = colors.mutedForeground,
                            )
                        } else if (state.groupError) {
                            Text(
                                "Could not read the projects in this group. Check phone storage and try again.",
                                style = LemonType.body,
                                color = colors.destructive,
                            )
                        } else {
                            if (sorted.isEmpty()) {
                                Text(
                                    if (openedGroupPath == null) "Recycle bin is empty." else "No projects in this group.",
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
                                                state.toggleTick(path)
                                            }
                                        },
                                    )
                                    ReservedHeightBox(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable(
                                                enabled = !drag.clickMuted &&
                                                    (if (entry.isGroup) openedGroupPath == null else true),
                                            ) {
                                                if (entry.isGroup) {
                                                    state.openedGroupPath = path
                                                    state.loadedGroupPath = null
                                                    state.children = emptyList()
                                                    state.loadingGroup = true
                                                    state.groupError = false
                                                    state.selecting = false
                                                } else {
                                                    onOpen(entry)
                                                }
                                            },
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
                                    val rowSelected = path in state.selected
                                    val targets = if (rowSelected) selectedEntries else listOf(entry)
                                    RowActionMenu(
                                        contentDescription = "Project actions",
                                        enabled = !drag.clickMuted,
                                        actions = listOf(
                                            RowMenuItem(
                                                label = if (rowSelected && targets.size > 1) {
                                                    val noun = selectionNoun(
                                                        targets.count { it.isGroup },
                                                        targets.count { !it.isGroup },
                                                    )
                                                    "Restore ${pluralize(targets.size, noun.first, noun.second)}"
                                                } else {
                                                    "Restore"
                                                },
                                            ) {
                                                onRestore(targets) { restored ->
                                                    state.untick(restored)
                                                    if (openedGroupPath != null) {
                                                        state.children = state.children.filterNot {
                                                            it.folder.absolutePath in restored
                                                        }
                                                    }
                                                }
                                            },
                                            RowMenuItem(
                                                label = if (rowSelected && targets.size > 1) {
                                                    val noun = selectionNoun(
                                                        targets.count { it.isGroup },
                                                        targets.count { !it.isGroup },
                                                    )
                                                    "Delete ${pluralize(targets.size, noun.first, noun.second)} forever"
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
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = colors.primary) }
        },
        dismissButton = if (openedGroupPath == null) {
            {
                TextButton(
                    enabled = entries.isNotEmpty(),
                    onClick = { confirmEmpty = true },
                ) {
                    Text(
                        if (selectedEntries.isNotEmpty()) "Delete selected" else "Empty bin",
                        color = if (entries.isEmpty()) colors.mutedForeground else colors.destructive,
                    )
                }
            }
        } else {
            null
        },
        containerColor = colors.popover,
    )

    if (state.selecting) {
        SelectRangeDialog(
            title = if (sorted.any { it.isGroup }) {
                "Select trashed projects and groups"
            } else {
                "Select trashed projects"
            },
            nouns = selectionNoun(
                selectedEntries.count { it.isGroup },
                selectedEntries.count { !it.isGroup },
            ),
            allNouns = selectionNoun(
                sorted.count { it.isGroup },
                sorted.count { !it.isGroup },
            ),
            total = sorted.size,
            selectedCount = selectedEntries.size,
            onAll = { state.setTicks(state.selected + sorted.map { it.folder.absolutePath }) },
            onNone = { state.setTicks(state.selected - sorted.map { it.folder.absolutePath }.toSet()) },
            onNoneAll = { state.setTicks(emptySet()) },
            onInvert = {
                val all = sorted.mapTo(HashSet()) { it.folder.absolutePath }
                state.setTicks(all - (state.selected intersect all))
            },
            onRange = { positions ->
                val all = sorted.map { it.folder.absolutePath }
                // Rows kept at another level are not part of this range.
                val hidden = state.selected - all.toSet()
                val before = selectedEntries.mapTo(HashSet()) { it.folder.absolutePath }
                val (next, added) = ListSelection.addRange(before, all, positions)
                state.setTicks(hidden + next)
                added
            },
            onDismiss = { state.selecting = false },
        )
    }

    if (confirmEmpty) {
        val emptyTargets = if (selectedEntries.isNotEmpty()) selectedEntries else entries
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = {
                Text(if (selectedEntries.isNotEmpty()) "Delete selected?" else "Empty bin?", style = LemonType.heading)
            },
            text = {
                val anyGroup = emptyTargets.any { it.isGroup }
                Text(
                    if (selectedEntries.isNotEmpty()) {
                        if (anyGroup) {
                            "The ${pluralize(emptyTargets.size, "selected entry", "selected entries")} will " +
                                "be removed from this device, along with every project and page inside. This cannot be undone."
                        } else {
                            "The ${pluralize(emptyTargets.size, "selected project folder", "selected project folders")} will " +
                                "be removed from this device, along with the pages inside. This cannot be undone."
                        }
                    } else if (anyGroup) {
                        "The ${pluralize(emptyTargets.size, "entry", "entries")} in the **Recycle bin** will " +
                            "be removed from this device, along with every project and page inside. This cannot be undone."
                    } else {
                        "The ${pluralize(emptyTargets.size, "project folder")} in the **Recycle bin** will " +
                            "be removed from this device, along with the pages inside. This cannot be undone."
                    },
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmEmpty = false
                    if (selectedEntries.isNotEmpty()) {
                        onForget(emptyTargets) { forgotten ->
                            state.untick(forgotten)
                            if (openedGroupPath != null) {
                                state.children = state.children.filterNot {
                                    it.folder.absolutePath in forgotten
                                }
                            }
                        }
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
                        onForget(targets) { forgotten ->
                            state.untick(forgotten)
                            if (openedGroupPath != null) {
                                state.children = state.children.filterNot {
                                    it.folder.absolutePath in forgotten
                                }
                            }
                        }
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
            val noun = selectionNoun(targets.count { it.isGroup }, targets.count { !it.isGroup })
            DeleteSelectedDialog(
                title = "Delete ${pluralize(targets.size, noun.first, noun.second)} forever?",
                note = if (anyGroup) {
                    "These groups and project folders and all their pages are removed from this device. This cannot be undone."
                } else {
                    "These folders and all their pages are removed from this device. This cannot be undone."
                },
                items = targets.map { it.name },
                confirmLabel = "Delete forever",
                destructive = true,
                onConfirm = {
                    onForget(targets) { forgotten ->
                        state.untick(forgotten)
                        if (openedGroupPath != null) {
                            state.children = state.children.filterNot {
                                it.folder.absolutePath in forgotten
                            }
                        }
                    }
                    confirmForget = null
                },
                onDismiss = { confirmForget = null },
            )
        }
    }
}
