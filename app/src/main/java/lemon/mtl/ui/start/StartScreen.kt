package lemon.mtl.ui.start

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import lemon.mtl.ui.components.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import lemon.mtl.data.ProjectRepository
import lemon.mtl.model.ModelLibrary
import lemon.mtl.model.Project
import lemon.mtl.model.ProjectGroup
import lemon.mtl.model.ProjectSort
import lemon.mtl.model.languages
import lemon.mtl.model.sortedGroups
import lemon.mtl.export.ExportFormat
import lemon.mtl.export.ExportImageFormat
import lemon.mtl.ui.components.CountPill
import lemon.mtl.ui.components.DeleteSelectedDialog
import lemon.mtl.ui.components.DialogContentMaxHeight
import lemon.mtl.ui.components.DropUpOrDownPosition
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.RowTick
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.PrimaryButton
import lemon.mtl.ui.components.ReservedHeightBox
import lemon.mtl.ui.components.SelectRangeDialog
import lemon.mtl.ui.components.SortMenu
import lemon.mtl.ui.components.dragSelectItem
import lemon.mtl.ui.components.dragSelectSurface
import lemon.mtl.ui.components.rememberDragSelect
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.editor.InferenceSheet
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.editor.ProcessingPanel
import lemon.mtl.domain.ListSelection
import lemon.mtl.domain.RenameTarget
import lemon.mtl.domain.ReplaceScope
import lemon.mtl.domain.groupLanguageSummary
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.domain.selectionNoun
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.LemonViewModel
import lemon.mtl.vm.RunStatus
import lemon.mtl.vm.SettingsState
import lemon.mtl.vm.UiState

