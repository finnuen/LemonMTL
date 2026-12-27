package lemon.mtl.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import lemon.mtl.ui.components.AlertDialog
import lemon.mtl.ui.components.CsvImportPromptDialog
import androidx.compose.material3.Surface
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import lemon.mtl.BuildConfig
import lemon.mtl.domain.BannerSource
import lemon.mtl.domain.BannerState
import lemon.mtl.domain.RenameTarget
import lemon.mtl.export.CsvImportMode
import lemon.mtl.model.ActivityState
import lemon.mtl.ui.editor.EditorScreen
import lemon.mtl.ui.settings.SettingsScreen
import lemon.mtl.ui.settings.SettingsTab
import lemon.mtl.ui.start.AdvancedRenameDialog
import lemon.mtl.ui.start.ArchivedDialogState
import lemon.mtl.ui.start.StartScreen
import lemon.mtl.ui.start.TrashDialogState
import lemon.mtl.ui.theme.LemonTheme
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.ReadOnlySource
import lemon.mtl.vm.Tool
import lemon.mtl.vm.LemonViewModel

/**
 * Root of the UI. [onQuit] ends the process; it is only called from the quit
 * button in the pages drawer, after the view model has saved and stopped the
 * processing service.
 */
@Composable
fun LemonApp(vm: LemonViewModel, onQuit: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settingsState.collectAsStateWithLifecycle()
    val update by vm.update.collectAsStateWithLifecycle()
    var settingsOpen by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf(BannerState()) }
    // Kept here so a read-only project preview leaves the Archived/Recycle bin
    // dialog, entered group, scroll and ticks intact when Back returns (1.492).
    val archivedDialogState = remember { ArchivedDialogState() }
    val trashDialogState = remember { TrashDialogState() }
    // The advanced renamer lives here, above the screens: a CSV opened from
    // another app must reach it even while the editor is showing (1.521).
    var advancedTargets by remember { mutableStateOf<List<RenameTarget>?>(null) }
    var advancedOverrides by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // The project list's field and search mode live here, above the list, so
    // opening a project from a search result and closing it comes back to the
    // same query. Only the field's X ends the search (1.494).
    var listField by remember { mutableStateOf("") }
    var listSearching by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var storageGranted by remember { mutableStateOf(vm.hasStorageAccess()) }

    // The display stays on only while work is actually running, and only when
    // the user asked for it under Settings -> Pipeline. The window flag is
    // released with the work, so the phone sleeps normally afterwards.
    val processActive = state.activity.any {
        it.state == ActivityState.RUNNING || it.state == ActivityState.QUEUED
    }
    val keepScreenOn = settings.keepScreenOn && processActive
    DisposableEffect(keepScreenOn) {
        val window = (context as? Activity)?.window
        if (keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    // "All files access" is granted in system settings; re-check on return and
    // reload the list, which also triggers the one-time migration.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = vm.hasStorageAccess()
                if (granted != storageGranted) {
                    storageGranted = granted
                    // Pull the settings a previous install left beside the
                    // projects before the list is rebuilt.
                    vm.restoreSettings()
                    vm.refreshProjects()
                }
                // An edit of Lemon MTL/Instructions.txt in a text editor applies
                // when the user comes back to the app.
                vm.reloadInstructions()
                // Fonts imported before the grant lived in private storage;
                // copy them out now that they can live beside the projects.
                vm.migrateLocalFonts()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Each field owns only a banner of its own source, and every shown banner
    // has its own identity (1.470-1.472). The timeout closes only its own
    // banner and consumes its Notice by identity, so a stale timer can neither
    // hide a newer banner nor clear a newer notice with the same text. Tapping
    // dismisses the notice identities BannerState tracked, so an undrawn newer
    // notice survives and is shown next.
    LaunchedEffect(state.message) {
        val notice = state.message
        if (notice == null) {
            banner = banner.fieldCleared(BannerSource.MESSAGE)
            return@LaunchedEffect
        }
        val next = banner.show(notice, BannerSource.MESSAGE)
        val shown = next.shown!!
        banner = next
        delay(5_000)
        banner = banner.timeout(shown)
        vm.consumeMessage(notice)
    }
    LaunchedEffect(state.error) {
        val notice = state.error
        if (notice == null) {
            banner = banner.fieldCleared(BannerSource.ERROR)
            return@LaunchedEffect
        }
        val next = banner.show(notice, BannerSource.ERROR)
        val shown = next.shown!!
        banner = next
        delay(6_000)
        banner = banner.timeout(shown)
        vm.consumeError(notice)
    }

    // A CSV opened with the app (1.513): the advanced renamer takes it over.
    // It waits for the project list, which may still be loading when the
    // intent arrives.
    LaunchedEffect(state.renameCsv, state.projects, state.groups) {
        val csv = state.renameCsv ?: return@LaunchedEffect
        val targets =
            state.groups.filter { it.name in csv }.map { RenameTarget(it.name) } +
                state.projects.filter { it.name in csv }.map { RenameTarget(it.name, it.id) }
        if (targets.isEmpty()) {
            if (state.loading) return@LaunchedEffect
            vm.rejectRenameCsv()
            return@LaunchedEffect
        }
        vm.clearRenameCsv()
        advancedOverrides = csv
        advancedTargets = targets
    }

    LemonTheme(settings.theme, settings.palette) {
        val colors = LocalLemon.current
        // Settings draws over the screen and owns Back while it is open: its
        // own handler asks before discarding an unsaved key or instructions.
        androidx.activity.compose.BackHandler(enabled = !settingsOpen && state.project != null) {
            // Leaving a project needs no warning now that the run keeps going
            // and only an explicit Stop ends it.
            vm.closeProject()
        }
        Surface(color = colors.background, modifier = Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding(),
            ) {
                when {
                    state.project != null -> EditorScreen(
                        vm = vm,
                        state = state,
                        settings = settings,
                        version = BuildConfig.VERSION_NAME,
                        onOpenSettings = { settingsOpen = true },
                        onRequestCloseProject = vm::closeProject,
                    )

                    else -> StartScreen(
                        projects = state.projects,
                        settings = settings,
                        vm = vm,
                        state = state,
                        archivedDialogState = archivedDialogState,
                        trashDialogState = trashDialogState,
                        onAdvancedRename = { targets, overrides ->
                            advancedOverrides = overrides
                            advancedTargets = targets
                        },
                        listField = listField,
                        onListFieldChange = { listField = it },
                        listSearching = listSearching,
                        onListSearchingChange = { listSearching = it },
                        onOpen = { vm.openProject(it) },
                        onCreate = { vm.createProject(it) },
                        onImportProject = { uris -> vm.importProject(uris) },
                        onExportProjects = { ids, format, imageFormat, quality, includeHistory ->
                            vm.exportProjects(ids, format, imageFormat, quality, includeHistory)
                        },
                        onExportFolderChosen = { uri ->
                            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            // Without the persisted grant the folder stops
                            // working after the next launch.
                            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
                            vm.updateSettings { it.copy(exportTreeUri = uri.toString()) }
                        },
                        onResetExportFolder = { vm.resetExportFolder() },
                        onDelete = { vm.deleteProject(it) },
                        onDeleteProjects = vm::deleteProjects,
                        onRename = { project, name -> vm.renameProject(project.id, name) },
                        onSettings = { settingsOpen = true },
                        onCloseApp = { vm.shutdown(onQuit) },
                        storageGranted = storageGranted,
                        onGrantAccess = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                            Uri.parse("package:${context.packageName}"),
                                        ),
                                    )
                                }
                            } else {
                                (context as? android.app.Activity)?.requestPermissions(
                                    arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                                    REQUEST_LEGACY_STORAGE,
                                )
                            }
                        },
                        version = BuildConfig.VERSION_NAME,
                        missingModels = state.missingModels,
                        missingModelBytes = state.missingModelBytes,
                        defaultMissingModels = state.defaultMissingModels,
                        defaultMissingBytes = state.defaultMissingBytes,
                        modelDownload = state.modelDownload,
                        modelDownloadLabel = state.modelDownloadLabel,
                        modelFetching = state.modelFetching,
                        modelBannerDismissed = state.modelBannerDismissed,
                        onDownloadDefaults = vm::requestDefaultModelDownload,
                        onUseDefaults = vm::useDefaultModels,
                        onDownloadModels = vm::requestModelDownload,
                        onChooseModels = {
                            // The missing-model banner promises the Pipeline tab.
                            vm.updateSettings { it.copy(settingsTab = SettingsTab.PIPELINE.name) }
                            settingsOpen = true
                        },
                        onCancelModelDownload = vm::cancelModelDownload,
                        onDismissModelBanner = vm::dismissModelBanner,
                    )
                }

                // The advanced renamer sits above every screen, so a CSV
                // opened from another app reaches it even mid-edit (1.521).
                advancedTargets?.let { targets ->
                    AdvancedRenameDialog(
                        targets = targets,
                        overrides = advancedOverrides,
                        onDismiss = {
                            advancedTargets = null
                            advancedOverrides = emptyMap()
                        },
                        onApply = { plan ->
                            vm.renameTargets(plan)
                            advancedTargets = null
                            advancedOverrides = emptyMap()
                        },
                    )
                }

                // Settings sits over the screen rather than replacing it: an
                // open inline editor, its draft and the canvas zoom all survive
                // a trip to Settings, and the project list keeps its ticks.
                if (settingsOpen) {
                    SettingsScreen(
                        vm = vm,
                        settings = settings,
                        update = update,
                        version = BuildConfig.VERSION_NAME,
                        projectName = state.project?.name,
                        textCount = state.project?.pages?.sumOf { it.text.size } ?: 0,
                        // Settings lists the app-wide models, so it counts the
                        // same files the editor's banner does (1.210).
                        missingModels = state.settingsMissingModels,
                        missingModelBytes = state.settingsMissingBytes,
                        missingAllModels = state.missingAllModels,
                        missingAllBytes = state.missingAllBytes,
                        modelDownload = state.modelDownload,
                        modelDownloadLabel = state.modelDownloadLabel,
                        onDownloadModels = vm::requestModelDownload,
                        onDownloadAllModels = vm::requestDownloadAllModels,
                        onCancelModelDownload = vm::cancelModelDownload,
                        onBack = { settingsOpen = false },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Above the editor's own bottom bars, not over them: the page
                // bar and tool row are 52 dp each, and a paint tool adds its
                // 40 dp strip above the page bar. The project list keeps the
                // banner at the very bottom.
                val paintTool = state.tool == Tool.BRUSH || state.tool == Tool.ERASER ||
                    state.tool == Tool.REMOVE || state.tool == Tool.PICKER
                val bannerLift = when {
                    state.project == null -> 12.dp
                    paintTool -> 156.dp
                    else -> 116.dp
                }
                AnimatedVisibility(
                    visible = banner.shown != null,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 12.dp, end = 12.dp, bottom = bannerLift),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.popover)
                            .clickable {
                                val expectedMessage = banner.latestMessage
                                val expectedError = banner.latestError
                                banner = banner.dismiss()
                                vm.dismissNotices(expectedMessage, expectedError)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        // A failure can carry its cause on a second line; it is
                        // shown smaller under the headline (1.249).
                        val lines = banner.shown?.text.orEmpty().split('\n', limit = 2)
                        Column {
                            Text(lines[0], style = LemonType.body, color = colors.foreground)
                            if (lines.size > 1 && lines[1].isNotBlank()) {
                                Text(
                                    lines[1],
                                    style = LemonType.small,
                                    color = colors.mutedForeground,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (state.readOnlyPrompt) {
            AlertDialog(
                onDismissRequest = vm::dismissReadOnlyPrompt,
                title = { Text("Read-only project", style = LemonType.heading) },
                text = {
                    Text(
                        when (state.openedReadOnly) {
                            ReadOnlySource.ARCHIVED ->
                                "This project is in **Archived**. You can browse its pages and text, " +
                                    "but editing is disabled. Restore the project to the project list to edit it."
                            ReadOnlySource.RECYCLE_BIN ->
                                "This project is in the **Recycle bin**. You can browse its pages and text, " +
                                    "but editing is disabled. Restore the project to the project list to edit it."
                            ReadOnlySource.RUNNING, null ->
                                "This project is still being processed in the background. Editing is " +
                                    "disabled until the run finishes; use **Stop run** in the banner if you " +
                                    "want to edit now. Other projects stay editable."
                        },
                        style = LemonType.body,
                    )
                },
                confirmButton = {
                    TextButton(onClick = vm::dismissReadOnlyPrompt) {
                        Text("OK", color = colors.primary)
                    }
                },
                containerColor = colors.popover,
            )
        }
        if (state.switchProfilePrompt != null) {
            AlertDialog(
                onDismissRequest = vm::dismissSwitchProfilePrompt,
                title = { Text("Switch profile anyway?", style = LemonType.heading) },
                text = {
                    Text(
                        "The **This project** guidance could not be saved to the **Recycle bin**. " +
                            "Switching will lose that guidance. Copy the instructions first if you " +
                            "want to keep them, or switch anyway.",
                        style = LemonType.body,
                    )
                },
                dismissButton = {
                    TextButton(onClick = vm::confirmSwitchProfilePrompt) {
                        Text("Switch anyway", color = colors.destructive)
                    }
                },
                confirmButton = {
                    TextButton(onClick = vm::dismissSwitchProfilePrompt) { Text("Cancel") }
                },
                containerColor = colors.popover,
            )
        }
        if (state.stopPrompt != null) {
            // A run left behind by a swiped task cannot be paused from the
            // read-only project, so its Stop does not suggest pausing (1.278).
            val detached = state.stopPrompt == LemonViewModel.STOP_PROMPT_BACKGROUND
            AlertDialog(
                onDismissRequest = vm::dismissStopPrompt,
                title = { Text("Stop processing?", style = LemonType.heading) },
                text = {
                    Text(
                        if (detached) {
                            "Pages already finished are kept. A stopped run cannot be resumed."
                        } else {
                            "Pages already finished are kept. A stopped run cannot be resumed — " +
                                "pause the run instead if you want to finish later."
                        },
                        style = LemonType.body,
                    )
                },
                dismissButton = {
                    TextButton(onClick = vm::confirmStop) {
                        Text("Stop", color = colors.destructive)
                    }
                },
                confirmButton = {
                    TextButton(onClick = vm::dismissStopPrompt) { Text("Cancel") }
                },
                containerColor = colors.popover,
            )
        }
        update.available?.let { available ->
            UpdatePrompt(
                update = update,
                currentVersion = BuildConfig.VERSION_NAME,
                onIgnore = vm::ignoreUpdate,
                onOpenPage = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(available.downloadUrl)),
                        )
                    }
                },
                onInstall = vm::downloadAndInstallUpdate,
                onLater = vm::dismissUpdate,
            )
        }
        if (state.modelPrompt) {
            AlertDialog(
                onDismissRequest = vm::dismissModelPrompt,
                title = { Text("Download over mobile data?", style = LemonType.heading) },
                text = {
                    Text(
                        "The missing models take ${lemon.mtl.model.ModelLibrary.sizeLabel(state.missingModelBytes)}, " +
                            "and this connection looks metered. You can keep editing and download the " +
                            "models later on Wi-Fi.",
                        style = LemonType.body,
                    )
                },
                dismissButton = {
                    TextButton(onClick = vm::confirmModelPrompt) {
                        Text("Download", color = colors.primary)
                    }
                },
                confirmButton = {
                    TextButton(onClick = vm::dismissModelPrompt) {
                        Text("Not now", color = colors.mutedForeground)
                    }
                },
                containerColor = colors.popover,
            )
        }
        state.csvImportPrompt?.let { prompt ->
            CsvImportPromptDialog(
                projectNames = prompt.projectNames,
                onFillEmpty = { vm.resolveCsvImportPrompt(CsvImportMode.FILL_EMPTY) },
                onOverwrite = { vm.resolveCsvImportPrompt(CsvImportMode.OVERWRITE) },
                onDismiss = { vm.resolveCsvImportPrompt(null) },
            )
        }
    }
}

private const val REQUEST_LEGACY_STORAGE = 43
