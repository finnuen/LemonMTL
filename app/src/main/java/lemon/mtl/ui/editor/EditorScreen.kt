package lemon.mtl.ui.editor

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import lemon.mtl.ui.components.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import lemon.mtl.domain.RunScope
import lemon.mtl.domain.literalText
import lemon.mtl.model.Scope
import lemon.mtl.model.Stage
import lemon.mtl.render.FontProvider
import lemon.mtl.render.PageRenderer
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.PrimaryButton
import lemon.mtl.ui.editor.canvas.CanvasComposite
import lemon.mtl.ui.editor.canvas.CanvasInteraction
import lemon.mtl.ui.editor.canvas.CanvasViewport
import lemon.mtl.ui.editor.canvas.maskOverlay
import lemon.mtl.ui.icons.BroomIcon
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.BackgroundRuns
import lemon.mtl.vm.LemonViewModel
import lemon.mtl.vm.ReadOnlySource
import lemon.mtl.vm.RunStatus
import lemon.mtl.vm.SettingsState
import lemon.mtl.vm.Tool
import lemon.mtl.vm.UiState

/** The title bar and the run bar; the loupe may cover both (1.360). */
internal val BarHeight = 44.dp

@Composable
fun EditorScreen(
    vm: LemonViewModel,
    state: UiState,
    settings: SettingsState,
    version: String,
    onOpenSettings: () -> Unit,
    onRequestCloseProject: () -> Unit,
) {
    val colors = LocalLemon.current
    val context = LocalContext.current
    // A background run is writing this project's pages, or the project is
    // being previewed from Archived / the Recycle bin; the editor is view-only.
    val readOnly = state.project?.id in state.readOnlyProjects || state.openedReadOnly != null
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()

    // Back closes the drawer when it is open; with the drawer shut this
    // handler is disabled and the app root's handler raises the confirmation.
    BackHandler(enabled = drawerState.isOpen) {
        coroutineScope.launch { drawerState.close() }
    }

    var showProperties by remember { mutableStateOf(false) }
    var showProcessing by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    // Held-open cleanup opacity, from the page bar's eye.
    var showCleanupOpacity by remember { mutableStateOf(false) }
    // The brush strip carries the opacity boxes for these two tools, so the
    // eye's floating row steps aside while one of them is in hand (1.173).
    val fillingTool = state.tool == Tool.ERASER || state.tool == Tool.REMOVE
    val cleanupRowOpen = showCleanupOpacity && !fillingTool
    // Temporary mask visibility: the filling tools and the page-bar eye card
    // preview the wash without changing the Properties mask eye (1.432).
    // The paint brush does not preview the mask layer (1.541); it paints the
    // mask data and the wash follows the normal eye/card visibility.
    val maskPreview = cleanupRowOpen || fillingTool

    val page = state.page
    // One viewport per project, not per page: turning the page must keep the
    // zoom the user set (it used to re-fit at 49 % on every page change).
    val viewport = remember(state.project?.id) { CanvasViewport() }
    // A size field's keyboard makes the canvas focus the box, which zooms in.
    // Keep the view the user had and put it back when the field is done, just
    // like the inline editor does; do not leave the page magnified.
    var sizeEditSnapshot by remember { mutableStateOf<CanvasViewport.Snapshot?>(null) }
    LaunchedEffect(state.sizeEditing) {
        if (state.sizeEditing) {
            if (sizeEditSnapshot == null) sizeEditSnapshot = viewport.snapshot()
        } else {
            sizeEditSnapshot?.let { viewport.restore(it) }
            sizeEditSnapshot = null
        }
    }
    val textDefaults = settings.textDefaults
    // The fallback chain the canvas draws with and the crop measures with are
    // the same list; the crop lives in the view model, so ask it rather than
    // reconstructing the chain here.
    val fontChain = vm.fontChain()
    // The size readout is measured with the real face. A download bumps this
    // flow, so the number is recomputed in the same frame the preview redraws.
    @Suppress("UNUSED_VARIABLE")
    val fontRevision by FontProvider.revision.collectAsState()
    // What the bar's Run has to know, from the same rule the sheet and the run
    // itself use: the scope has pages to work on and at least one stage that
    // applies.
    val canRun = RunScope.pageCount(
        project = state.project,
        page = page,
        scope = state.scope,
        selectedPages = state.selectedPages,
        selectedTexts = state.selectedTexts,
    ) > 0 && RunScope.stages(state.scope, state.stages).isNotEmpty()

    // The inline editor's state lives here, not in the canvas: the card is a
    // row under the canvas (so the keyboard cannot cover the zoomed box), and
    // Back, Done and a tap outside all commit the same draft.
    var editingId by remember { mutableStateOf<String?>(null) }
    var editingPageId by remember { mutableStateOf<String?>(null) }
    var editingDraft by remember { mutableStateOf("") }
    var editSnapshot by remember { mutableStateOf<CanvasViewport.Snapshot?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    fun commitDraft() {
        val id = editingId ?: return
        val pageId = editingPageId ?: return
        vm.setTranslationOnPage(pageId, id, editingDraft)
    }

    fun finishEdit() {
        if (editingId == null) return
        commitDraft()
        // The box has its text now, so it can be cut down to it: the editor was
        // opened on the roomy detection frame, and the translation does not        // need that empty space.
        val id = editingId
        val pageId = editingPageId
        if (id != null && pageId != null) vm.tightenTextOnPage(pageId, setOf(id))
        // Put the viewport back where it was before the zoom-in. The canvas
        // re-centres itself once the IME closes and it grows again.
        editSnapshot?.let { viewport.restore(it) }
        editingId = null
        editingPageId = null
        editSnapshot = null
        keyboard?.hide()
    }

    // The card can go away without Done or Back — closing the project, the app,
    // or the editor leaving composition for any reason — and the last keystrokes
    // are only in the draft until the typing debounce. Commit them here.
    DisposableEffect(Unit) {
        onDispose { commitDraft() }
    }

    /**
     * Commit the draft and close the card but keep the zoomed view: the tap
     * went to another text box, and its editor opens in place. The original
     * snapshot survives, so leaving *that* editor returns to the view the user
     * had before the first one opened.
     */
    fun handOffEdit() {
        if (editingId == null) return
        commitDraft()
        // The text of the box being left is settled, so it can be cut to it.
        val id = editingId
        val pageId = editingPageId
        if (id != null && pageId != null) vm.tightenTextOnPage(pageId, setOf(id))
        // Do not clear [editingId] here. The next box's editor replaces it in
        // the same gesture; clearing it in between removes the text field for a
        // frame, which folds the keyboard and reopens it. The keyboard stays up
        // and focus moves with InlineTextEditor's box id.
    }

    BackHandler(enabled = editingId != null) { finishEdit() }

    // Back unwinds what is open before it leaves the project (1.177). The
    // opened text editor, the sheets, the layer menu and the drawer each have
    // a handler of their own. One press per step: the opacity row, then a
    // non-Select tool, then a selected box. Page ticks deliberately do not
    // consume Back: closing the drawer leaves them ticked, and the next press
    // leaves the project.
    BackHandler(
        enabled = editingId == null &&
            !drawerState.isOpen &&
            (cleanupRowOpen || state.tool != Tool.SELECT || state.selectedTexts.isNotEmpty()),
    ) {
        when {
            cleanupRowOpen -> showCleanupOpacity = false
            state.tool != Tool.SELECT -> vm.setTool(Tool.SELECT)
            else -> vm.clearSelection()
        }
    }

    // Losing the selection (tap outside, page change, Properties) ends the
    // edit. A tap on the canvas does this on the press, before the tap is
    // interpreted, so this is the safety net for the other routes.
    LaunchedEffect(state.selectedTexts, editingId) {
        val id = editingId ?: return@LaunchedEffect
        if (id !in state.selectedTexts) finishEdit()
    }

    // The page bar can change the page while the card is open. Commit to the
    // page the text was typed on and cut the box down to that text; the new
    // page's viewport is left alone.
    LaunchedEffect(state.activePageId) {
        if (editingId != null && editingPageId != state.activePageId) {
            val id = editingId
            val pageId = editingPageId
            commitDraft()
            if (id != null && pageId != null) vm.tightenTextOnPage(pageId, setOf(id))
            editingId = null
            editingPageId = null
            editSnapshot = null
        }
    }

    // Live preview: commit a pause in typing, not every keystroke, so the
    // canvas redraws once and undo steps stay whole sentences.
    LaunchedEffect(editingDraft) {
        val id = editingId ?: return@LaunchedEffect
        val pageId = editingPageId ?: return@LaunchedEffect
        delay(320)
        vm.setTranslationOnPage(pageId, id, editingDraft)
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> vm.importUris(uris) }
    val pickPictures = {
        importLauncher.launch(arrayOf("image/*", "application/zip", "application/x-cbz", "*/*"))
    }

    var replaceSinglePageId by remember { mutableStateOf<String?>(null) }
    var replaceBulkPageIds by remember { mutableStateOf<List<String>?>(null) }
    val replaceSingleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val pageId = replaceSinglePageId
        replaceSinglePageId = null
        if (uri != null && pageId != null) vm.prepareReplacePageImage(pageId, uri)
    }
    val replaceBulkLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        val ids = replaceBulkPageIds
        replaceBulkPageIds = null
        if (uris.isNotEmpty() && ids != null) vm.prepareReplacePageImages(ids, uris)
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            // Without a persisted grant the folder stops working after the
            // next launch, and the export would silently fall back.
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            vm.updateSettings { it.copy(exportTreeUri = uri.toString()) }
        }
    }

    // Bitmaps are keyed by page: when the page changes, the state is replaced
    // with null in the same composition, so the canvas can never composite the
    // new page with the previous page's artwork or cleanup overlay while the
    // new bitmap decodes. A new cleanup overlay on the *same* page keeps the
    // old bitmap until the replacement is ready, which avoids flashing the
    // original lettering underneath.
    val sourceState = remember(page?.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(page?.id, page?.imageFile, page?.imageRevision) {
        sourceState.value = withContext(Dispatchers.IO) { page?.let { vm.pageBitmap(it) } }
    }
    val cleanupState = remember(page?.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(page?.id, page?.cleanupFile) {
        cleanupState.value = withContext(Dispatchers.IO) { page?.let { vm.cleanupBitmap(it) } }
    }
    // The Properties mask layer's eye, plus the temporary preview by the filling
    // tools or the page-bar eye card (1.432): built while either is active, and
    // rebuilt when a run writes a new mask, so a re-masked box shows up at once.
    val maskWash = produceState<Bitmap?>(
        initialValue = null,
        page?.maskFile,
        state.showMask,
        maskPreview,
        colors.destructive,
    ) {
        value = withContext(Dispatchers.Default) {
            val current = page
            if ((!state.showMask && !maskPreview) || current == null || current.maskFile == null) {
                null
            } else {
                vm.maskBitmap(current)?.let { mask ->
                    maskOverlay(mask, colors.destructive.toArgb()).also { mask.recycle() }
                }
            }
        }
    }.value

    // A focused input owns the edges: with the text card or a size field up, a
    // sideways swipe near the edge was opening the pages drawer (or Properties)
    // and leaving the box you were typing in (1.312). Both the drawer's own
    // swipe and the 16 dp canvas strips step aside until the field is done.
    val inputFocused = editingId != null || state.sizeEditing

    ModalNavigationDrawer(
        drawerState = drawerState,
        // The drawer opens from the 16 dp edge strip and the title bar's
        // Pages icon, never from a swipe on the page: its own content-wide
        // swipe stole a box drag in the middle of the screen and slid the
        // pages list in (1.321). The gesture is left on only while the drawer
        // is open, where it is the swipe that closes it - and Material's scrim
        // tap stops working when this is false, so it cannot simply be off.
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = colors.titlebar,
                modifier = Modifier.width(304.dp),
            ) {
                PageRailContent(
                    vm = vm,
                    state = state,
                    onImport = {
                        if (readOnly) vm.warnReadOnlyEdit() else pickPictures()
                    },
                    onExport = {
                        coroutineScope.launch {
                            drawerState.close()
                            showExport = true
                        }
                    },
                    onReplaceImage = { pageId ->
                        if (readOnly) {
                            vm.warnReadOnlyEdit()
                        } else {
                            replaceSinglePageId = pageId
                            replaceSingleLauncher.launch(arrayOf("image/*"))
                        }
                    },
                    onReplaceImages = { ids ->
                        if (readOnly) {
                            vm.warnReadOnlyEdit()
                        } else if (ids.isNotEmpty()) {
                            replaceBulkPageIds = ids
                            replaceBulkLauncher.launch(arrayOf("image/*"))
                        }
                    },
                    onClose = { coroutineScope.launch { drawerState.close() } },
                    // Closing the project with the inline editor open commits
                    // the draft first: once the project is closed the view model
                    // no longer holds the page, so a commit after it saves
                    // nothing.
                    onRequestCloseProject = {
                        finishEdit()
                        onRequestCloseProject()
                    },
                    onSettings = {
                        coroutineScope.launch { drawerState.close() }
                        onOpenSettings()
                    },
                )
            }
        },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.canvas)
                // Edge-to-edge (target 36) no longer resizes the window for
                // the IME, so the editor must lift itself; without this the
                // inline text card sits under the keyboard.
                .imePadding(),
        ) {
            TitleBar(
                projectName = state.project?.name ?: "Lemon MTL",
                subtitle = page?.let { current ->
                    // The page's place and its file name, not just the
                    // resolution: "page 9 · 00149 · 1350×1920" says which
                    // page of the chapter is on the canvas and where it came
                    // from. A page with no label (an image with none) drops
                    // that part, not the number.
                    val place = state.project?.pages?.indexOfFirst { it.id == current.id } ?: -1
                    listOfNotNull(
                        (place + 1).takeIf { it > 0 }?.let { "Page $it" },
                        current.label.takeIf { it.isNotBlank() },
                        "${current.width}\u00d7${current.height}",
                    ).joinToString(" \u00b7 ")
                } ?: "Lemon MTL $version",
                canUndo = state.canUndo && editingId == null,
                canRedo = state.canRedo && editingId == null,
                onPages = { coroutineScope.launch { drawerState.open() } },
                onUndo = vm::undo,
                onRedo = vm::redo,
                onProperties = { showProperties = true },
            )

            if (readOnly) {
                // A run's progress (detached, or this session's run when the
                // project was opened while it writes) comes from BackgroundRuns;
                // an archived or Recycle bin preview is a static read-only view
                // with no run controls (1.490).
                val readOnlyPlace = state.openedReadOnly
                var runProgress by remember { mutableStateOf<BackgroundRuns.RunProgress?>(null) }
                val queued = state.runStatus == RunStatus.QUEUED || runProgress?.queued == true
                LaunchedEffect(state.project?.id, readOnly, readOnlyPlace) {
                    if (!readOnly ||
                        (readOnlyPlace != null && readOnlyPlace != ReadOnlySource.RUNNING)
                    ) {
                        runProgress = null
                        return@LaunchedEffect
                    }
                    val id = state.project?.id ?: return@LaunchedEffect
                    while (true) {
                        runProgress = BackgroundRuns.progressFor(id)
                        delay(500)
                    }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(colors.primary.copy(alpha = 0.14f)),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Two lines: the notice, then what it means for the
                        // page. One tiny line read as a footnote beside the
                        // button (1.276).
                        Column(Modifier.weight(1f)) {
                            Text(
                                when (readOnlyPlace) {
                                    ReadOnlySource.ARCHIVED -> "Archived project"
                                    ReadOnlySource.RECYCLE_BIN -> "Project in Recycle bin"
                                    ReadOnlySource.RUNNING, null -> when {
                                        queued -> "In queue"
                                        else -> runProgress?.takeIf { it.pages > 1 }
                                            ?.let { "Run in progress (page ${it.page} of ${it.pages})" }
                                            ?: "Run in progress"
                                    }
                                },
                                style = LemonType.body,
                                color = colors.foreground,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                when (readOnlyPlace) {
                                    ReadOnlySource.ARCHIVED ->
                                        "This project is read-only. Restore it from **Archived** to edit it."
                                    ReadOnlySource.RECYCLE_BIN ->
                                        "This project is read-only. Restore it from the **Recycle bin** to edit it."
                                    ReadOnlySource.RUNNING, null ->
                                        "This project is read-only until the run finishes."
                                },
                                style = LemonType.small,
                                color = colors.mutedForeground,
                            )
                        }
                        if (readOnlyPlace == null || readOnlyPlace == ReadOnlySource.RUNNING) {
                            runProgress?.let { progress ->
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "${(progress.fraction.coerceIn(0f, 1f) * 100).toInt()}%",
                                    style = LemonType.tiny,
                                    color = colors.mutedForeground,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            // A button, not a text link: it is the only way out of a
                            // read-only project, and it sat smaller than the label it
                            // undoes (1.276).
                            Box(
                                Modifier
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.destructive.copy(alpha = 0.85f))
                                    .clickable(
                                        onClick = if (readOnlyPlace == ReadOnlySource.RUNNING) {
                                            vm::requestStopOpenRun
                                        } else {
                                            vm::requestStopBackgroundRun
                                        },
                                    )
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("Stop run", style = LemonType.label, color = Color.White)
                            }
                        }
                    }
                    // The hairline rule a strip row draws, on the banner's own
                    // bottom edge: a run in flight has a progress bar.
                    if (readOnlyPlace == null || readOnlyPlace == ReadOnlySource.RUNNING) {
                        runProgress?.let { progress ->
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(colors.muted),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(progress.fraction.coerceIn(0f, 1f))
                                        .height(2.dp)
                                        .background(colors.primary),
                                )
                            }
                        }
                    }
                }
            }

            RunBar(
                scope = state.scope,
                stages = state.stages,
                canRun = canRun,
                editing = editingId != null,
                runStatus = state.runStatus,
                tool = state.tool,
                // A crossed eye leaves no box to delete: the trash or broom dims
                // with the boxes it can no longer see (1.297, 1.390).
                selectedTexts = if (state.hideAllLayers) emptySet() else state.selectedTexts,
                textsTouchable = !state.hideAllLayers,
                onBroom = {
                    // Broom mode starts on the canvas, not in the inline editor.
                    if (editingId != null) finishEdit()
                    vm.setTool(Tool.BROOM)
                },
                onDeleteSelected = { vm.deleteLayers(state.selectedTexts) },
                onDeleteSelectedWithCleanup = {
                    vm.deleteLayers(state.selectedTexts, withCleanup = true)
                },
                onOpenProcessing = { showProcessing = true },
                onRun = vm::run,
                onPause = vm::pauseOpenRun,
                onResume = vm::resumeOpenRun,
                onStop = vm::requestStopOpenRun,
            )

            Box(Modifier.weight(1f).fillMaxWidth()) {
                // The gesture state and the rendered page are shared with the
                // loupe overlay below, which sits above the activity strip
                // (1.364). A null page gets throwaway instances; the page id
                // replaces them when a page opens.
                val canvasPage = page
                val interaction = remember(canvasPage?.id) { CanvasInteraction() }
                val composite = remember(canvasPage?.id, canvasPage?.width, canvasPage?.height, canvasPage?.imageRevision) {
                    CanvasComposite(canvasPage?.width ?: 1, canvasPage?.height ?: 1)
                }
                if (page == null) {
                    EmptyCanvas(
                        onImport = { if (readOnly) vm.warnReadOnlyEdit() else pickPictures() },
                        onPages = { coroutineScope.launch { drawerState.open() } },
                    )
                } else {
                    EditorCanvas(
                        context = context,
                        state = state,
                        page = page,
                        source = sourceState.value,
                        cleanup = cleanupState.value,
                        fontStack = fontChain,
                        textDefaults = textDefaults,
                        viewport = viewport,
                        interaction = interaction,
                        composite = composite,
                        editingId = editingId,
                        focusId = editingId ?: if (state.sizeEditing) {
                            state.selectedTexts.singleOrNull()
                        } else {
                            null
                        },
                        // The filling tool's cleanup level; the red mask has
                        // its own below (1.347). The strip's two boxes write
                        // them.
                        cleanupOpacity = if (state.tool == Tool.REMOVE) {
                            settings.cleanupOpacityRemove
                        } else {
                            settings.cleanupOpacityEraser
                        },
                        cleanupViewOpacity = settings.cleanupOpacityView,
                        cleanupPreview = cleanupRowOpen,
                        mask = if (state.showMask || maskPreview) maskWash else null,
                        // The remove brush draws the mask at its own level; the
                        // eraser and the Properties eye use the eraser's (1.324).
                        // While the page-bar eye card is open, its Mask box
                        // supplies the view level.
                        maskAlpha = if (state.tool == Tool.REMOVE) {
                            settings.maskOpacityRemove
                        } else if (cleanupRowOpen) {
                            settings.maskOpacityView
                        } else {
                            settings.maskOpacityEraser
                        },
                        onSelect = { id, additive ->
                            // Commit a typed font size before the selection it
                            // belongs to changes. While an inline editor is
                            // open there is no size field, and clearing focus
                            // would fold the keyboard during a box switch.
                            if (editingId == null) focusManager.clearFocus()
                            vm.selectText(id, additive)
                        },
                        onStartEdit = { id ->
                            if (readOnly) {
                                vm.warnReadOnlyEdit()
                            } else {
                                if (editingId == null) focusManager.clearFocus()
                                val current = state.page
                                val layer = current?.text?.firstOrNull { it.id == id }
                                if (current != null && layer != null) {
                                    // Snapshot before the zoom so leaving the
                                    // editor restores the view the user had. A
                                    // hand-off from another box keeps the original
                                    // snapshot, so leaving the second editor still
                                    // returns to that view.
                                    if (editSnapshot == null) editSnapshot = viewport.snapshot()
                                    editingPageId = current.id
                                    editingDraft = layer.translation
                                    editingId = id
                                }
                            }
                        },
                        onHandOffEdit = { handOffEdit() },
                        onSelectMany = { ids ->
                            if (editingId == null) focusManager.clearFocus()
                            vm.selectTexts(ids)
                        },
                        onRestoreSelection = vm::restoreSelection,
                        onHideLayers = { ids -> vm.setLayersVisibility(ids, visible = false) },
                        onDeleteLayer = { id -> vm.deleteLayers(setOf(id)) },
                        onDeleteLayers = { ids -> vm.deleteLayers(ids) },
                        onDeleteLayerWithCleanup = { id ->
                            vm.deleteLayers(setOf(id), withCleanup = true)
                        },
                        onProcessTexts = { ids ->
                            // The menu's Process re-translates the selected
                            // boxes; commit an open editor first so its draft
                            // cannot land over the run's answer.
                            if (editingId != null) finishEdit()
                            vm.processTexts(ids)
                        },
                        onCopyLayers = vm::duplicateLayers,
                        onMoveLayer = { id, dx, dy -> vm.moveLayerBox(id, dx, dy) },
                        onResizeLayer = { id, box -> vm.resizeLayerBox(id, box) },
                        onRotateLayer = { id, angle -> vm.rotateLayer(id, angle) },
                        onCreateText = { box -> vm.addTextLayer(box) },
                        onRemove = { boxes -> vm.removeRegion(boxes) },
                        onPaint = { boxes, erase -> vm.paintStroke(boxes, erase) },
                        onPickColor = { color -> vm.setBrushColor(color) },
                        brushColor = settings.brushColor,
                        brushSize = settings.brushSizeFor(state.tool),
                        showBorders = settings.showTextBorders,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // An overlay, not a row: the strip appearing and disappearing
                // must not resize the canvas or nudge the page.
                ProcessingStrip(
                    entries = state.activity,
                    onStop = vm::requestStop,
                    onPause = vm::pauseRun,
                    onResume = vm::resumeRun,
                    onDismiss = vm::dismissActivity,
                    onUndo = vm::undoActivity,
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                // Above the strip: a glass near the top must cover the
                // activity bar, not sit under it (1.364).
                if (page != null) {
                    CanvasLoupeOverlay(
                        interaction = interaction,
                        composite = composite,
                        viewport = viewport,
                        source = sourceState.value,
                        tool = state.tool,
                        brushColor = settings.brushColor,
                        brushSize = settings.brushSizeFor(state.tool),
                        colors = colors,
                        loupeTopInset = BarHeight * 2f,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // The drawer can be pulled in from the left edge and the
                // Properties sheet from the right, as side bars are.
                // A brush, eraser, remove or picker press takes the canvas
                // wherever it lands - including the 16 dp edge strip - so the
                // swipe is off for those tools: it used to eat the first
                // stroke and open a sidebar instead. The title bar still has
                // both entry points.
                val dragTool = state.tool == Tool.BRUSH || state.tool == Tool.ERASER ||
                    state.tool == Tool.REMOVE || state.tool == Tool.PICKER
                if (!inputFocused && !dragTool) {
                    EdgeSwipe(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .width(16.dp),
                        direction = 1,
                    ) { coroutineScope.launch { drawerState.open() } }
                    EdgeSwipe(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(16.dp),
                        direction = -1,
                    ) { showProperties = true }
                }

                // Over the canvas, not a row in the column: opening the
                // slider must not shorten the canvas and shift the page, the
                // same reason the progress strip floats at the top.
                if (cleanupRowOpen) {
                    CleanupOpacityBar(
                        opacity = settings.cleanupOpacityView,
                        onOpacityChange = { value ->
                            vm.updateSettings { it.copy(cleanupOpacityView = value) }
                        },
                        maskOpacity = settings.maskOpacityView,
                        onMaskOpacity = { value ->
                            // The card previews the wash already; only the
                            // value changes here, and closing the card puts the
                            // Properties eye back in charge.
                            vm.updateSettings { it.copy(maskOpacityView = value) }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }

            // Under the canvas, not over it: the keyboard shrinks the column
            // and the canvas' zoom keeps the edited box in what is left.
            val editingLayer = state.page?.text?.firstOrNull { it.id == editingId }
            if (editingId != null && editingLayer != null) {
                InlineTextEditor(
                    boxId = editingId ?: "",
                    value = editingDraft,
                    source = editingLayer.source,
                    onValueChange = { editingDraft = it },
                    onDone = { finishEdit() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }

            // While typing, the input card is the bottom row: the toolbars are
            // hidden so it sits directly above the keyboard, as a chat box.
            if (editingId == null) {
                val paintTool = state.tool
                if (paintTool == Tool.BRUSH || paintTool == Tool.ERASER ||
                    paintTool == Tool.REMOVE || paintTool == Tool.PICKER
                ) {
                    BrushBar(
                        tool = paintTool,
                        size = settings.brushSizeFor(paintTool),
                        color = settings.brushColor,
                        onSize = vm::setBrushSize,
                        onColor = vm::setBrushColor,
                        cleanupOpacity = if (state.tool == Tool.REMOVE) {
                            settings.cleanupOpacityRemove
                        } else {
                            settings.cleanupOpacityEraser
                        },
                        onCleanupOpacity = { value ->
                            if (state.tool == Tool.REMOVE) {
                                vm.updateSettings { it.copy(cleanupOpacityRemove = value) }
                            } else {
                                vm.updateSettings { it.copy(cleanupOpacityEraser = value) }
                            }
                        },
                        maskOpacity = if (state.tool == Tool.REMOVE) {
                            settings.maskOpacityRemove
                        } else {
                            settings.maskOpacityEraser
                        },
                        onMaskOpacity = { value ->
                            // Stores the level only; the mask stays governed by
                            // the Properties mask eye (1.431).
                            if (state.tool == Tool.REMOVE) {
                                vm.updateSettings { it.copy(maskOpacityRemove = value) }
                            } else {
                                vm.updateSettings { it.copy(maskOpacityEraser = value) }
                            }
                        },
                    )
                }

                val pages = state.project?.pages.orEmpty()
                if (pages.isNotEmpty()) {
                    val pageIndex = pages.indexOfFirst { it.id == state.activePageId }.coerceAtLeast(0)
                    val currentPage = pages.getOrNull(pageIndex)
                    PageNavBar(
                        index = pageIndex,
                        count = pages.size,
                        reviewed = currentPage?.reviewed == true,
                        onMarkReviewed = {
                            currentPage?.let { vm.setPagesReviewed(setOf(it.id), true) }
                        },
                        onSelect = { target -> pages.getOrNull(target)?.let { vm.selectPage(it.id) } },
                        onGoTo = { target ->
                            pages.getOrNull(target)?.let {
                                // Choosing a page by number is a jump: show the
                                // whole page, unlike the next/previous arrows,
                                // which keep the zoom. The flag is honoured by
                                // the canvas once its height has settled - the
                                // dialog's keyboard is still closing, and a fit
                                // against the short canvas put the page at 62 %
                                // instead of the 96 % width fit.
                                viewport.fitRequested = true
                                if (it.id != state.activePageId) {
                                    vm.selectPage(it.id)
                                }
                            }
                        },
                        // Crossing the eye makes every box untouchable, so the
                        // canvas offers no selection controls while it is
                        // crossed - even if Properties selected a layer
                        // (1.297).
                        selectionCount = if (state.hideAllLayers) 0 else state.selectedTexts.size,
                        onNudge = vm::nudgeSelection,
                        onNudgeHeld = vm::nudgeSelectionHeld,
                        rotateStep = settings.rotateStep.toFloat(),
                        onRotate = vm::rotateSelection,
                        onRotateHeld = vm::rotateSelectionHeld,
                        hidden = state.hideAllLayers,
                        onToggleHidden = vm::toggleHideAllLayers,
                        opacityOpen = cleanupRowOpen,
                        // While the eraser or the inpaint brush is in hand the
                        // strip's slider is the one on screen, so the eye's
                        // hold would open a row that is not drawn.
                        onToggleOpacity = {
                            if (!fillingTool) showCleanupOpacity = !showCleanupOpacity
                        },
                        bordersShown = settings.showTextBorders,
                        onToggleBorders = {
                            vm.updateSettings { it.copy(showTextBorders = !it.showTextBorders) }
                        },
                    )
                }

                // A selected textbox swaps the tool row for a size bar; the
                // zoom control stays on the right either way.
                if (state.tool == Tool.SELECT && !state.hideAllLayers &&
                    state.selectedLayers.isNotEmpty()
                ) {
                    val sizeLayer = state.selectedLayers.first()
                    val sizePage = state.page
                    // The size bar shows what the box is drawn at; with no
                    // per-box floor that is the auto-fit result, which may be
                    // fractional. Recomputed on every composition: the fit
                    // follows the box, the text and a font download, and a
                    // remembered readout went stale.
                    val effectiveFontSize = if (sizePage != null) {
                        PageRenderer.fittedFontSize(
                            context,
                            sizePage,
                            sizeLayer,
                            fontChain,
                            textDefaults,
                        )
                    } else {
                        sizeLayer.typography.size
                    }
                    TextSizeBar(
                        typography = sizeLayer.typography,
                        effectiveSize = effectiveFontSize,
                        onStroke = { stroke ->
                            vm.updateTypography { it.copy(strokeWidth = stroke) }
                        },
                        onFontSizeStep = vm::stepFontSize,
                        onStrokeStep = vm::stepStrokeWidth,
                        borderWidthStep = settings.borderWidthStep,
                        onFontSizeCommit = vm::setFontSize,
                        onSizeFocus = { focused ->
                            if (focused) vm.beginSizeEdit() else vm.endSizeEdit()
                        },
                        viewport = viewport,
                    )
                } else {
                    EditorToolbar(
                        tool = state.tool,
                        onTool = vm::setTool,
                        viewport = viewport,
                    )
                }
            }
        }
    }

    if (showProperties) {
        PropertiesSheet(
            vm = vm,
            state = state,
            fontStack = fontChain,
            textDefaults = textDefaults,
            favorites = settings.favoriteFonts,
            borderWidthStep = settings.borderWidthStep,
            onDismiss = { showProperties = false },
        )
    }
    if (showProcessing) {
        InferenceSheet(
            vm = vm,
            state = state,
            settings = settings,
            onRunStage = { stage ->
                showProcessing = false
                vm.runStage(stage)
            },
            onDismiss = { showProcessing = false },
        )
    }
    if (showExport) {
        ExportSheet(
            state = state,
            settings = settings,
            onDismiss = { showExport = false },
            onPickFolder = { folderPicker.launch(null) },
            onResetFolder = { vm.resetExportFolder() },
            onExport = { format, exportScope, imageFormat, quality, includeHistory ->
                showExport = false
                vm.export(format, exportScope, imageFormat, quality, includeHistory)
            },
        )
    }
}