@Composable
fun StartScreen(
    projects: List<Project>,
    settings: SettingsState,
    vm: LemonViewModel,
    state: UiState,
    archivedDialogState: ArchivedDialogState,
    trashDialogState: TrashDialogState,
    /** Opens the advanced renamer; it is drawn by [LemonApp] so a CSV opened
     * from another app reaches it on any screen (1.521). */
    onAdvancedRename: (targets: List<RenameTarget>, overrides: Map<String, String>) -> Unit,
    /** The project list's name/search field and mode, kept above the list (1.494). */
    listField: String,
    onListFieldChange: (String) -> Unit,
    listSearching: Boolean,
    onListSearchingChange: (Boolean) -> Unit,
    onOpen: (Project) -> Unit,
    onCreate: (String) -> Unit,
    onImportProject: (List<Uri>) -> Unit,
    onExportProjects: (Set<String>, ExportFormat, ExportImageFormat, Int, Boolean) -> Unit,
    onExportFolderChosen: (Uri) -> Unit,
    onResetExportFolder: () -> Unit,
    onDelete: (Project) -> Unit,
    onDeleteProjects: (Set<String>) -> Unit,
    onRename: (Project, String) -> Unit,
    onSettings: () -> Unit,
    onCloseApp: () -> Unit,
    onGrantAccess: () -> Unit,
    storageGranted: Boolean,
    version: String,
    /** Remote models this install still needs; the banner hides at zero. */
    missingModels: Int = 0,
    missingModelBytes: Long = 0,
    modelDownload: Float? = null,
    modelDownloadLabel: String = "",
    /** True while any transfer runs, including one a run started. */
    modelFetching: Boolean = false,
    modelBannerDismissed: Boolean = false,
    onDownloadModels: () -> Unit = {},
    onCancelModelDownload: () -> Unit = {},
    onDismissModelBanner: () -> Unit = {},
) {
    val colors = LocalLemon.current
    val name = listField
    val searchActive = listSearching
    var pendingDelete by remember { mutableStateOf<Project?>(null) }
    var pendingRename by remember { mutableStateOf<Project?>(null) }
    var renameText by remember { mutableStateOf("") }
    var confirmingClose by remember { mutableStateOf(false) }
    var selectedProjects by remember { mutableStateOf<Set<String>>(emptySet()) }
    /** Ticked groups are separate from ticked projects (1.480). */
    var selectedGroups by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedArchived by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedTrash by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showExport by remember { mutableStateOf(false) }
    var showRunSheet by remember { mutableStateOf(false) }
    var confirmingDeleteIds by remember { mutableStateOf<Set<String>?>(null) }
    var confirmingArchiveIds by remember { mutableStateOf<Set<String>?>(null) }
    var pendingMixedDelete by remember { mutableStateOf<TickedEntries?>(null) }
    var pendingMixedArchive by remember { mutableStateOf<TickedEntries?>(null) }
    var selectingProjects by remember { mutableStateOf(false) }
    val adoptDialogState = remember { AdoptDialogState() }
    var findReplaceIds by remember { mutableStateOf<Set<String>?>(null) }
    var confirmingFindReplace by remember {
        mutableStateOf<FindReplaceRequest?>(null)
    }
    var confirmingForgetTrash by remember {
        mutableStateOf<List<ProjectRepository.Trashed>?>(null)
    }
    // Group dialogs (1.480): move/create picker, rename, disband and the
    // confirmation for archiving/deleting a whole group.
    var pendingGroupDelete by remember { mutableStateOf<List<ProjectGroup>?>(null) }
    var pendingGroupArchive by remember { mutableStateOf<List<ProjectGroup>?>(null) }
    var confirmingDisband by remember { mutableStateOf<List<ProjectGroup>?>(null) }
    var pendingGroupRename by remember { mutableStateOf<ProjectGroup?>(null) }
    var groupRenameText by remember { mutableStateOf("") }
    var groupMoveIds by remember { mutableStateOf<Set<String>?>(null) }
    var groupPickerOpen by remember { mutableStateOf(false) }
    var groupCreateFor by remember { mutableStateOf<Set<String>?>(null) }
    var groupCreateText by remember { mutableStateOf("") }
    val groupPickerScroll = rememberScrollState()
    val context = LocalContext.current
    // The pinned footer measures itself, so the list can always scroll clear of
    // it wherever the process panel has grown to (1.258).
    val density = LocalDensity.current
    var footerHeight by remember { mutableStateOf(0.dp) }

    // The recycle bin's button is always on screen, dimmed while the bin is
    // empty, so the folder is read once when the list opens. Archived is read
    // by the view model at startup and after every archive, restore or delete,
    // which is what its own dimmed state needs (1.241).
    LaunchedEffect(Unit) { vm.refreshTrash() }

    // A batch pick imports everything and stays here; a single file opens.
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> if (uris.isNotEmpty()) onImportProject(uris) }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> if (uri != null) onExportFolderChosen(uri) }

    val searchQuery = name.trim()
    val currentGroup = state.openGroup?.let { open -> state.groups.firstOrNull { it.name == open } }
    val insideGroup = state.openGroup != null && currentGroup != null
    // Ticks persist across levels (a group can be ticked while its contents are
    // inspected) and actions always filter to the visible list, so one level is
    // acted on at a time. Only an explicit action or leaving the project clears
    // them; see the project row's onOpen below.
    fun setTicks(groups: Set<String>, projectIds: Set<String>) {
        selectedGroups = groups
        selectedProjects = projectIds
    }
    val groupedIds = remember(state.groups) {
        state.groups.flatMapTo(HashSet()) { it.projectIds }
    }
    // Which group holds each project: a search result at the root lists a
    // grouped project too, and says where it lives (1.493).
    val groupNameOfProject = remember(state.groups) {
        buildMap { state.groups.forEach { group -> group.projectIds.forEach { put(it, group.name) } } }
    }
    val levelProjects = remember(projects, insideGroup, currentGroup, groupedIds) {
        if (insideGroup && currentGroup != null) {
            projects.filter { it.id in currentGroup.projectIds }
        } else {
            projects.filter { it.id !in groupedIds }
        }
    }
    val sortedLevelProjects = settings.projectSort.sorted(levelProjects)
    val levelGroups = if (insideGroup) emptyList() else settings.projectSort.sortedGroups(state.groups)
    // A search at the root looks through every project, grouped or not: a
    // chapter moved into a group must stay findable by its own name. Inside a
    // group it keeps looking at that group's projects only (1.493).
    val activeProjects = when {
        !searchActive -> sortedLevelProjects
        insideGroup -> sortedLevelProjects.filter { it.name.contains(searchQuery, ignoreCase = true) }
        else -> settings.projectSort.sorted(
            projects.filter { it.name.contains(searchQuery, ignoreCase = true) },
        )
    }
    val visibleGroups = if (searchActive) {
        levelGroups.filter { it.name.contains(searchQuery, ignoreCase = true) }
    } else {
        levelGroups
    }
    val archivedMatches = if (searchActive) {
        state.archived.filter { it.name.contains(searchQuery, ignoreCase = true) }
    } else {
        emptyList()
    }
    val trashMatches = if (searchActive) {
        state.trash.filter { it.name.contains(searchQuery, ignoreCase = true) }
    } else {
        emptyList()
    }
    // A selection cannot outlive its project or be hidden by a search query:
    // actions must never touch a project that is not in the visible list.
    val visibleIds = activeProjects.mapTo(HashSet()) { it.id }
    val selected = selectedProjects intersect visibleIds
    val visibleGroupNames = visibleGroups.mapTo(HashSet()) { it.name }
    val selectedGroupNames = selectedGroups intersect visibleGroupNames
    val selectedGroupObjects = visibleGroups.filter { it.name in selectedGroupNames }
    val tickedEntries = TickedEntries(selectedGroupObjects, projects.filter { it.id in selected })
    val expandedTargetIds = tickedEntries.expandedProjectIds
    val totalSelected = tickedEntries.count
    // Duplicate follows the ticked-row rule like Delete: a ticked row acts on
    // every ticked entry, an unticked one on itself.
    fun duplicateTicked() {
        tickedEntries.groups.forEach { vm.duplicateGroup(it) }
        tickedEntries.projects.forEach { vm.duplicateProject(it) }
    }
    LaunchedEffect(searchActive, searchQuery, projects, state.groups, state.archived, state.trash, state.openGroup) {
        // The project and group ticks are deliberately not pruned to the visible
        // list: they persist across levels and a search, and every action
        // intersects them with what is visible before using them.
        val archivedPaths = archivedMatches.mapTo(HashSet()) { it.folder.absolutePath }
        if (selectedArchived.any { it !in archivedPaths }) {
            selectedArchived = selectedArchived intersect archivedPaths
        }
        val trashPaths = trashMatches.mapTo(HashSet()) { it.folder.absolutePath }
        if (selectedTrash.any { it !in trashPaths }) {
            selectedTrash = selectedTrash intersect trashPaths
        }
    }
    LaunchedEffect(searchActive) {
        if (searchActive) {
            vm.refreshTrash()
            vm.refreshArchived()
        }
    }
    BackHandler(enabled = insideGroup) { vm.closeGroup() }

    // One scroll for the whole screen: the rows are part of the page, so a long
    // list keeps going instead of getting a scroll area of its own (1.244).
    val pageScroll = rememberScrollState()
    val visibleRowCount = visibleGroups.size + activeProjects.size
    fun rowKeyAt(index: Int): String? =
        if (index < visibleGroups.size) {
            "g:" + visibleGroups[index].name
        } else {
            activeProjects.getOrNull(index - visibleGroups.size)?.let { "p:" + it.id }
        }
    val dragSelected = remember(selectedGroupNames, selected) {
        selectedGroupNames.mapTo(HashSet()) { "g:$it" } + selected.mapTo(HashSet()) { "p:$it" }
    }
    val drag = rememberDragSelect(
        itemCount = visibleRowCount,
        selectedIds = dragSelected,
        idAt = { rowKeyAt(it) },
        onSelection = { keys ->
            // The drag rebuilds the visible range from a snapshot; ticks kept
            // at another level are not part of it and must survive.
            setTicks(
                (selectedGroups - visibleGroupNames) +
                    keys.filter { it.startsWith("g:") }.map { it.removePrefix("g:") },
                (selectedProjects - visibleIds) +
                    keys.filter { it.startsWith("p:") }.map { it.removePrefix("p:") },
            )
        },
        scrollBy = { pageScroll.scrollBy(it) },
    )

    // The page scrolls; the way out of the app does not. It is pinned above the
    // navigation bar, because at the end of a long project list it used to sink
    // below the screen.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        // Pull down at the top to re-read the list, the groups, the strays and
        // both recycle windows (1.513).
        PullToRefreshBox(
            isRefreshing = state.loading,
            onRefresh = {
                vm.refreshProjects()
                vm.refreshArchived()
                vm.refreshTrash()
            },
            modifier = Modifier.fillMaxSize(),
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // The surface ends at the top of the pinned footer, so its
                // bottom edge zone sits in the visible list and a drag there
                // cannot select a row hidden under the footer card (1.418).
                .padding(bottom = footerHeight)
                .dragSelectSurface(drag)
                .verticalScroll(pageScroll, enabled = !drag.active)
                .padding(horizontal = 20.dp)
                // The viewport already stops above the footer; the last row
                // only needs a little air below it.
                .padding(top = 24.dp, bottom = 16.dp),
        ) {
            // The banner is the "these are missing" notice; while a transfer is
            // running the strip below is the progress UI, and two bars for the
            // same download read as two downloads. Hide the banner for the
            // duration and bring it back if anything is still missing when the
            // transfer stops. `modelFetching` is what a run's own download sets:
            // the banner's `modelDownload` alone left it standing under a run's
            // "Downloading Layout model 42 %" strip.
            if (missingModels > 0 && !modelBannerDismissed && modelDownload == null &&
                !modelFetching
            ) {
                ModelBanner(
                    count = missingModels,
                    bytes = missingModelBytes,
                    progress = modelDownload,
                    label = modelDownloadLabel,
                    granted = storageGranted,
                    onDownload = onDownloadModels,
                    onCancel = onCancelModelDownload,
                    onDismiss = onDismissModelBanner,
                )
                Spacer(Modifier.height(16.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.heightIn(min = 30.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (insideGroup) {
                            GhostIconButton(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                "Back to projects",
                                size = 30,
                                tint = colors.mutedForeground,
                                onClick = vm::closeGroup,
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            if (insideGroup) literalText(currentGroup?.name.orEmpty()) else "Projects",
                            style = LemonType.title,
                            color = colors.foreground,
                            maxLines = 1,
                            overflow = TextOverflow.MiddleEllipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(8.dp))
                        val countLabel = when {
                            searchActive -> visibleGroups.size + activeProjects.size
                            insideGroup -> activeProjects.size
                            else -> projects.size
                        }
                        CountPill(countLabel.toString())
                    }
                    // Both title rows share the 30 dp minimum height, so the
                    // back button cannot make the group header taller than the
                    // root header and shift the card below (1.484).
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (insideGroup) {
                            "New projects and imports land in this group."
                        } else {
                            "Open an existing project or create a new project."
                        },
                        style = LemonType.body,
                        color = colors.mutedForeground,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text("Lemon MTL $version", style = LemonType.tiny, color = colors.mutedForeground)
                }
                GhostIconButton(Icons.Filled.Settings, "Settings", onClick = onSettings)
            }

            if (state.backgroundRun) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.primary.copy(alpha = 0.12f))
                        .border(1.dp, colors.primary.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            state.backgroundRunLabel.ifBlank { "A run is still in progress" },
                            style = LemonType.body,
                            color = colors.foreground,
                        )
                        Text(
                            "Projects this run is working on are read-only until the run finishes.",
                            style = LemonType.tiny,
                            color = colors.mutedForeground,
                        )
                    }
                    TextButton(onClick = vm::requestStopBackgroundRun) {
                        Text("Stop run", color = colors.destructive)
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            if (!storageGranted) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.panel)
                        .border(1.dp, colors.primary.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .padding(18.dp),
                ) {
                    Text("Keep projects if you reinstall", style = LemonType.heading, color = colors.foreground)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Lemon MTL stores each project as plain files in **Lemon MTL/Projects/<project name>**. " +
                            "Tap **Grant file access** once so reinstalling does not lose your projects. " +
                            "Until then, projects stay in the app's private folder.",
                        style = LemonType.small,
                        color = colors.mutedForeground,
                    )
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton("Grant file access", icon = Icons.Filled.FolderOpen, onClick = onGrantAccess)
                }
                Spacer(Modifier.height(12.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.panel)
                    .border(1.dp, colors.border.copy(alpha = 0.8f), RoundedCornerShape(16.dp)),
            ) {
                // New project
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(colors.titlebar.copy(alpha = 0.55f))
                        .padding(18.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.accent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = colors.accentForeground, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("New project", style = LemonType.heading, color = colors.foreground)
                        Spacer(Modifier.weight(1f))
                        // Folders copied in by a file manager wait here until
                        // they are adopted; the window is the explicit way to
                        // turn them into projects (1.512).
                        val adoptable = state.strays.isNotEmpty()
                        Text(
                            "Adopt\u2026",
                            style = LemonType.tiny,
                            color = if (adoptable) {
                                colors.primary
                            } else {
                                colors.mutedForeground.copy(alpha = 0.45f)
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = adoptable) {
                                    adoptDialogState.prepareOpen()
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        // Finished projects leave the working list for Archived,
                        // which sits where the old empty space was. Dimmed and
                        // disabled while it is empty, like the recycle bin
                        // (1.241).
                        val archivedReady = state.archived.isNotEmpty()
                        Text(
                            "Archived\u2026",
                            style = LemonType.tiny,
                            color = if (archivedReady) {
                                colors.primary
                            } else {
                                colors.mutedForeground.copy(alpha = 0.45f)
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = archivedReady) {
                                    vm.refreshArchived()
                                    archivedDialogState.prepareOpen()
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Create a new project for your pages, translations and exports.",
                        style = LemonType.small,
                        color = colors.mutedForeground,
                    )
                    Spacer(Modifier.height(14.dp))
                    FieldLabel(if (searchActive) "Search projects" else "Project name")
                    Spacer(Modifier.height(6.dp))
                    LemonTextField(
                        value = name,
                        onValueChange = { onListFieldChange(it) },
                        placeholder = if (searchActive) "Search by project name" else "Chapter 1",
                        modifier = Modifier.fillMaxWidth(),
                        trailing = {
                            GhostIconButton(
                                icon = if (searchActive) Icons.Filled.Close else Icons.Filled.Search,
                                contentDescription = if (searchActive) "Clear project search" else "Search projects",
                                size = 30,
                                tint = colors.mutedForeground,
                            ) {
                                if (searchActive) {
                                    // Only the X ends a search (1.494): opening a
                                    // project keeps the query for the return.
                                    onListSearchingChange(false)
                                    onListFieldChange("")
                                    selectedProjects = emptySet()
                                    selectedGroups = emptySet()
                                    selectedArchived = emptySet()
                                    selectedTrash = emptySet()
                                } else {
                                    onListSearchingChange(true)
                                    selectedProjects = emptySet()
                                    selectedGroups = emptySet()
                                    selectedArchived = emptySet()
                                    selectedTrash = emptySet()
                                }
                            }
                        },
                    )
                    Spacer(Modifier.height(12.dp))
                    // Create, Import, Export and Run in two rows of two: four in a
                    // row cropped the labels at the small widths.
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton(
                            text = "Create",
                            icon = Icons.Filled.Add,
                            enabled = name.isNotBlank() && !searchActive,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onCreate(name.trim())
                                onListFieldChange("")
                                onListSearchingChange(false)
                            },
                        )
                        PrimaryButton(
                            text = "Import",
                            icon = Icons.Filled.Add,
                            modifier = Modifier.weight(1f),
                            onClick = { importLauncher.launch(arrayOf("*/*")) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton(
                            text = "Export",
                            icon = Icons.Filled.IosShare,
                            enabled = expandedTargetIds.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                            onClick = { showExport = true },
                        )
                        PrimaryButton(
                            text = "Run...",
                            icon = Icons.Filled.PlayArrow,
                            enabled = expandedTargetIds.isNotEmpty() && state.stages.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                            onClick = { showRunSheet = true },
                        )
                    }
                    // No batch button: the delete button on a row is the one
                    // delete button, and it acts on the ticks only when that
                    // row itself is ticked. See [ProjectRow]'s onDelete below.
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (storageGranted) {
                            "Projects are saved as folders in **Lemon MTL/Projects**."
                        } else {
                            "Projects are saved in the app's private storage for now."
                        },
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Detection, OCR and inpainting run on this phone. A run keeps going " +
                            "in the background while you use your phone.",
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Sort and Select stay in place, dimmed when there are no
                    // projects, so the header never shifts (1.374).
                    val hasProjects = visibleGroups.isNotEmpty() || activeProjects.isNotEmpty()
                    Text("Sort", style = LemonType.tiny, color = colors.mutedForeground)
                    Spacer(Modifier.width(6.dp))
                    SortMenu(
                        currentLabel = settings.projectSort.label,
                        choices = ProjectSort.entries.map { it.label },
                        enabled = hasProjects,
                        onSelect = { index ->
                            vm.updateSettings { it.copy(projectSort = ProjectSort.entries[index]) }
                        },
                    )
                    Spacer(Modifier.weight(1f))
                    if (totalSelected > 0) {
                        Text("$totalSelected selected", style = LemonType.tiny, color = colors.mutedForeground)
                        Spacer(Modifier.width(8.dp))
                    }
                    // The same entry point as the pages rail: select all /
                    // deselect all, the inverse, or a range, and a range adds
                    // instead of replacing.
                    Text(
                        "Select…",
                        style = LemonType.tiny,
                        color = if (hasProjects) colors.primary else colors.mutedForeground.copy(alpha = 0.45f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = hasProjects) { selectingProjects = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    // Shown even when empty, dimmed: a hidden button made the
                    // recycle bin undiscoverable until something had already
                    // been deleted.
                    val trashReady = state.trash.isNotEmpty()
                    Text(
                        "Recycle bin\u2026",
                        style = LemonType.tiny,
                        color = if (trashReady) colors.primary else colors.mutedForeground.copy(alpha = 0.45f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = trashReady) {
                                vm.refreshTrash()
                                trashDialogState.prepareOpen()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                val hasVisible = visibleGroups.isNotEmpty() ||
                    activeProjects.isNotEmpty() || archivedMatches.isNotEmpty() || trashMatches.isNotEmpty()
                if (!searchActive && visibleGroups.isEmpty() && activeProjects.isEmpty()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.muted),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Folder, contentDescription = null, tint = colors.mutedForeground, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (insideGroup) "No projects in this group" else "No projects yet",
                            style = LemonType.body,
                            color = colors.foreground,
                        )
                        Text(
                            if (insideGroup) {
                                "Create a project or import pages while this group is open."
                            } else {
                                "Create your first project to start importing pages."
                            },
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                    }
                } else if (searchActive && !hasVisible) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("No matching projects", style = LemonType.body, color = colors.foreground)
                        Text(
                            "Projects inside groups and in Archived or the Recycle bin are included in the search.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                    }
                } else {
                    // The rows are one column in the page's scroll: with more
                    // than a screenful the page keeps going, and the list has no
                    // scroll of its own (1.244).
                    Column(
                        Modifier
                            .fillMaxWidth(),
                    ) {
                        visibleGroups.forEachIndexed { groupIndex, group ->
                            key("group-" + group.name) {
                                val groupTicked = group.name in selectedGroupNames
                                val action = if (groupTicked) {
                                    tickedEntries
                                } else {
                                    TickedEntries(listOf(group), emptyList())
                                }
                                val actionExpanded = action.expandedProjectIds
                                val actionAllTranslated = action.allTranslated
                                val memberProjects = group.projectIds.mapNotNull { id ->
                                    projects.firstOrNull { it.id == id }
                                }
                                val languageSummary = groupLanguageSummary(
                                    memberProjects.map {
                                        it.languages(settings.sourceLanguage, settings.targetLanguage).second
                                    },
                                )
                                val lockedChild = actionExpanded.firstOrNull {
                                    it in state.readOnlyProjects
                                }
                                GroupRow(
                                    group = group,
                                    position = groupIndex + 1,
                                    ticked = groupTicked,
                                    language = languageSummary,
                                    dragModifier = Modifier.dragSelectItem(drag, groupIndex),
                                    isLast = groupIndex == visibleGroups.lastIndex &&
                                        activeProjects.isEmpty() &&
                                        archivedMatches.isEmpty() && trashMatches.isEmpty(),
                                    selectionMode = groupTicked,
                                    selectionMany = action.label,
                                    disbandMany = pluralize(action.groups.size, "group", "groups"),
                                    selectionTranslated = if (groupTicked) {
                                        actionAllTranslated
                                    } else {
                                        group.translated
                                    },
                                    clickMuted = drag.clickMuted,
                                    onOpen = {
                                        if (!drag.clickMuted) {
                                            // The search stays: only its X ends it (1.494).
                                            vm.openGroup(group.name)
                                        }
                                    },
                                    onTick = {
                                        if (!drag.clickMuted) {
                                            setTicks(
                                                if (group.name in selectedGroups) {
                                                    selectedGroups - group.name
                                                } else {
                                                    selectedGroups + group.name
                                                },
                                                selectedProjects,
                                            )
                                        }
                                    },
                                    onDelete = {
                                        if (lockedChild != null) {
                                            vm.warnReadOnly(lockedChild)
                                        } else if (action.projects.isEmpty()) {
                                            pendingGroupDelete = action.groups
                                        } else {
                                            pendingMixedDelete = action
                                        }
                                    },
                                    onArchive = {
                                        if (lockedChild != null) {
                                            vm.warnReadOnly(lockedChild)
                                        } else if (action.projects.isEmpty()) {
                                            pendingGroupArchive = action.groups
                                        } else {
                                            pendingMixedArchive = action
                                        }
                                    },
                                    onToggleTranslated = {
                                        val next = if (groupTicked) {
                                            !actionAllTranslated
                                        } else {
                                            !group.translated
                                        }
                                        if (action.projects.isEmpty()) {
                                            vm.setGroupsTranslated(action.groupNames, next)
                                        } else {
                                            vm.setEntriesTranslated(
                                                action.groups,
                                                action.projectIds,
                                                next,
                                            )
                                        }
                                    },
                                    onFindReplace = {
                                        if (actionExpanded.isNotEmpty()) {
                                            findReplaceIds = actionExpanded
                                        }
                                    },
                                    onDuplicate = {
                                        if (group.name in selectedGroupNames) {
                                            duplicateTicked()
                                        } else {
                                            vm.duplicateGroup(group)
                                        }
                                    },
                                    onRename = {
                                        groupRenameText = group.name
                                        pendingGroupRename = group
                                    },
                                    onDisband = {
                                        if (lockedChild != null) {
                                            vm.warnReadOnly(lockedChild)
                                        } else {
                                            confirmingDisband = action.groups
                                        }
                                    },
                                )
                            }
                        }
                        activeProjects.forEachIndexed { index, project ->
                            key(project.id) {
                                val rowIndex = visibleGroups.size + index
                                // A row's menu acts on the ticked projects only
                                // when this row itself is ticked; otherwise it
                                // acts on this row alone.
                                val selectionMode = project.id in selected
                                val moveTargets = if (selectionMode) selected else setOf(project.id)
                                val action = if (selectionMode) {
                                    tickedEntries
                                } else {
                                    TickedEntries(emptyList(), listOf(project))
                                }
                                val actionExpanded = action.expandedProjectIds
                                val allTranslated = action.allTranslated
                                val bringIntoView = remember { BringIntoViewRequester() }
                                val revealed = state.revealProjectId == project.id
                                LaunchedEffect(revealed) {
                                    if (revealed) {
                                        bringIntoView.bringIntoView()
                                        vm.revealHandled()
                                    }
                                }
                                val groupActionLabel = if (moveTargets.size > 1) {
                                    "Move ${pluralize(moveTargets.size, "project", "projects")} to a group"
                                } else {
                                    "Move to a group"
                                }
                                ProjectRow(
                                    project = project,
                                    position = rowIndex + 1,
                                    ticked = project.id in selected,
                                    runStatus = state.runIndicators[project.id],
                                    language = project.languages(
                                        settings.sourceLanguage,
                                        settings.targetLanguage,
                                    ).second,
                                    dragModifier = Modifier
                                        .dragSelectItem(drag, rowIndex)
                                        .bringIntoViewRequester(bringIntoView),
                                    showLastOpen = settings.projectSort == ProjectSort.LAST_OPEN,
                                    isLast = index == activeProjects.lastIndex &&
                                        archivedMatches.isEmpty() && trashMatches.isEmpty(),
                                    selectionMode = selectionMode,
                                    selectionMany = action.label,
                                    selectionTranslated = allTranslated,
                                    clickMuted = drag.clickMuted,
                                    onOpen = {
                                        if (!drag.clickMuted) {
                                            // A real project replaces the list:
                                            // its ticks are for it no more.
                                            setTicks(emptySet(), emptySet())
                                            onOpen(project)
                                        }
                                    },
                                    onTick = {
                                        if (!drag.clickMuted) {
                                            setTicks(
                                                selectedGroups,
                                                if (project.id in selectedProjects) {
                                                    selectedProjects - project.id
                                                } else {
                                                    selectedProjects + project.id
                                                },
                                            )
                                        }
                                    },
                                    onDelete = {
                                        val locked = actionExpanded.firstOrNull {
                                            it in state.readOnlyProjects
                                        }
                                        if (locked != null) {
                                            vm.warnReadOnly(locked)
                                        } else if (!selectionMode) {
                                            pendingDelete = project
                                        } else if (action.groups.isEmpty()) {
                                            confirmingDeleteIds = action.projectIds
                                        } else if (action.projects.isEmpty()) {
                                            pendingGroupDelete = action.groups
                                        } else {
                                            pendingMixedDelete = action
                                        }
                                    },
                                    onRename = {
                                        if (project.id in state.readOnlyProjects) {
                                            vm.warnReadOnly(project.id)
                                        } else {
                                            renameText = project.name
                                            pendingRename = project
                                        }
                                    },
                                    onToggleTranslated = {
                                        if (!selectionMode) {
                                            vm.setProjectTranslated(
                                                project.id, project.name, !project.translated,
                                            )
                                        } else {
                                            val next = !allTranslated
                                            if (action.groups.isEmpty()) {
                                                vm.setProjectsTranslated(action.projectIds, next)
                                            } else if (action.projects.isEmpty()) {
                                                vm.setGroupsTranslated(action.groupNames, next)
                                            } else {
                                                vm.setEntriesTranslated(
                                                    action.groups,
                                                    action.projectIds,
                                                    next,
                                                )
                                            }
                                        }
                                    },
                                    onArchive = {
                                        val locked = actionExpanded.firstOrNull {
                                            it in state.readOnlyProjects
                                        }
                                        if (locked != null) {
                                            vm.warnReadOnly(locked)
                                        } else if (!selectionMode) {
                                            vm.archiveProject(project)
                                        } else if (action.groups.isEmpty()) {
                                            confirmingArchiveIds = action.projectIds
                                        } else if (action.projects.isEmpty()) {
                                            pendingGroupArchive = action.groups
                                        } else {
                                            pendingMixedArchive = action
                                        }
                                    },
                                    onFindReplace = {
                                        if (actionExpanded.isNotEmpty()) {
                                            findReplaceIds = actionExpanded
                                        }
                                    },
                                    onDuplicate = {
                                        if (project.id in selected) {
                                            duplicateTicked()
                                        } else {
                                            vm.duplicateProject(project)
                                        }
                                    },
                                    groupLabel = if (insideGroup) null else groupNameOfProject[project.id],
                                    groupActionLabel = groupActionLabel,
                                    onGroupAction = {
                                        val locked = moveTargets.firstOrNull {
                                            it in state.readOnlyProjects
                                        }
                                        if (locked != null) {
                                            vm.warnReadOnly(locked)
                                        } else {
                                            vm.refreshArchived()
                                            groupMoveIds = moveTargets
                                            groupPickerOpen = true
                                            groupCreateFor = null
                                        }
                                    },
                                    readOnly = project.id in state.readOnlyProjects,
                                )
                            }
                        }
                        archivedMatches.forEach { entry ->
                            val path = entry.folder.absolutePath
                            key("archived-" + path) {
                                val ticked = path in selectedArchived
                                val targets = if (ticked) {
                                    archivedMatches.filter { it.folder.absolutePath in selectedArchived }
                                } else {
                                    listOf(entry)
                                }
                                SearchResultRow(
                                    name = entry.name,
                                    pages = entry.pages,
                                    language = if (entry.isGroup) {
                                        entry.groupLanguage(settings.sourceLanguage, settings.targetLanguage)
                                    } else {
                                        entry.language(settings.sourceLanguage, settings.targetLanguage)
                                    },
                                    indicator = "Archived",
                                    translated = entry.translated,
                                    isGroup = entry.isGroup,
                                    projectCount = entry.projectCount,
                                    ticked = ticked,
                                    onToggle = {
                                        selectedArchived = if (ticked) selectedArchived - path else selectedArchived + path
                                    },
                                    selectionCount = targets.size,
                                    onRestore = {
                                        vm.restoreArchived(targets) { restored ->
                                            selectedArchived = selectedArchived - restored
                                        }
                                    },
                                    onDelete = null,
                                    onOpen = if (entry.isGroup) {
                                        {
                                            vm.refreshArchived()
                                            archivedDialogState.openGroup(entry.folder.absolutePath)
                                        }
                                    } else {
                                        { vm.openArchivedReadOnly(entry) }
                                    },
                                )
                            }
                        }
                        trashMatches.forEach { entry ->
                            val path = entry.folder.absolutePath
                            key("trash-" + path) {
                                val ticked = path in selectedTrash
                                val targets = if (ticked) {
                                    trashMatches.filter { it.folder.absolutePath in selectedTrash }
                                } else {
                                    listOf(entry)
                                }
                                SearchResultRow(
                                    name = entry.name,
                                    pages = entry.pages,
                                    language = if (entry.isGroup) {
                                        entry.groupLanguage(settings.sourceLanguage, settings.targetLanguage)
                                    } else {
                                        entry.language(settings.sourceLanguage, settings.targetLanguage)
                                    },
                                    indicator = "Recycle bin",
                                    translated = entry.translated,
                                    isGroup = entry.isGroup,
                                    projectCount = entry.projectCount,
                                    ticked = ticked,
                                    onToggle = {
                                        selectedTrash = if (ticked) selectedTrash - path else selectedTrash + path
                                    },
                                    selectionCount = targets.size,
                                    onRestore = {
                                        vm.restoreTrash(targets) { restored ->
                                            selectedTrash = selectedTrash - restored
                                        }
                                    },
                                    onDelete = { confirmingForgetTrash = targets },
                                    onOpen = if (entry.isGroup) {
                                        {
                                            vm.refreshTrash()
                                            trashDialogState.openGroup(entry.folder.absolutePath)
                                        }
                                    } else {
                                        { vm.openTrashedReadOnly(entry) }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        // The way out, and the only one that ends the process. Closing a run
        // pauses it, not stops it, so leaving needs no warning. The process
        // panel lives here, under the list: above it the strip pushed every
        // project row down and stacked, which is a mis-tap waiting to happen
        // (1.258). Only the rows scroll; this button never moves.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                // Measured before the paddings, so the list clears the whole
                // footer, navigation bar and all (1.259).
                .onSizeChanged { footerHeight = with(density) { it.height.toDp() } }
                .background(colors.canvas)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            // The card matches the project card above: panel fill, hairline
            // border, same radius. The rows sit inside it and Close is a band
            // along its bottom edge, so there is no white strip under the
            // button and no gap above it (1.262).
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.panel)
                    .border(1.dp, colors.border.copy(alpha = 0.8f), RoundedCornerShape(16.dp)),
            ) {
                if (state.activity.isNotEmpty()) {
                    ProcessingPanel(
                        entries = state.activity,
                        onStop = vm::requestStop,
                        onPause = vm::pauseRun,
                        onResume = vm::resumeRun,
                        onDismiss = vm::dismissActivity,
                    )
                    // Two pixels of air before the rule: a running row draws its
                    // own progress hairline on its bottom edge (1.267).
                    Spacer(Modifier.height(2.dp))
                    Divider()
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        // The theme's own muted tone: #F4F4F4 in light, #171717
                        // in dark, both the colours asked for (1.263).
                        .background(colors.muted)
                        .clickable { confirmingClose = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Close Lemon MTL", style = LemonType.body, color = colors.foreground)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Closing pauses runs instead of stopping them. Open the project and tap **Resume** to continue.",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
        }
    }

    if (confirmingClose) {
        AlertDialog(
            onDismissRequest = { confirmingClose = false },
            title = { Text("Close Lemon MTL?", style = LemonType.heading) },
            text = {
                Text(
                    "Lemon MTL will close. Runs in progress are paused, not stopped, and can be " +
                        "resumed when you open the project again.",
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmingClose = false
                    onCloseApp()
                }) { Text("Close Lemon MTL", color = colors.destructive) }
            },
            confirmButton = {
                TextButton(onClick = { confirmingClose = false }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    if (selectingProjects) {
        val rowKeys = visibleGroups.map { "g:${it.name}" } + activeProjects.map { "p:${it.id}" }
        val selectedKeys = selectedGroupNames.map { "g:$it" }.toSet() + selected.map { "p:$it" }.toSet()
        SelectRangeDialog(
            title = if (visibleGroups.isEmpty()) "Select projects" else "Select projects and groups",
            nouns = tickedEntries.nouns,
            allNouns = selectionNoun(visibleGroupNames.size, visibleIds.size),
            total = rowKeys.size,
            selectedCount = totalSelected,
            onAll = { setTicks(selectedGroups + visibleGroupNames, selectedProjects + visibleIds) },
            onNone = { setTicks(selectedGroups - visibleGroupNames, selectedProjects - visibleIds) },
            onNoneAll = { setTicks(emptySet(), emptySet()) },
            onInvert = {
                setTicks(
                    (selectedGroups - visibleGroupNames) + (visibleGroupNames - selectedGroupNames),
                    (selectedProjects - visibleIds) + (visibleIds - selected),
                )
            },
            onRange = { positions ->
                val (next, added) = ListSelection.addRange(
                    selectedKeys,
                    rowKeys,
                    positions,
                )
                setTicks(
                    (selectedGroups - visibleGroupNames) +
                        next.filter { it.startsWith("g:") }.map { it.removePrefix("g:") },
                    (selectedProjects - visibleIds) +
                        next.filter { it.startsWith("p:") }.map { it.removePrefix("p:") },
                )
                added
            },
            onDismiss = { selectingProjects = false },
        )
    }

    pendingDelete?.let { project ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete project?", style = LemonType.heading) },
            text = {
                Text(
                    "**${literalText(project.name)}** and all of its pages move to the **Recycle bin**. You can " +
                        "restore the project from the **Recycle bin** in the project list.",
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    onDelete(project)
                    pendingDelete = null
                }) { Text("Move to recycle bin", color = colors.destructive) }
            },
            confirmButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    if (trashDialogState.open) {
        TrashDialog(
            state = trashDialogState,
            entries = state.trash,
            defaultSource = settings.sourceLanguage,
            defaultTarget = settings.targetLanguage,
            sort = settings.trashSort,
            onSort = { sort -> vm.updateSettings { it.copy(trashSort = sort) } },
            loadChildren = vm::trashGroupChildren,
            onOpen = vm::openTrashedReadOnly,
            onRestore = { entries, onRestored -> vm.restoreTrash(entries, onRestored) },
            onForget = { entries, onForgotten -> vm.forgetTrash(entries, onForgotten) },
            onEmpty = vm::emptyTrash,
            onDismiss = {
                trashDialogState.close()
                vm.refreshTrash()
            },
        )
    }

    if (archivedDialogState.open) {
        ArchivedDialog(
            state = archivedDialogState,
            entries = state.archived,
            defaultSource = settings.sourceLanguage,
            defaultTarget = settings.targetLanguage,
            sort = settings.archiveSort,
            onSort = { sort -> vm.updateSettings { it.copy(archiveSort = sort) } },
            loadChildren = vm::archivedGroupChildren,
            onOpen = vm::openArchivedReadOnly,
            onRestore = { entries, onRestored -> vm.restoreArchived(entries, onRestored) },
            onDismiss = {
                archivedDialogState.close()
                vm.refreshArchived()
            },
        )
    }

    if (adoptDialogState.open) {
        AdoptDialog(
            state = adoptDialogState,
            entries = state.strays,
            sort = settings.adoptSort,
            onSort = { sort -> vm.updateSettings { it.copy(adoptSort = sort) } },
            onAdopt = { entries -> vm.adoptFolders(entries) },
            onDismiss = { adoptDialogState.close() },
        )
    }

    confirmingDeleteIds?.let { ids ->
        val chosen = projects.filter { it.id in ids }
        DeleteSelectedDialog(
            title = "Move ${pluralize(chosen.size, "project", "projects")} to the recycle bin?",
            note = "These folders and their pages move to the **Recycle bin**, so a mistaken delete " +
                "can be undone. Restore projects there, or use **Empty bin** to delete permanently.",
            confirmLabel = "Move to recycle bin",
            items = chosen.map { it.name },
            onConfirm = {
                confirmingDeleteIds = null
                onDeleteProjects(ids)
                selectedProjects = emptySet()
            },
            onDismiss = { confirmingDeleteIds = null },
        )
    }

    confirmingArchiveIds?.let { ids ->
        val chosen = projects.filter { it.id in ids }
        DeleteSelectedDialog(
            title = "Archive ${pluralize(chosen.size, "project", "projects")}?",
            note = "Their folders move to **Lemon MTL/Archived** and leave this list. " +
                "Restore them from **Archived\u2026** beside **New project**.",
            confirmLabel = "Archive",
            destructive = false,
            items = chosen.map { it.name },
            onConfirm = {
                confirmingArchiveIds = null
                vm.archiveProjects(ids)
                selectedProjects = emptySet()
            },
            onDismiss = { confirmingArchiveIds = null },
        )
    }

    findReplaceIds?.let { ids ->
        val names = projects.filter { it.id in ids }.map { it.name }
        FindReplaceDialog(
            projectNames = names,
            onDismiss = { findReplaceIds = null },
            onContinue = { find, replace, caseSensitive, wordOnly, scope ->
                findReplaceIds = null
                confirmingFindReplace = FindReplaceRequest(
                    ids, find, replace, caseSensitive, wordOnly, scope,
                )
            },
        )
    }

    state.findReplaceFontPrompt?.let { labels ->
        val names = labels.joinToString(", ") { "**${literalText(it)}**" }
        AlertDialog(
            onDismissRequest = { vm.resolveFindReplaceFontPrompt(false) },
            title = { Text("Unable to load necessary font", style = LemonType.heading) },
            text = {
                Text(
                    "Could not load $names. Continue with the fallback font, or cancel to leave every project unchanged.",
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(onClick = { vm.resolveFindReplaceFontPrompt(true) }) {
                    Text("Continue with fallback font", color = colors.primary)
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.resolveFindReplaceFontPrompt(false) }) {
                    Text("Cancel")
                }
            },
            containerColor = colors.popover,
        )
    }

    confirmingFindReplace?.let { request ->
        val names = projects.filter { it.id in request.ids }.map { it.name }
        val where = when (request.scope) {
            ReplaceScope.SOURCE -> "source text only"
            ReplaceScope.TRANSLATION -> "translation text only"
            ReplaceScope.BOTH -> "both source and translation text"
        }
        val wordNote = if (request.wordOnly) " Whole words only." else ""
        DeleteSelectedDialog(
            title = "Find & replace in ${pluralize(names.size, "project", "projects")}?",
            note = "Replaces **${literalText(request.find)}** with **${literalText(request.replace)}** " +
                "in $where.$wordNote Each changed project keeps its own " +
                "Undo step for the replacement.",
            warning = "Do not close **Lemon MTL** while **Find & replace** is running. " +
                "Otherwise, some of the targets will be left unreplaced.",
            confirmLabel = "Replace",
            destructive = true,
            items = names,
            onConfirm = {
                confirmingFindReplace = null
                vm.findReplaceProjects(
                    ids = request.ids,
                    find = request.find,
                    replace = request.replace,
                    caseSensitive = request.caseSensitive,
                    scope = request.scope,
                    wordOnly = request.wordOnly,
                ) { replaced, failed ->
                    val message = when {
                        failed > 0 -> "$replaced replaced, $failed failed"
                        replaced == 0 -> "No matches found"
                        else -> "$replaced replaced"
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { confirmingFindReplace = null },
        )
    }

    confirmingForgetTrash?.let { targets ->
        val entry = targets.singleOrNull()
        if (entry != null) {
            AlertDialog(
                onDismissRequest = { confirmingForgetTrash = null },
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
                        vm.forgetTrash(targets) { forgotten ->
                            selectedTrash = selectedTrash - forgotten
                        }
                        confirmingForgetTrash = null
                    }) { Text("Delete forever", color = colors.destructive) }
                },
                confirmButton = {
                    TextButton(onClick = { confirmingForgetTrash = null }) { Text("Cancel") }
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
                    vm.forgetTrash(targets) { forgotten ->
                        selectedTrash = selectedTrash - forgotten
                    }
                    confirmingForgetTrash = null
                },
                onDismiss = { confirmingForgetTrash = null },
            )
        }
    }

    pendingMixedDelete?.let { action ->
        DeleteSelectedDialog(
            title = "Move ${action.label} to the recycle bin?",
            note = "These groups and projects move to the **Recycle bin**; a group keeps its projects " +
                "inside and restores as one entry. Restore them from the **Recycle bin** in the project list.",
            confirmLabel = "Move to recycle bin",
            items = action.names,
            onConfirm = {
                pendingMixedDelete = null
                vm.deleteEntries(action.groups, action.projectIds)
                selectedGroups = selectedGroups - action.groupNames
                selectedProjects = selectedProjects - action.projectIds
            },
            onDismiss = { pendingMixedDelete = null },
        )
    }

    pendingMixedArchive?.let { action ->
        DeleteSelectedDialog(
            title = "Archive ${action.label}?",
            note = "These groups and projects move to **Lemon MTL/Archived** and leave this list; a group " +
                "keeps its projects inside. Restore them from **Archived…** beside **New project**.",
            confirmLabel = "Archive",
            destructive = false,
            items = action.names,
            onConfirm = {
                pendingMixedArchive = null
                vm.archiveEntries(action.groups, action.projectIds)
                selectedGroups = selectedGroups - action.groupNames
                selectedProjects = selectedProjects - action.projectIds
            },
            onDismiss = { pendingMixedArchive = null },
        )
    }

    pendingGroupDelete?.let { targets ->
        val single = targets.singleOrNull()
        if (single != null) {
            AlertDialog(
                onDismissRequest = { pendingGroupDelete = null },
                title = { Text("Delete group?", style = LemonType.heading) },
                text = {
                    Text(
                        "The group **${literalText(single.name)}**, its " +
                            "${pluralize(single.projectIds.size, "project")} and all their pages move to the " +
                            "**Recycle bin**. Restore the group from there to bring them all back.",
                        style = LemonType.body,
                    )
                },
                dismissButton = {
                    TextButton(onClick = {
                        vm.deleteGroups(targets)
                        selectedGroups = selectedGroups - single.name
                        pendingGroupDelete = null
                    }) { Text("Move to recycle bin", color = colors.destructive) }
                },
                confirmButton = {
                    TextButton(onClick = { pendingGroupDelete = null }) { Text("Cancel") }
                },
                containerColor = colors.popover,
            )
        } else {
            DeleteSelectedDialog(
                title = "Move ${pluralize(targets.size, "group", "groups")} to the recycle bin?",
                note = "These group folders and every project inside move to the **Recycle bin** as " +
                    "group entries. Restore a group there to bring its projects back.",
                confirmLabel = "Move to recycle bin",
                items = targets.map { it.name },
                onConfirm = {
                    vm.deleteGroups(targets)
                    selectedGroups = selectedGroups - targets.map { it.name }.toSet()
                    pendingGroupDelete = null
                },
                onDismiss = { pendingGroupDelete = null },
            )
        }
    }

    pendingGroupArchive?.let { targets ->
        val single = targets.singleOrNull()
        if (single != null) {
            AlertDialog(
                onDismissRequest = { pendingGroupArchive = null },
                title = { Text("Archive group?", style = LemonType.heading) },
                text = {
                    Text(
                        "The group **${literalText(single.name)}**, its " +
                            "${pluralize(single.projectIds.size, "project")} and all their pages move to " +
                            "**Lemon MTL/Archived** and leave this list. Restore the group from " +
                            "**Archived…** beside **New project**.",
                        style = LemonType.body,
                    )
                },
                dismissButton = {
                    TextButton(onClick = {
                        vm.archiveGroups(targets)
                        selectedGroups = selectedGroups - single.name
                        pendingGroupArchive = null
                    }) { Text("Archive", color = colors.primary) }
                },
                confirmButton = {
                    TextButton(onClick = { pendingGroupArchive = null }) { Text("Cancel") }
                },
                containerColor = colors.popover,
            )
        } else {
            DeleteSelectedDialog(
                title = "Archive ${pluralize(targets.size, "group", "groups")}?",
                note = "These group folders and every project inside move to **Lemon MTL/Archived** and " +
                    "leave this list. Restore them from **Archived…** beside **New project**.",
                confirmLabel = "Archive",
                destructive = false,
                items = targets.map { it.name },
                onConfirm = {
                    vm.archiveGroups(targets)
                    selectedGroups = selectedGroups - targets.map { it.name }.toSet()
                    pendingGroupArchive = null
                },
                onDismiss = { pendingGroupArchive = null },
            )
        }
    }

    confirmingDisband?.let { targets ->
        val single = targets.singleOrNull()
        AlertDialog(
            onDismissRequest = { confirmingDisband = null },
            title = {
                Text(
                    if (single != null) "Disband group?" else "Disband ${pluralize(targets.size, "group", "groups")}?",
                    style = LemonType.heading,
                )
            },
            text = {
                Text(
                    if (single != null) {
                        "The group folder **${literalText(single.name)}** is removed. Its " +
                            "${pluralize(single.projectIds.size, "project")} move back to **Projects** and " +
                            "nothing is deleted."
                    } else {
                        "These group folders are removed. Every project inside moves back to **Projects** " +
                            "and nothing is deleted."
                    },
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    vm.disbandGroups(targets)
                    selectedGroups = selectedGroups - targets.map { it.name }.toSet()
                    confirmingDisband = null
                }) { Text("Disband", color = colors.destructive) }
            },
            confirmButton = {
                TextButton(onClick = { confirmingDisband = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    pendingGroupRename?.let { group ->
        val renameFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(150)
            renameFocus.requestFocus()
        }
        AlertDialog(
            onDismissRequest = {
                pendingGroupRename = null
                groupRenameText = ""
            },
            title = { Text("Rename group", style = LemonType.heading) },
            text = {
                Column {
                    Text(
                        "The folder in phone storage is renamed to match.",
                        style = LemonType.small,
                        color = colors.mutedForeground,
                    )
                    Spacer(Modifier.height(10.dp))
                    LemonTextField(
                        value = groupRenameText,
                        onValueChange = { groupRenameText = it },
                        placeholder = "Group name",
                        modifier = Modifier.fillMaxWidth(),
                        focusRequester = renameFocus,
                        selectAll = true,
                    )
                    Spacer(Modifier.height(6.dp))
                    AdvancedRenameLink {
                        onAdvancedRename(
                            if (group.name in selectedGroupNames) {
                                tickedEntries.groups.map { RenameTarget(it.name) } +
                                    tickedEntries.projects.map { RenameTarget(it.name, it.id) }
                            } else {
                                listOf(RenameTarget(group.name))
                            },
                            emptyMap(),
                        )
                        pendingGroupRename = null
                        groupRenameText = ""
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        vm.renameGroup(group.name, groupRenameText)
                        pendingGroupRename = null
                        groupRenameText = ""
                    },
                    enabled = groupRenameText.isNotBlank(),
                ) { Text("Rename", color = colors.primary) }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingGroupRename = null
                    groupRenameText = ""
                }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    groupMoveIds?.let { ids ->
        if (groupCreateFor != null) {
            val createFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(150)
                createFocus.requestFocus()
            }
            AlertDialog(
                onDismissRequest = {
                    groupCreateFor = null
                    groupCreateText = ""
                },
                title = { Text("Create group", style = LemonType.heading) },
                text = {
                    Column {
                        Text(
                            "The new group folder is created in **Lemon MTL/Projects** and the " +
                                "${pluralize(ids.size, "project")} move into it.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(10.dp))
                        LemonTextField(
                            value = groupCreateText,
                            onValueChange = { groupCreateText = it },
                            placeholder = "Group name",
                            modifier = Modifier.fillMaxWidth(),
                            focusRequester = createFocus,
                            selectAll = true,
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            val clean = groupCreateText.trim()
                            val targetIds = groupCreateFor.orEmpty()
                            groupCreateFor = null
                            groupMoveIds = null
                            groupPickerOpen = false
                            groupCreateText = ""
                            if (clean.isNotEmpty()) {
                                vm.createGroupAndMoveProjects(targetIds, clean)
                            }
                        },
                        enabled = groupCreateText.isNotBlank(),
                    ) { Text("Create", color = colors.primary) }
                },
                confirmButton = {
                    TextButton(onClick = {
                        groupCreateFor = null
                        groupCreateText = ""
                    }) { Text("Back") }
                },
                containerColor = colors.popover,
            )
        } else if (groupPickerOpen) {
            val activeGroups = if (insideGroup) {
                state.groups.filterNot { it.name == currentGroup?.name }
            } else {
                state.groups
            }
            val archivedGroups = state.archived.filter { it.isGroup }
            AlertDialog(
                onDismissRequest = {
                    groupMoveIds = null
                    groupPickerOpen = false
                },
                title = { Text("Move to a group", style = LemonType.heading) },
                text = {
                    Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                        Text(
                            "Choose a group, or create a new one for the " +
                                "${pluralize(ids.size, "project")}.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(8.dp))
                        Column(
                            Modifier
                                .weight(1f, fill = false)
                                .scrollIndicator(groupPickerScroll)
                                .verticalScroll(groupPickerScroll),
                        ) {
                            activeGroups.forEach { group ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            val target = group.name
                                            groupMoveIds = null
                                            groupPickerOpen = false
                                            groupCreateFor = null
                                            vm.moveProjectsToGroup(ids, target)
                                        }
                                        .padding(vertical = 9.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(colors.accent),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Filled.Folder,
                                            contentDescription = null,
                                            tint = colors.accentForeground,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            literalText(group.name),
                                            style = LemonType.body,
                                            color = colors.foreground,
                                            maxLines = 1,
                                            overflow = TextOverflow.MiddleEllipsis,
                                        )
                                        Text(
                                            pluralize(group.projectIds.size, "project"),
                                            style = LemonType.tiny,
                                            color = colors.mutedForeground,
                                        )
                                    }
                                }
                            }
                            archivedGroups.forEach { group ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            groupMoveIds = null
                                            groupPickerOpen = false
                                            groupCreateFor = null
                                            vm.moveProjectsToArchivedGroup(ids, group)
                                        }
                                        .padding(vertical = 9.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(colors.accent),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Filled.Folder,
                                            contentDescription = null,
                                            tint = colors.accentForeground,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            literalText(group.name),
                                            style = LemonType.body,
                                            color = colors.foreground,
                                            maxLines = 1,
                                            overflow = TextOverflow.MiddleEllipsis,
                                        )
                                        Text(
                                            pluralize(group.projectCount, "project"),
                                            style = LemonType.tiny,
                                            color = colors.mutedForeground,
                                        )
                                    }
                                    Text(
                                        "Archived",
                                        style = LemonType.tiny,
                                        color = colors.info,
                                        modifier = Modifier.padding(start = 8.dp),
                                    )
                                }
                            }
                            if (activeGroups.isEmpty() && archivedGroups.isEmpty()) {
                                Text(
                                    if (insideGroup) "No other groups yet." else "No groups yet.",
                                    style = LemonType.small,
                                    color = colors.mutedForeground,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                )
                            }
                            if (insideGroup) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            groupMoveIds = null
                                            groupPickerOpen = false
                                            groupCreateFor = null
                                            vm.ungroupProjects(ids)
                                        }
                                        .padding(vertical = 9.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier.size(30.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = null,
                                            tint = colors.mutedForeground,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "Ungroup",
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                        Text(
                                            "Move back to Projects",
                                            style = LemonType.tiny,
                                            color = colors.mutedForeground,
                                        )
                                    }
                                }
                            }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        groupCreateFor = ids
                                        groupCreateText = ""
                                    }
                                    .padding(vertical = 9.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.Add,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    "Create new group",
                                    style = LemonType.body,
                                    color = colors.primary,
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        groupMoveIds = null
                        groupPickerOpen = false
                    }) { Text("Cancel") }
                },
                containerColor = colors.popover,
            )
        }
    }

    pendingRename?.let { project ->
        val renameFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            // The dialog's window is not focus-ready in the first composition;
            // one frame's wait is what makes the field take the keyboard.
            kotlinx.coroutines.delay(150)
            renameFocus.requestFocus()
        }
        AlertDialog(
            onDismissRequest = { pendingRename = null },
            title = { Text("Rename project", style = LemonType.heading) },
            text = {
                Column {
                    Text(
                        "The folder in phone storage is renamed to match.",
                        style = LemonType.small,
                        color = colors.mutedForeground,
                    )
                    Spacer(Modifier.height(10.dp))
                    LemonTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        placeholder = "Project name",
                        modifier = Modifier.fillMaxWidth(),
                        focusRequester = renameFocus,
                        selectAll = true,
                    )
                    Spacer(Modifier.height(6.dp))
                    AdvancedRenameLink {
                        onAdvancedRename(
                            if (project.id in selected) {
                                tickedEntries.groups.map { RenameTarget(it.name) } +
                                    tickedEntries.projects.map { RenameTarget(it.name, it.id) }
                            } else {
                                listOf(RenameTarget(project.name, project.id))
                            },
                            emptyMap(),
                        )
                        pendingRename = null
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onRename(project, renameText)
                        pendingRename = null
                    },
                    enabled = renameText.isNotBlank(),
                ) { Text("Rename", color = colors.primary) }
            },
            confirmButton = {
                TextButton(onClick = { pendingRename = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    if (showExport) {
        val chosen = projects.filter { it.id in expandedTargetIds }
        ProjectExportSheet(
            projectCount = chosen.size,
            pageCount = chosen.sumOf { it.pages.size },
            // A ticked group row already puts its name in every project's path,
            // so the card stays at the format folder then; directly ticked
            // projects name their shared group.
            group = if (selectedGroupNames.isEmpty()) {
                chosen.mapNotNull { groupNameOfProject[it.id] }.toSet().singleOrNull()
            } else {
                null
            },
            settings = settings,
            onDismiss = { showExport = false },
            onPickFolder = { folderPicker.launch(null) },
            onResetFolder = onResetExportFolder,
            onExport = { format, imageFormat, quality, includeHistory ->
                onExportProjects(expandedTargetIds, format, imageFormat, quality, includeHistory)
                showExport = false
            },
        )
    }
    if (showRunSheet) {
        InferenceSheet(
            vm = vm,
            state = state,
            settings = settings,
            onDismiss = { showRunSheet = false },
            forProjects = true,
            projectCount = expandedTargetIds.size,
            onRun = { vm.runProjects(expandedTargetIds) },
            onRunStage = { stage -> vm.runProjects(expandedTargetIds, stagesOverride = setOf(stage)) },
        )
    }
}

/**
 * `30-12-2026, 23:59`, the stamp under a project's details.
 *
 * One formatter for the list; it is only ever used from composition, on the
 * main thread, which is what makes a shared SimpleDateFormat safe here.
 */
private val openStamp =
    java.text.SimpleDateFormat("dd-MM-yyyy, HH:mm", java.util.Locale.getDefault())

private fun openLabel(at: Long): String = openStamp.format(java.util.Date(at))

private data class FindReplaceRequest(
    val ids: Set<String>,
    val find: String,
    val replace: String,
    val caseSensitive: Boolean,
    val wordOnly: Boolean,
    val scope: ReplaceScope,
)

/**
 * The ticked rows a row menu acts on when its own row is ticked (1.480):
 * groups and projects are ticked separately, but the action covers every
 * ticked row and names the count "entries" when both kinds are present.
 */
private data class TickedEntries(
    val groups: List<ProjectGroup>,
    val projects: List<Project>,
) {
    val count: Int get() = groups.size + projects.size
    val expandedProjectIds: Set<String>
        get() = buildSet {
            projects.forEach { add(it.id) }
            groups.forEach { addAll(it.projectIds) }
        }
    val allTranslated: Boolean
        get() = count > 0 && groups.all { it.translated } && projects.all { it.translated }
    val nouns: Pair<String, String>
        get() = selectionNoun(groups.size, projects.size)
    val label: String get() = pluralize(count, nouns.first, nouns.second)
    val names: List<String> get() = groups.map { it.name } + projects.map { it.name }
    val projectIds: Set<String> get() = projects.mapTo(HashSet()) { it.id }
    val groupNames: Set<String> get() = groups.mapTo(HashSet()) { it.name }
}

/**
 * One archived or recycled project in the search results: tick, name, page
 * count, category and Translated mark, then the three-dot menu. A ticked row's
 * menu acts on every ticked entry of its category; an unticked row acts on
 * itself. Archived offers Restore only; recycled adds Delete forever.
 */
@Composable
private fun SearchResultRow(
    name: String,
    pages: Int,
    language: String,
    indicator: String,
    translated: Boolean,
    ticked: Boolean,
    onToggle: () -> Unit,
    selectionCount: Int,
    onRestore: () -> Unit,
    onDelete: (() -> Unit)?,
    /** Opens a project read-only, or a group's window, from a search result (1.492, 1.493). */
    onOpen: (() -> Unit)? = null,
    isGroup: Boolean = false,
    projectCount: Int = 0,
) {
    val colors = LocalLemon.current
    var menuOpen by remember { mutableStateOf(false) }
    val several = ticked && selectionCount > 1
    val many = if (isGroup) {
        pluralize(selectionCount, "entry", "entries")
    } else {
        pluralize(selectionCount, "project", "projects")
    }
    // Archived reads blue and Recycle bin red, so the category is visible at a
    // glance even beside the Translated mark (1.444).
    val indicatorColor = if (indicator == "Archived") colors.info else colors.destructive
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(onOpen?.let { action -> Modifier.clickable(onClick = action) } ?: Modifier)
            .padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(30.dp))
        Box(
            Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.accent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Folder,
                contentDescription = null,
                tint = colors.accentForeground,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                literalText(name),
                style = LemonType.label,
                color = colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Text(
                buildAnnotatedString {
                    if (isGroup) {
                        append(pluralize(projectCount, "project"))
                    } else {
                        append(pluralize(pages, "page"))
                    }
                    if (language.isNotBlank()) {
                        append(" · ")
                        append(language)
                    }
                    append(" \u00B7 ")
                    withStyle(SpanStyle(color = indicatorColor)) { append(indicator) }
                    if (translated) {
                        append(" \u00B7 ")
                        withStyle(SpanStyle(color = colors.primary)) { append("Translated") }
                    }
                },
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
        }
        RowTick(
            selected = ticked,
            contentDescription = if (ticked) "Deselect $name" else "Select $name",
            onToggle = onToggle,
        )
        Box {
            GhostIconButton(
                Icons.Filled.MoreVert,
                "Project actions",
                size = 32,
                tint = colors.mutedForeground,
            ) { menuOpen = true }
            if (menuOpen) {
                Popup(
                    popupPositionProvider = DropUpOrDownPosition,
                    onDismissRequest = { menuOpen = false },
                    properties = PopupProperties(focusable = true),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.popover,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .width(206.dp)
                            .border(1.dp, colors.border, RoundedCornerShape(8.dp)),
                    ) {
                        Column {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (several) "Restore $many" else "Restore",
                                        style = LemonType.body,
                                        color = colors.foreground,
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    onRestore()
                                },
                            )
                            if (onDelete != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Delete $many forever" else "Delete forever",
                                            style = LemonType.body,
                                            color = colors.destructive,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onDelete()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The model notice at the top of the project page: what is missing, what it
 * costs, and that the app is still usable without it. Dismissing hides it for
 * this launch only, so someone who forgets why a run stops still sees it later.
 */
@Composable
private fun ModelBanner(
    count: Int,
    bytes: Long,
    progress: Float?,
    label: String,
    granted: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val size = ModelLibrary.sizeLabel(bytes)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel)
            .border(1.dp, colors.border.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
            .padding(14.dp),
    ) {
        Row {
            Column(Modifier.weight(1f)) {
                Text(
                    if (count == 1) "1 model file is missing" else "$count model files are missing",
                    style = LemonType.label,
                    color = colors.foreground,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    if (granted) {
                        "Detection, OCR and inpainting use models that are not downloaded yet. " +
                            "Choose models in **Settings → Pipeline**; a run downloads what it needs. " +
                            "Pages, text boxes, fonts and exports work without models."
                    } else {
                        // Without the grant the app cannot see Lemon MTL/Models, so a
                        // returning user would download the models a second time.
                        "Choose the models in **Settings → Pipeline**. If you have used Lemon MTL " +
                            "before, grant file access first — the models may already be in phone " +
                            "storage. Pages, text boxes, fonts and exports work without models."
                    },
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
            }
            GhostIconButton(
                Icons.Filled.Close,
                "Dismiss",
                size = 26,
                tint = colors.mutedForeground,
                onClick = onDismiss,
            )
        }
        Spacer(Modifier.height(10.dp))
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = colors.primary,
                trackColor = colors.muted,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Downloading ${label.ifBlank { "models" }} · ${(progress * 100).toInt()}%",
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Cancel",
                    style = LemonType.tiny,
                    color = colors.accentForeground,
                    modifier = Modifier
                        .clickable { onCancel() }
                        .padding(6.dp),
                )
            }
        } else {
            OutlineButton(
                text = "Choose models · $size",
                onClick = onDownload,
            )
        }
    }
}

/**
 * One group row in the project list (1.480): groups sit first at the root,
 * show their contained project count and distinct target-language summary, and
 * keep their own Translated mark apart from the projects inside.
 */
@Composable
private fun GroupRow(
    group: ProjectGroup,
    position: Int,
    ticked: Boolean,
    language: String,
    isLast: Boolean = false,
    dragModifier: Modifier = Modifier,
    /** True when this row is ticked, so its menu acts on the ticks. */
    selectionMode: Boolean = false,
    /** How many ticked entries the menu acts on, with its noun (`3 entries`, `2 groups`). */
    selectionMany: String = "1 group",
    /** The group-only subset for Disband (`2 groups`). */
    disbandMany: String = "1 group",
    /** Every target entry already carries the translated mark. */
    selectionTranslated: Boolean = false,
    clickMuted: Boolean = false,
    onOpen: () -> Unit,
    onTick: () -> Unit,
    onDelete: () -> Unit,
    onArchive: () -> Unit,
    onToggleTranslated: () -> Unit,
    onFindReplace: () -> Unit,
    onDuplicate: () -> Unit,
    onRename: () -> Unit,
    onDisband: () -> Unit,
) {
    val colors = LocalLemon.current
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(dragModifier)
                .background(if (ticked) colors.foreground.copy(alpha = 0.07f) else androidx.compose.ui.graphics.Color.Transparent)
                .clickable { onOpen() }
                .padding(
                    start = 12.dp,
                    top = 8.dp,
                    end = 12.dp,
                    bottom = if (isLast) 10.dp else 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "$position",
                style = LemonType.tiny,
                color = colors.mutedForeground,
                textAlign = TextAlign.End,
                modifier = Modifier.width(22.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.FolderOpen,
                    contentDescription = null,
                    tint = colors.accentForeground,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    literalText(group.name),
                    style = LemonType.label,
                    color = colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                Text(
                    buildAnnotatedString {
                        append(pluralize(group.projectIds.size, "project"))
                        if (language.isNotBlank()) {
                            append(" · ")
                            append(language)
                        }
                        if (group.translated) {
                            withStyle(SpanStyle(color = colors.primary)) {
                                append(" · Translated")
                            }
                        }
                    },
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                )
            }
            RowTick(
                selected = ticked,
                contentDescription = if (ticked) "Deselect group" else "Select group",
                onToggle = onTick,
            )
            val several = selectionMode
            val many = selectionMany
            Box {
                GhostIconButton(
                    Icons.Filled.MoreVert,
                    "Group actions",
                    size = 32,
                    tint = colors.mutedForeground,
                ) { if (!clickMuted) menuOpen = true }
                if (menuOpen) {
                    Popup(
                        popupPositionProvider = DropUpOrDownPosition,
                        onDismissRequest = { menuOpen = false },
                        properties = PopupProperties(focusable = true),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.popover,
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .width(206.dp)
                                .border(1.dp, colors.border, RoundedCornerShape(8.dp)),
                        ) {
                            Column {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Delete $many" else "Delete",
                                            style = LemonType.body,
                                            color = colors.destructive,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onDelete()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Archive $many" else "Archive",
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onArchive()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Disband $disbandMany" else "Disband",
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onDisband()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            when {
                                                several && selectionTranslated -> "Set $many as not translated"
                                                several -> "Set $many as translated"
                                                group.translated -> "Set as not translated"
                                                else -> "Set as translated"
                                            },
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onToggleTranslated()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Find & replace $many" else "Find & replace",
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onFindReplace()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (several) "Duplicate $many" else "Duplicate", style = LemonType.body, color = colors.foreground) },
                                    onClick = {
                                        menuOpen = false
                                        onDuplicate()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Rename", style = LemonType.body, color = colors.foreground) },
                                    onClick = {
                                        menuOpen = false
                                        onRename()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectRow(
    project: Project,
    position: Int,
    ticked: Boolean,
    runStatus: RunStatus?,
    /** The language the chapter runs into now, as the sheet resolves it (1.199). */
    language: String,
    /** Show the "Last open" date only when that is the chosen sort (1.379). */
    showLastOpen: Boolean = false,
    /** The last row carries the card's extra 2 dp bottom air in its own wash (1.387). */
    isLast: Boolean = false,
    dragModifier: Modifier = Modifier,
    /** True when this row is ticked, so its menu acts on the ticks. */
    selectionMode: Boolean = false,
    /** How many ticked entries the menu acts on, with its noun (`3 entries`, `2 groups`). */
    selectionMany: String = "1 project",
    /** Every target project already carries the translated mark. */
    selectionTranslated: Boolean = false,
    /** A slide-select just ended; its release must not open the row menu. */
    clickMuted: Boolean = false,
    onOpen: () -> Unit,
    onTick: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit,
    onToggleTranslated: () -> Unit,
    onArchive: () -> Unit,
    onFindReplace: () -> Unit = {},
    onDuplicate: () -> Unit = {},
    /** The group a searched project sits in, shown after its language (1.493). */
    groupLabel: String? = null,
    /** The project row's group action: `Move to a group`, or `Move N projects to a group` for a batch. */
    groupActionLabel: String? = null,
    onGroupAction: () -> Unit = {},
    readOnly: Boolean,
) {
    val colors = LocalLemon.current
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(dragModifier)
                .background(if (ticked) colors.foreground.copy(alpha = 0.07f) else androidx.compose.ui.graphics.Color.Transparent)
                // A long press is the drag-select now; the row menu lives on the
                // three-dot button at the end of the row.
                .clickable { onOpen() }
                // Slightly tighter than 1.365 (10 dp): 8 dp, except the last
                // row takes the extra 2 dp inside its own wash so a ticked last
                // row reaches the card's bottom edge with no unwashed strip.
                .padding(
                    start = 12.dp,
                    top = 8.dp,
                    end = 12.dp,
                    bottom = if (isLast) 10.dp else 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The same 1-based row number the Select… range counts with. A LazyRow
            // list of projects has no page labels to read a position from, and
            // counting rows by eye is what the range field asked of the user.
            Text(
                "$position",
                style = LemonType.tiny,
                color = colors.mutedForeground,
                textAlign = TextAlign.End,
                modifier = Modifier.width(22.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Folder, contentDescription = null, tint = colors.accentForeground, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(10.dp))
            // One status, one place: the run's state sits with the date on
            // the second line, after the time, in the primary colour (1.182).
            val statusLabel = when {
                runStatus == RunStatus.PAUSED -> "Paused"
                runStatus == RunStatus.QUEUED -> "Queued"
                runStatus == RunStatus.RUNNING || readOnly -> "Running"
                else -> null
            }
            ReservedHeightBox(
                modifier = Modifier.weight(1f),
                reserve = {
                    Column {
                        Text("M", style = LemonType.label, maxLines = 1)
                        Text("M", style = LemonType.tiny, maxLines = 1)
                        Text("M", style = LemonType.tiny, maxLines = 1)
                    }
                },
            ) {
                Column(Modifier.fillMaxWidth()) {
                    // The chapter number is the end of the name and the part worth
                    // keeping: Backwater Dungeon: … becomes "Backwater Du…Me chapter 10".
                    Text(
                        literalText(project.name),
                        style = LemonType.label,
                        color = colors.foreground,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                    val description = buildAnnotatedString {
                        append(pluralize(project.pages.size, "page"))
                        append(" · ")
                        append(language)
                        if (groupLabel != null) {
                            withStyle(SpanStyle(color = colors.info)) {
                                append(" · in ")
                                append(literalText(groupLabel))
                            }
                        }
                        if (project.translated) {
                            withStyle(SpanStyle(color = colors.primary)) {
                                append(" · Translated")
                            }
                        }
                    }
                    Text(
                        description,
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                    // When the project was last opened or written by a run; the
                    // creation date stands in for a scene saved before the stamp
                    // existed (1.179). The date is shown only under Last open sort
                    // (1.379); the box above reserves this line's height so the row
                    // stays one height and the visible lines centre under the row
                    // number when it is hidden (1.389, 1.393).
                    if (showLastOpen || statusLabel != null) {
                        Text(
                            buildAnnotatedString {
                                if (showLastOpen) {
                                    append("Last open: ${openLabel(project.lastUsedAt.takeIf { it > 0 } ?: project.createdAt)}")
                                    if (statusLabel != null) append(" · ")
                                }
                                if (statusLabel != null) {
                                    withStyle(SpanStyle(color = colors.primary)) {
                                        append(statusLabel)
                                    }
                                }
                            },
                            style = LemonType.tiny,
                            color = colors.mutedForeground,
                        )
                    }
                }
            }
            RowTick(
                selected = ticked,
                contentDescription = if (ticked) "Deselect project" else "Select project",
                onToggle = onTick,
            )
            // Delete, Archive, Move to a group, Translated,
            // Find & replace, Duplicate and Rename live here: a row that is
            // read one-handed has no room for more buttons, and the menu is
            // also where the batch jobs live. The popup is anchored to this
            // button alone and opens upward from it - emitted beside the row, a
            // DropdownMenu took the row's start edge and appeared at the far
            // left of the screen.
            val several = selectionMode
            val many = selectionMany
            Box {
                GhostIconButton(
                    Icons.Filled.MoreVert,
                    "Project actions",
                    size = 32,
                    tint = colors.mutedForeground,
                ) { if (!clickMuted) menuOpen = true }
                if (menuOpen) {
                    Popup(
                        popupPositionProvider = DropUpOrDownPosition,
                        onDismissRequest = { menuOpen = false },
                        properties = PopupProperties(focusable = true),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.popover,
                            shadowElevation = 8.dp,
                            // A width, not just a minimum: inside a popup the
                            // constraints are the window's, so a minimum alone
                            // let the menu stretch across the screen.
                            modifier = Modifier
                                .width(206.dp)
                                .border(1.dp, colors.border, RoundedCornerShape(8.dp)),
                        ) {
                            Column {
                                // Top to bottom: the destructive action first,
                                // then the filing decisions, then the quiet
                                // Find & replace, Duplicate and Rename.
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Delete $many" else "Delete",
                                            style = LemonType.body,
                                            color = colors.destructive,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onDelete()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Archive $many" else "Archive",
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onArchive()
                                    },
                                )
                                if (groupActionLabel != null) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                groupActionLabel,
                                                style = LemonType.body,
                                                color = colors.foreground,
                                            )
                                        },
                                        onClick = {
                                            menuOpen = false
                                            onGroupAction()
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            when {
                                                several && selectionTranslated -> "Set $many as not translated"
                                                several -> "Set $many as translated"
                                                project.translated -> "Set as not translated"
                                                else -> "Set as translated"
                                            },
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onToggleTranslated()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Find & replace $many" else "Find & replace",
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onFindReplace()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (several) "Duplicate $many" else "Duplicate", style = LemonType.body, color = colors.foreground) },
                                    onClick = {
                                        menuOpen = false
                                        onDuplicate()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Rename", style = LemonType.body, color = colors.foreground) },
                                    onClick = {
                                        menuOpen = false
                                        onRename()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
