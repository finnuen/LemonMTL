package lemon.mtl.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import lemon.mtl.ui.components.AlertDialog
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.data.InstructionTrashSort
import lemon.mtl.data.ProjectRepository
import lemon.mtl.domain.ListSelection
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.model.InstructionSort
import lemon.mtl.ui.components.DeleteSelectedDialog
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.OutlineButton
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
 * The instructions profiles: switch, rename, delete.
 *
 * One window, used by both places the guidance is edited - Settings → Translation
 * and the run sheet - so a profile made in one appears in the other. Each profile
 * is a file in `Lemon MTL/Instructions/`, which is why renaming and deleting are
 * offered here rather than in a text editor alone.
 *
 * **A row's delete button acts on the ticks only when that row itself is
 * ticked** (1.435): a ticked row deletes the ticked profiles (asking first when
 * several), while an unticked row deletes its own profile alone. The tick is there
 * because an imported chapter files its guidance as a profile of its own
 * (1.189), so a run of imports leaves a list worth cleaning in one go.
 */
@Composable
internal fun InstructionProfilesDialog(
    profiles: List<String>,
    /** False until the folder has been read once (1.376). */
    profilesLoaded: Boolean = true,
    active: String,
    /**
     * The window's heading. The chapter's card opens it once per slot, so the
     * heading says which slot the picked profile fills (1.329); Settings keeps
     * the list's own name.
     */
    title: String = "Instructions profiles",
    /** Words in each profile, by name; the row shows the count under it (1.247). */
    wordCounts: Map<String, Int> = emptyMap(),
    /** Creation time of each profile, by name; orders newest/oldest created (1.414). */
    created: Map<String, Long> = emptyMap(),
    /** How the list is ordered: name, word count or creation time (1.370, 1.414). */
    sort: InstructionSort = InstructionSort.NAME_ASC,
    onSort: (InstructionSort) -> Unit = {},
    onSelect: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (Set<String>) -> Unit,
    /**
     * Creates a blank profile with the name the window asked for (1.334). The
     * host equips it in the slot whose button opened this window.
     */
    onNew: (String) -> Unit,
    /** The name the new-profile dialog opens with: the project's, or `untitled N`. */
    newProfileName: String,
    /**
     * The chapter's guidance lives in its scene, not in a profile file. Picking
     * another profile would drop it, so the window asks first (1.330; the copy
     * that used to be offered was removed when two profiles made it redundant).
     */
    ownGuidance: Boolean = false,
    /** Deleted profiles in `Trash/Instructions`, and their actions (1.222). */
    trash: List<ProjectRepository.TrashedInstruction> = emptyList(),
    trashSort: InstructionTrashSort = InstructionTrashSort.NEWEST_DELETED,
    onSortTrash: (InstructionTrashSort) -> Unit = {},
    onRefreshTrash: () -> Unit = {},
    onRestoreTrash: (List<ProjectRepository.TrashedInstruction>, (Set<String>) -> Unit) -> Unit =
        { _, _ -> },
    onForgetTrash: (List<ProjectRepository.TrashedInstruction>, (Set<String>) -> Unit) -> Unit =
        { _, _ -> },
    onEmptyTrash: () -> Unit = {},
    /** Guidance files the first-grant copy could not move (1.230). */
    pendingImports: List<String> = emptyList(),
    importsDismissed: Boolean = false,
    onRetryImports: () -> Unit = {},
    onDismissImports: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val scroll = rememberScrollState()
    var renaming by remember { mutableStateOf<String?>(null) }
    var nameDraft by remember { mutableStateOf("") }
    // The new-profile dialog and the name it will create (1.334).
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    // The profile the chapter asked for while its own text was in the way; the
    // guard names the loss and the switch follows (1.330).
    var guardPick by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    // Raw ticks from gestures; `ticked` below drops names that are no longer on
    // disk (a rename or an external delete) so the count and actions never act
    // on a stale name (1.388).
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirming by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showTrash by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var searchInput by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    val sorted = remember(profiles, wordCounts, created, sort) { sort.sorted(profiles, wordCounts, created) }
    val visible = remember(sorted, searchQuery) {
        if (searchQuery.isBlank()) {
            sorted
        } else {
            sorted.filter { it.contains(searchQuery, ignoreCase = true) }
        }
    }
    val ticked = remember(selected, visible) { ListSelection.existing(selected, visible) }
    // Drop stale raw ticks when a rename, filter or external delete changes
    // the visible list, so hidden rows cannot be acted on (1.400).
    LaunchedEffect(profiles) {
        selected = ListSelection.existing(selected, profiles)
    }
    LaunchedEffect(visible) {
        selected = ListSelection.existing(selected, visible)
    }
    val drag = rememberDragSelect(
        itemCount = visible.size,
        selectedIds = ticked,
        idAt = { index -> visible.getOrNull(index) },
        onSelection = { selected = it },
        scrollBy = { scroll.scrollBy(it) },
    )
    // The bin's button is dimmed while it is empty, so the list must be read
    // when the window opens, not only when the bin is opened (1.225).
    LaunchedEffect(Unit) { onRefreshTrash() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = LemonType.heading) },
        text = {
            // The buttons and the description stay; only the profiles scroll
            // under them (1.247).
            Column(Modifier.heightIn(max = 360.dp)) {
                Column(Modifier.padding(start = 14.dp)) {
                    LemonTextField(
                        value = searchInput,
                        onValueChange = { searchInput = it },
                        placeholder = "Profile name or search",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlineButton("+ New profile", Modifier.weight(1f)) {
                            val typed = searchInput.trim()
                            if (typed.isNotEmpty()) {
                                onNew(typed)
                                searchInput = ""
                                searchQuery = ""
                                onDismiss()
                            } else {
                                newName = newProfileName
                                creating = true
                            }
                        }
                        OutlineButton("Search", Modifier.weight(1f)) {
                            searchQuery = searchInput.trim()
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "A profile is guidance sent with a translation request. Each profile " +
                            "is a file in **Lemon MTL/Instructions/**.",
                        style = LemonType.small,
                        color = colors.mutedForeground,
                    )
                    Spacer(Modifier.height(10.dp))
                    if (pendingImports.isNotEmpty() && !importsDismissed) {
                        // A guidance file the first-grant copy could not move out of
                        // private storage: named, retried, never silently dropped.
                        Text(
                            "Could not copy ${pluralize(pendingImports.size, "guidance file")} " +
                                "from private storage: ${pendingImports.joinToString(", ") { literalText(it) }}",
                            style = LemonType.small,
                            color = colors.destructive,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onRetryImports) {
                                Text("Retry", color = colors.primary)
                            }
                            TextButton(onClick = onDismissImports) {
                                Text("Dismiss", color = colors.mutedForeground)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sort", style = LemonType.tiny, color = colors.mutedForeground)
                        Spacer(Modifier.width(6.dp))
                        val hasProfiles = profiles.isNotEmpty()
                        SortMenu(
                            currentLabel = sort.label,
                            choices = InstructionSort.entries.map { it.label },
                            enabled = hasProfiles,
                            onSelect = { index -> onSort(InstructionSort.entries[index]) },
                        )
                        Spacer(Modifier.weight(1f))
                        if (ticked.isNotEmpty()) {
                            Text(
                                "${ticked.size} selected",
                                style = LemonType.tiny,
                                color = colors.mutedForeground,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            "Select…",
                            style = LemonType.tiny,
                            color = if (hasProfiles) colors.primary else colors.mutedForeground.copy(alpha = 0.45f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = hasProfiles) { selecting = true }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .scrollIndicator(scroll)
                        .padding(start = 14.dp)
                        // The surface is the visible list, not the tall content
                        // inside it, so edge auto-scroll works while dragging
                        // (1.388, matching Archived).
                        .dragSelectSurface(drag)
                        .verticalScroll(scroll, enabled = !drag.active),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        if (visible.isEmpty()) {
                            Text(
                                when {
                                    !profilesLoaded -> "Reading profiles…"
                                    sorted.isEmpty() -> "No profiles yet."
                                    else -> "No matching profiles."
                                },
                                style = LemonType.body,
                                color = colors.mutedForeground,
                            )
                        }
                        visible.forEachIndexed { index, name ->
                            val current = name == active
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .dragSelectItem(drag, index)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (current) colors.accent.copy(alpha = 0.18f) else Color.Transparent,
                                    )
                                    .clickable {
                                        if (drag.clickMuted) return@clickable
                                        // A chapter carrying its own text would lose it
                                        // in the switch, so say so before it happens
                                        // (1.330; the copy option was removed).
                                        if (ownGuidance) {
                                            guardPick = name
                                        } else {
                                            onSelect(name)
                                            onDismiss()
                                        }
                                    }
                                    .padding(start = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RowTickAndNumber(
                                    position = index + 1,
                                    selected = name in ticked,
                                    contentDescription = if (name in ticked) {
                                        "Deselect profile"
                                    } else {
                                        "Select profile"
                                    },
                                    onToggle = {
                                        if (!drag.clickMuted) {
                                            selected = if (name in ticked) selected - name else selected + name
                                        }
                                    },
                                )
                                // A profile name is a file name and can be long; the end
                                // of it is what tells two of them apart, so the middle
                                // goes first, as in the project list (1.190).
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        literalText(name),
                                        style = LemonType.body,
                                        color = if (current) colors.primary else colors.foreground,
                                        maxLines = 1,
                                        overflow = TextOverflow.MiddleEllipsis,
                                    )
                                    val words = wordCounts[name]
                                    if (words != null) {
                                        Text(
                                            pluralize(words, "word"),
                                            style = LemonType.tiny,
                                            color = colors.mutedForeground,
                                        )
                                    }
                                }
                                GhostIconButton(Icons.Filled.Edit, "Rename profile", size = 32) {
                                    if (drag.clickMuted) return@GhostIconButton
                                    nameDraft = name
                                    renaming = name
                                }
                                val rowSelected = name in ticked
                                val deleteTargets = if (rowSelected) ticked else setOf(name)
                                GhostIconButton(
                                    Icons.Filled.Delete,
                                    if (deleteTargets.size > 1) "Delete ${deleteTargets.size} selected profiles" else "Delete profile",
                                    size = 32,
                                    enabled = profiles.isNotEmpty(),
                                ) {
                                    if (drag.clickMuted) return@GhostIconButton
                                    // A ticked row acts on the ticks; an
                                    // unticked row deletes its own profile.
                                    if (rowSelected && deleteTargets.size > 1) {
                                        confirming = deleteTargets
                                    } else {
                                        deleting = name
                                    }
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
        dismissButton = {
            TextButton(
                enabled = trash.isNotEmpty(),
                onClick = {
                    onRefreshTrash()
                    showTrash = true
                },
            ) {
                Text(
                    "Recycle bin\u2026",
                    color = if (trash.isEmpty()) colors.mutedForeground else colors.primary,
                )
            }
        },
        containerColor = colors.popover,
    )

    if (selecting) {
        val all = visible.toSet()
        SelectRangeDialog(
            title = "Select profiles",
            unit = "profile",
            total = visible.size,
            selectedCount = visible.count { it in ticked },
            onAll = { selected = all },
            onNone = { selected = emptySet() },
            onInvert = { selected = all - (ticked intersect all) },
            onRange = { positions ->
                val (next, added) = ListSelection.addRange(ticked, visible, positions)
                selected = next
                added
            },
            onDismiss = { selecting = false },
        )
    }

    if (showTrash) {
        InstructionTrashDialog(
            entries = trash,
            sort = trashSort,
            onSort = onSortTrash,
            onRestore = onRestoreTrash,
            onForget = onForgetTrash,
            onEmpty = onEmptyTrash,
            onDismiss = { showTrash = false },
        )
    }

    renaming?.let { from ->
        // Focused on open, like the project rename: the dialog's window is not
        // focus-ready in the first composition, so one frame's wait is what
        // makes the field take the keyboard - and the rename is one tap instead
        // of two.
        val nameFocus = remember(from) { FocusRequester() }
        LaunchedEffect(from) {
            kotlinx.coroutines.delay(150)
            nameFocus.requestFocus()
        }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename profile", style = LemonType.heading) },
            text = {
                LemonTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    placeholder = "Profile name",
                    modifier = Modifier.fillMaxWidth(),
                    focusRequester = nameFocus,
                    selectAll = true,
                )
            },
            dismissButton = {
                TextButton(
                    enabled = nameDraft.isNotBlank() && nameDraft.trim() != from,
                    onClick = {
                        onRename(from, nameDraft)
                        renaming = null
                    },
                ) { Text("Rename", color = colors.primary) }
            },
            confirmButton = {
                TextButton(onClick = { renaming = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    deleting?.let { name ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete profile?", style = LemonType.heading) },
            text = {
                Text(
                    "**${literalText(name)}** and its guidance file move to the **Recycle bin**, where they can be restored. " +
                        if (profiles.size == 1) {
                            "A new blank **untitled** profile is created so there is always one to use."
                        } else {
                            "A project using this profile loses only that slot; its other profile stays."
                        },
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    onDelete(setOf(name))
                    selected = selected - name
                    deleting = null
                }) { Text("Delete profile", color = colors.destructive) }
            },
            confirmButton = {
                TextButton(onClick = { deleting = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    if (confirming.isNotEmpty()) {
        val names = confirming.toList().sortedBy { it.lowercase() }
        val allChosen = profiles.all { it in confirming }
        DeleteSelectedDialog(
            title = "Delete ${pluralize(names.size, "profile", "profiles")}?",
            note = "Their guidance files move to the **Recycle bin**, and **Undo** does not bring them back. " +
                if (allChosen) {
                    "A new blank **untitled** profile is created so there is always one to use."
                } else {
                    "A project using any of them loses only that slot; its other profile stays."
                },
            items = names,
            confirmLabel = "Delete profiles",
            onConfirm = {
                onDelete(confirming)
                selected = selected - confirming
                confirming = emptySet()
            },
            onDismiss = { confirming = emptySet() },
        )
    }

    // The chapter's own text is not a file yet, so picking a profile moves it
    // to the Recycle bin first (1.412); say where it goes.
    guardPick?.let { picked ->
        AlertDialog(
            onDismissRequest = { guardPick = null },
            title = { Text("Switch profile?", style = LemonType.heading) },
            text = {
                Text(
                    "This chapter has its own primary guidance, not a saved profile. " +
                        "Switching moves that text to the **Recycle bin** as " +
                        "**${literalText(newProfileName)}.txt**.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        guardPick = null
                        onSelect(picked)
                        onDismiss()
                    },
                ) {
                    Text("Switch anyway", color = colors.destructive)
                }
            },
            confirmButton = {
                TextButton(onClick = { guardPick = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    // A new profile is named before its file exists; the host then equips it in
    // the slot that opened this window (1.334).
    if (creating) {
        val newFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(150)
            newFocus.requestFocus()
        }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("New profile", style = LemonType.heading) },
            text = {
                LemonTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = "Profile name",
                    modifier = Modifier.fillMaxWidth(),
                    focusRequester = newFocus,
                )
            },
            dismissButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        onNew(newName.trim())
                        creating = false
                        onDismiss()
                    },
                ) { Text("Create", color = colors.primary) }
            },
            confirmButton = {
                TextButton(onClick = { creating = false }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }
}
