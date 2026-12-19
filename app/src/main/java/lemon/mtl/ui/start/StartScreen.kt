package lemon.mtl.ui.start

import android.net.Uri
import android.widget.Toast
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
import lemon.mtl.model.ProjectSort
import lemon.mtl.model.languages
import lemon.mtl.export.ExportFormat
import lemon.mtl.export.ExportImageFormat
import lemon.mtl.ui.components.CountPill
import lemon.mtl.ui.components.DeleteSelectedDialog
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
import lemon.mtl.ui.editor.InferenceSheet
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.editor.ProcessingPanel
import lemon.mtl.domain.ListSelection
import lemon.mtl.domain.ReplaceScope
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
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
    var name by remember { mutableStateOf("") }
    var searchActive by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Project?>(null) }
    var pendingRename by remember { mutableStateOf<Project?>(null) }
    var renameText by remember { mutableStateOf("") }
    var confirmingClose by remember { mutableStateOf(false) }
    var selectedProjects by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedArchived by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedTrash by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showExport by remember { mutableStateOf(false) }
    var showRunSheet by remember { mutableStateOf(false) }
    var confirmingDeleteIds by remember { mutableStateOf<Set<String>?>(null) }
    var confirmingArchiveIds by remember { mutableStateOf<Set<String>?>(null) }
    var selectingProjects by remember { mutableStateOf(false) }
    var showTrash by remember { mutableStateOf(false) }
    var showArchived by remember { mutableStateOf(false) }
    var findReplaceIds by remember { mutableStateOf<Set<String>?>(null) }
    var confirmingFindReplace by remember {
        mutableStateOf<FindReplaceRequest?>(null)
    }
    var confirmingForgetTrash by remember {
        mutableStateOf<List<ProjectRepository.Trashed>?>(null)
    }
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
    val activeProjects = if (searchActive) {
        projects.filter { it.name.contains(searchQuery, ignoreCase = true) }
    } else {
        projects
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
    LaunchedEffect(searchActive, searchQuery, projects, state.archived, state.trash) {
        if (selectedProjects.any { it !in visibleIds }) {
            selectedProjects = selectedProjects intersect visibleIds
        }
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

    // One scroll for the whole screen: the rows are part of the page, so a long
    // list keeps going instead of getting a scroll area of its own (1.244).
    val pageScroll = rememberScrollState()
    val drag = rememberDragSelect(
        itemCount = activeProjects.size,
        selectedIds = selected,
        idAt = { activeProjects.getOrNull(it)?.id },
        onSelection = { selectedProjects = it },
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Projects", style = LemonType.title, color = colors.foreground)
                        Spacer(Modifier.width(8.dp))
                        CountPill((if (searchActive) activeProjects.size else projects.size).toString())
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Open an existing project or create a new project.",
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
                                    showArchived = true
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
                        onValueChange = { name = it },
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
                                    searchActive = false
                                    name = ""
                                    selectedProjects = emptySet()
                                    selectedArchived = emptySet()
                                    selectedTrash = emptySet()
                                } else {
                                    searchActive = true
                                    selectedProjects = emptySet()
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
                                name = ""
                                searchActive = false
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
                            enabled = selected.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                            onClick = { showExport = true },
                        )
                        PrimaryButton(
                            text = "Run...",
                            icon = Icons.Filled.PlayArrow,
                            enabled = selected.isNotEmpty() && state.stages.isNotEmpty(),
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
                    val hasProjects = projects.isNotEmpty()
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
                    if (selected.isNotEmpty()) {
                        Text("${selected.size} selected", style = LemonType.tiny, color = colors.mutedForeground)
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
                                showTrash = true
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                val hasVisible = activeProjects.isNotEmpty() ||
                    archivedMatches.isNotEmpty() || trashMatches.isNotEmpty()
                if (!searchActive && projects.isEmpty()) {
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
                        Text("No projects yet", style = LemonType.body, color = colors.foreground)
                        Text(
                            "Create your first project to start importing pages.",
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
                            "Archived and Recycle bin projects are included in the search.",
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
                        activeProjects.forEachIndexed { index, project ->
                            key(project.id) {
                                // A row's menu acts on the ticked projects only
                                // when this row itself is ticked; otherwise it
                                // acts on this row alone.
                                val selectionMode = project.id in selected
                                val targets = if (selectionMode) selected else setOf(project.id)
                                val targetProjects = projects.filter { it.id in targets }
                                val allTranslated =
                                    targetProjects.isNotEmpty() && targetProjects.all { it.translated }
                                val bringIntoView = remember { BringIntoViewRequester() }
                                val revealed = state.revealProjectId == project.id
                                LaunchedEffect(revealed) {
                                    if (revealed) {
                                        bringIntoView.bringIntoView()
                                        vm.revealHandled()
                                    }
                                }
                                ProjectRow(
                                    project = project,
                                    position = index + 1,
                                    ticked = project.id in selected,
                                    runStatus = state.runIndicators[project.id],
                                    language = project.languages(
                                        settings.sourceLanguage,
                                        settings.targetLanguage,
                                    ).second,
                                    dragModifier = Modifier
                                        .dragSelectItem(drag, index)
                                        .bringIntoViewRequester(bringIntoView),
                                    showLastOpen = settings.projectSort == ProjectSort.LAST_OPEN,
                                    isLast = index == activeProjects.lastIndex &&
                                        archivedMatches.isEmpty() && trashMatches.isEmpty(),
                                    selectionMode = selectionMode,
                                    selectionCount = targets.size,
                                    selectionTranslated = allTranslated,
                                    clickMuted = drag.clickMuted,
                                    onOpen = { if (!drag.clickMuted) onOpen(project) },
                                    onTick = {
                                        if (!drag.clickMuted) {
                                            selectedProjects = if (project.id in selected) {
                                                selected - project.id
                                            } else {
                                                selected + project.id
                                            }
                                        }
                                    },
                                    onDelete = {
                                        val locked = targets.firstOrNull { it in state.readOnlyProjects }
                                        if (locked != null) {
                                            vm.warnReadOnly(locked)
                                        } else if (!selectionMode) {
                                            pendingDelete = project
                                        } else {
                                            confirmingDeleteIds = targets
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
                                            vm.setProjectsTranslated(targets, !allTranslated)
                                        }
                                    },
                                    onArchive = {
                                        val locked = targets.firstOrNull { it in state.readOnlyProjects }
                                        if (locked != null) {
                                            vm.warnReadOnly(locked)
                                        } else if (!selectionMode) {
                                            vm.archiveProject(project)
                                        } else {
                                            confirmingArchiveIds = targets
                                        }
                                    },
                                    onFindReplace = { findReplaceIds = targets },
                                    onDuplicate = { vm.duplicateProject(project) },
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
                                    language = entry.language(settings.sourceLanguage, settings.targetLanguage),
                                    indicator = "Archived",
                                    translated = entry.translated,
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
                                    language = entry.language(settings.sourceLanguage, settings.targetLanguage),
                                    indicator = "Recycle bin",
                                    translated = entry.translated,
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
                                )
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
        SelectRangeDialog(
            title = "Select projects",
            unit = "project",
            total = projects.size,
            selectedCount = projects.count { it.id in selected },
            onAll = { selectedProjects = selected + projects.map { it.id } },
            onNone = { selectedProjects = emptySet() },
            onInvert = { selectedProjects = projects.map { it.id }.toSet() - selected },
            onRange = { positions ->
                val (next, added) = ListSelection.addRange(
                    selected,
                    projects.map { it.id },
                    positions,
                )
                selectedProjects = next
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

    if (showTrash) {
        TrashDialog(
            entries = state.trash,
            defaultSource = settings.sourceLanguage,
            defaultTarget = settings.targetLanguage,
            sort = settings.trashSort,
            onSort = { sort -> vm.updateSettings { it.copy(trashSort = sort) } },
            onRestore = { entries, onRestored -> vm.restoreTrash(entries, onRestored) },
            onForget = { entries, onForgotten -> vm.forgetTrash(entries, onForgotten) },
            onEmpty = vm::emptyTrash,
            onDismiss = {
                showTrash = false
                vm.refreshTrash()
            },
        )
    }

    if (showArchived) {
        ArchivedDialog(
            entries = state.archived,
            defaultSource = settings.sourceLanguage,
            defaultTarget = settings.targetLanguage,
            sort = settings.archiveSort,
            onSort = { sort -> vm.updateSettings { it.copy(archiveSort = sort) } },
            onRestore = { entries, onRestored -> vm.restoreArchived(entries, onRestored) },
            onDismiss = {
                showArchived = false
                vm.refreshArchived()
            },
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
                        "Deleting removes **${literalText(entry.name)}** and all of its pages from this " +
                            "device. This cannot be undone.",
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
            DeleteSelectedDialog(
                title = "Delete ${pluralize(targets.size, "project", "projects")} forever?",
                note = "These folders and all their pages are removed from this device. This cannot be undone.",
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
        val chosen = projects.filter { it.id in selected }
        ProjectExportSheet(
            projectCount = chosen.size,
            pageCount = chosen.sumOf { it.pages.size },
            settings = settings,
            onDismiss = { showExport = false },
            onPickFolder = { folderPicker.launch(null) },
            onResetFolder = onResetExportFolder,
            onExport = { format, imageFormat, quality, includeHistory ->
                onExportProjects(selected, format, imageFormat, quality, includeHistory)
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
            projectCount = selected.size,
            onRun = { vm.runProjects(selected) },
            onRunStage = { stage -> vm.runProjects(selected, stagesOverride = setOf(stage)) },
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
) {
    val colors = LocalLemon.current
    var menuOpen by remember { mutableStateOf(false) }
    val several = ticked && selectionCount > 1
    val many = pluralize(selectionCount, "project", "projects")
    // Archived reads blue and Recycle bin red, so the category is visible at a
    // glance even beside the Translated mark (1.444).
    val indicatorColor = if (indicator == "Archived") colors.info else colors.destructive
    Row(
        modifier = Modifier
            .fillMaxWidth()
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
                    append(pluralize(pages, "page"))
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
    /** How many projects the menu acts on (the ticks or this row alone). */
    selectionCount: Int = 1,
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
            // Delete, Archive, Translated, Find & replace, Duplicate and Rename
            // live here: a row that is read one-handed has no room for more
            // buttons, and the menu is also where the batch jobs live. The popup is anchored to this
            // button alone and opens upward from it - emitted beside the row, a
            // DropdownMenu took the row's start edge and appeared at the far
            // left of the screen.
            val several = selectionMode
            val many = pluralize(selectionCount, "project", "projects")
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
                                    text = { Text("Duplicate", style = LemonType.body, color = colors.foreground) },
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
