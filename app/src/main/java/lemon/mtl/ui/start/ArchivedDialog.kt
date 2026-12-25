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
import lemon.mtl.ui.components.Text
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
import lemon.mtl.data.ArchiveSort
import lemon.mtl.data.ProjectRepository
import lemon.mtl.domain.ListSelection
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.domain.selectionNoun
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
 * State of the Archived window kept in `LemonApp` so a read-only project
 * preview can open over it and leave the dialog, entered group, scroll and
 * ticks in place when Back returns (1.492).
 */
@Stable
class ArchivedDialogState {
    var open by mutableStateOf(false)
    var openedGroupPath by mutableStateOf<String?>(null)
    var loadedGroupPath by mutableStateOf<String?>(null)
    var children by mutableStateOf<List<ProjectRepository.Archived>>(emptyList())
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
    state: ArchivedDialogState,
    entries: List<ProjectRepository.Archived>,
    /** App language defaults for a chapter that follows Settings. */
    defaultSource: String,
    defaultTarget: String,
    sort: ArchiveSort,
    onSort: (ArchiveSort) -> Unit,
    /** Reads the projects inside an archived group when its row is opened (1.489). */
    loadChildren: suspend (ProjectRepository.Archived) -> List<ProjectRepository.Archived>,
    /** Opens a project in the read-only editor without restoring it (1.490). */
    onOpen: (ProjectRepository.Archived) -> Unit,
    /** Restores the targets; the callback gets the folder paths that succeeded (1.389). */
    onRestore: (List<ProjectRepository.Archived>, (Set<String>) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val scroll = state.scroll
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
            PipelineLog.line("archived group ${group.name}: could not read projects: ${error.message}")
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
    var confirmRestoreAll by remember { mutableStateOf(false) }
    // Ticks persist across entering and leaving a group - they belong to no
    // level - and are cleared only by the user, a restore/delete callback, or
    // closing the window. The row menu still acts on this visible level only.
    // Long-press a row and slide: the same selection gesture as the project,
    // page and layer lists (1.370).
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
                if (openedGroupPath == null) "Archived" else literalText(openedGroup?.name.orEmpty()),
                style = LemonType.heading,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        },
        text = {
            // The explanation stays; only the archived projects scroll (1.247).
            Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                if (openedGroupPath == null) {
                    Text(
                        "Finished projects and groups are hidden from the project list. " +
                            "Tap a project to open it read-only, or restore it to keep working on it.",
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
                            "\u2190 Archived",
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
                        // The surface is the visible list, not the tall content
                        // inside it, so the edge zones are at the top and bottom
                        // of what the finger can see and a drag near an edge
                        // scrolls the list (1.371).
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
                                    if (openedGroupPath == null) "Nothing archived." else "No projects in this group.",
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
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = entries.isNotEmpty(),
                onClick = { confirmRestoreAll = true },
            ) {
                Text(
                    if (selectedEntries.isNotEmpty()) "Restore selected" else "Restore all",
                    color = if (entries.isNotEmpty()) colors.primary else colors.mutedForeground,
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
            title = if (sorted.any { it.isGroup }) {
                "Select archived projects and groups"
            } else {
                "Select archived projects"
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

    if (confirmRestoreAll) {
        // Every entry of the archive, not the level on screen: a group brings
        // its contents back with it anyway (1.525).
        val restoreTargets = if (selectedEntries.isNotEmpty()) selectedEntries else entries
        val groups = restoreTargets.count { it.isGroup }
        val noun = selectionNoun(groups, restoreTargets.size - groups)
        AlertDialog(
            onDismissRequest = { confirmRestoreAll = false },
            title = {
                Text(
                    if (selectedEntries.isNotEmpty()) "Restore selected?" else "Restore all?",
                    style = LemonType.heading,
                )
            },
            text = {
                Text(
                    "Restore ${pluralize(restoreTargets.size, noun.first, noun.second)} from **Archived**? " +
                        "A group comes back with everything inside it.",
                    style = LemonType.body,
                    color = colors.foreground,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmRestoreAll = false
                    onRestore(restoreTargets) { restored -> state.selected = state.selected - restored }
                }) { Text("Restore", color = colors.primary) }
            },
            confirmButton = {
                TextButton(onClick = { confirmRestoreAll = false }) {
                    Text("Cancel", color = colors.primary)
                }
            },
            containerColor = colors.popover,
        )
    }
}
