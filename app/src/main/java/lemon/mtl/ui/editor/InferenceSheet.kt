package lemon.mtl.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import lemon.mtl.ui.components.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import lemon.mtl.ai.ModelChoice
import lemon.mtl.ai.StageModels
import lemon.mtl.model.GuidanceSource
import lemon.mtl.model.Languages
import lemon.mtl.model.ModelLibrary
import lemon.mtl.model.RunChoices
import lemon.mtl.ai.Providers
import lemon.mtl.domain.RunScope
import lemon.mtl.domain.Untitled
import lemon.mtl.model.Scope
import lemon.mtl.model.Stage
import lemon.mtl.ui.components.NoOverscroll
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.components.DropUpStartOrDownPosition
import lemon.mtl.ui.components.DropUpPosition
import lemon.mtl.ui.components.DropdownField
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.ModelPicker
import lemon.mtl.ui.components.PrimaryButton
import lemon.mtl.ui.components.RadioRow
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.settings.InstructionProfilesDialog
import lemon.mtl.ui.settings.InstructionsEditor
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.LemonViewModel
import lemon.mtl.vm.RunStatus
import lemon.mtl.vm.SettingsState
import lemon.mtl.vm.UiState

/**
 * Processing settings on one scroll: scope, the chapter's stages (each with its
 * own Run), the chapter's languages and guidance, the app's stage models and
 * provider, a Run-selected button, then the translation output.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun InferenceSheet(
    vm: LemonViewModel,
    state: UiState,
    settings: SettingsState,
    onRunStage: (Stage) -> Unit,
    onDismiss: () -> Unit,
    /**
     * The project list's batch sheet: no scope, a project-wide label, and each
     * stage's Run acts on the ticked projects.
     */
    forProjects: Boolean = false,
    projectCount: Int = 0,
    onRun: (() -> Unit)? = null,
) {
    val colors = LocalLemon.current
    // The open project's language pair, guidance and stage ticks; the models
    // are Settings (1.210/1.212). The batch sheet has no project, so it reads
    // the defaults.
    val run = state.project?.let { vm.effectiveRun(it) }
    // The profile the guidance belongs to, derived from the same rule the run
    // uses (1.194): the chapter's own profile, "This project" for text no
    // profile holds, or Settings' active one. A deleted profile therefore
    // cannot leave the label naming one source and the field showing another.
    val choices = state.project?.run ?: RunChoices.EMPTY
    val profileKnown = choices.instructionsProfile.isNotBlank() &&
        choices.instructionsProfile in settings.instructionProfiles
    val projectProfile = when (choices.guidanceSource(profileKnown)) {
        GuidanceSource.PROFILE -> choices.instructionsProfile
        // An own text that is blank is the explicit `None` choice (1.573).
        GuidanceSource.OWN -> if (state.project?.instructions.orEmpty().isBlank()) "" else "This project"
        GuidanceSource.NONE -> ""
        GuidanceSource.SETTINGS -> settings.instructionProfile
    }
    // Guidance the chapter holds itself, with no file behind it: picking another
    // profile warns before dropping it, now that the copy action is gone (1.330).
    // Only the primary text counts: a `None` primary with a live secondary has
    // non-blank combined instructions but no own primary guidance (1.574).
    val ownGuidance = run != null &&
        run.guidanceSource == GuidanceSource.OWN &&
        run.primaryInstructions.isNotBlank()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // A modal sheet measures its content with an unbounded height; cap it so
    // the column can scroll instead of pushing Run off the screen.
    val maxContentHeight = with(LocalDensity.current) {
        (LocalWindowInfo.current.containerSize.height * 0.72f).toDp()
    }
    val sheetScroll = rememberScrollState()
    val pagesForScope = if (forProjects) {
        projectCount
    } else {
        RunScope.pageCount(
            project = state.project,
            page = state.page,
            scope = state.scope,
            selectedPages = state.selectedPages,
            selectedTexts = state.selectedTexts,
        )
    }
    // Detection places boxes, and a textbox scope already has one, so it is
    // not part of a textbox run even if it is ticked. Masking is: it re-masks
    // just the selected boxes, inside the page's stored mask.
    val detectionAllowed = forProjects || state.scope != Scope.SELECTED_TEXT
    fun choicesFor(stage: Stage): List<ModelChoice> = when (stage) {
        Stage.DETECTION -> StageModels.DETECTORS
        Stage.MASKING -> StageModels.MASKERS
        Stage.OCR -> StageModels.OCRS
        Stage.INPAINTING -> StageModels.INPAINTERS
        Stage.TRANSLATION -> emptyList()
    }
    fun selectedModelId(stage: Stage): String = when (stage) {
        // Resolve the stored id through the catalogue: an older install can
        // hold a legacy id (or an empty one), and the tick must land on the
        // model the run actually uses, which is the resolved default.
        Stage.DETECTION -> StageModels.detector(settings.detectorModel).id
        Stage.MASKING -> StageModels.masker(settings.maskModel).id
        Stage.OCR -> StageModels.ocr(settings.ocrModel).id
        Stage.INPAINTING -> StageModels.inpaint(settings.inpaintModel).id
        Stage.TRANSLATION -> ""
    }
    /** The stage's models that are on the phone, plus the selected one. */
    fun downloadedChoices(stage: Stage): List<ModelChoice> {
        val all = choicesFor(stage)
        if (all.isEmpty()) return emptyList()
        val downloaded = all.filter { choice ->
            choice.files.isEmpty() || choice.files.all { ModelLibrary.fileFor(it) != null }
        }
        val current = all.firstOrNull { it.id == selectedModelId(stage) }
        return if (current != null && current !in downloaded) downloaded + current else downloaded
    }
    /**
     * The bubble models on the phone, plus the selected one (1.225). "From the
     * detector" has no files, so it is always listed; the bubble pass is part
     * of detection, not a stage, which is why it sits in detection's drop-up.
     */
    fun downloadedBubbleChoices(): List<ModelChoice> {
        val all = StageModels.BUBBLE_DETECTORS
        val downloaded = all.filter { choice ->
            choice.files.isEmpty() || choice.files.all { ModelLibrary.fileFor(it) != null }
        }
        val current = all.firstOrNull { it.id == settings.bubbleModel }
        return if (current != null && current !in downloaded) downloaded + current else downloaded
    }
    fun pickBubble(choice: ModelChoice) {
        // The bubble model is one choice for the app, like the stage models.
        vm.updateSettings { settings -> settings.copy(bubbleModel = choice.id) }
    }
    fun pickModel(stage: Stage, choice: ModelChoice) {
        // One model per stage for the app (1.210), like the translator: a
        // change here is the change in Settings → Pipeline.
        vm.updateSettings { settings ->
            when (stage) {
                Stage.DETECTION -> settings.copy(detectorModel = choice.id)
                Stage.MASKING -> settings.copy(maskModel = choice.id)
                Stage.OCR -> settings.copy(ocrModel = choice.id)
                Stage.INPAINTING -> settings.copy(inpaintModel = choice.id)
                Stage.TRANSLATION -> settings
            }
        }
    }
    val runnableStages = if (forProjects) state.stages else RunScope.stages(state.scope, state.stages)
    val runActive = state.runStatus == RunStatus.RUNNING || state.runStatus == RunStatus.QUEUED
    var showInstructionProfiles by remember { mutableStateOf(false) }
    // A run from the project list runs on several projects and records an undo
    // entry per project; the button asks before it starts (1.333, 1.449).
    var confirmingBatchRun by remember { mutableStateOf(false) }
    var confirmingBatchStage by remember { mutableStateOf<Stage?>(null) }
    // Which button opened the profiles window: 0 is the chapter's primary, 1
    // its second (1.329). The window returns the pick to that slot.
    var pickingSlot by remember { mutableStateOf(0) }
    // The second profile the chapter names, when its file is still here and it
    // is not the profile the primary already shows.
    val secondProfile = choices.instructionsProfile2.takeIf {
        it.isNotBlank() &&
            it != choices.instructionsProfile &&
            it != projectProfile &&
            it in settings.instructionProfiles
    }.orEmpty()
    // What the editor shows: the profile the button names. When the chapter
    // follows Settings that profile is Settings' active one (1.411). The two
    // slots are shown apart (1.329); what a run sends is their join.
    val shownInstructions = run?.primaryInstructions ?: settings.instructions
    val shownSecond = if (secondProfile.isBlank()) "" else run?.secondaryInstructions.orEmpty()
    // The editor keeps its own draft; this mirror exists only so a Run can save
    // it first. It is read in the click handlers, never during composition, so a
    // keystroke does not recompose the sheet. Keyed on the guidance source, so a
    // deleted profile or a new one reseeds it (1.194).
    val instructionsDraft = remember(projectProfile, state.project?.id) {
        mutableStateOf(shownInstructions)
    }
    val secondDraft = remember(secondProfile, state.project?.id) {
        mutableStateOf(shownSecond)
    }
    fun saveInstructions(text: String) {
        if (state.project != null) {
            vm.setProjectInstructions(text)
        } else {
            vm.updateSettings { it.copy(instructions = text) }
        }
    }
    fun saveSecondInstructions(text: String) {
        if (state.project != null) vm.setProjectSecondInstructions(text)
    }
    fun flushInstructions() {
        if (instructionsDraft.value != shownInstructions) saveInstructions(instructionsDraft.value)
        if (secondProfile.isNotBlank() && secondDraft.value != shownSecond) {
            saveSecondInstructions(secondDraft.value)
        }
    }
    val canRun = (forProjects || state.runStatus == RunStatus.IDLE) &&
        pagesForScope > 0 && runnableStages.isNotEmpty()

    ModalBottomSheet(
        onDismissRequest = {
            flushInstructions()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = colors.popover,
    ) {
        NoOverscroll {
            Column(
                Modifier
                    .fillMaxWidth()
                    .scrollIndicator(sheetScroll)
                    .heightIn(max = maxContentHeight)
                    .verticalScroll(sheetScroll)
                    .padding(horizontal = 16.dp),
            ) {
                Text("Processing", style = LemonType.heading, color = colors.foreground)
                if (forProjects) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Runs the selected stages on every ticked project, in order.",
                        style = LemonType.small,
                        color = colors.mutedForeground,
                    )
                }
                Spacer(Modifier.height(12.dp))

                if (!forProjects) {
                    FieldLabel("Scope")
                    Spacer(Modifier.height(4.dp))
                    Scope.values().forEach { option ->
                        val detail = when (option) {
                            Scope.SELECTED_PAGES ->
                                "${pluralize(state.selectedPages.size, "page", "pages")} ticked in the pages rail"
                            Scope.SELECTED_TEXT -> when {
                                state.selectedTexts.isEmpty() -> "Select a text box in **Properties**."
                                else -> "${pluralize(state.selectedTexts.size, "text box", "text boxes")} selected"
                            }
                            else -> option.description
                        }
                        val enabled = when (option) {
                            Scope.SELECTED_PAGES -> state.selectedPages.isNotEmpty()
                            Scope.SELECTED_TEXT -> state.page != null && state.selectedTexts.isNotEmpty()
                            else -> true
                        }
                        RadioRow(
                            label = option.label,
                            detail = detail,
                            selected = state.scope == option,
                            enabled = enabled,
                            onClick = { vm.setScope(option) },
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Divider()
                    Spacer(Modifier.height(10.dp))
                }

                FieldLabel("Stages")
                Spacer(Modifier.height(4.dp))
                Stage.values().forEach { stage ->
                    val allowed = when (stage) {
                        Stage.DETECTION -> detectionAllowed
                        else -> true
                    }
                    StageOption(
                        number = stage.ordinal + 1,
                        label = stage.label,
                        detail = when {
                            stage == Stage.DETECTION && !allowed ->
                                "Not needed: the text box is already placed."
                            stage == Stage.MASKING && state.scope == Scope.SELECTED_TEXT ->
                                "Masks the selected text boxes again; the fill uses that mask."
                            else -> stage.description
                        },
                        selected = stage in state.stages,
                        enabled = allowed,
                        runEnabled = (forProjects || !state.running) &&
                            pagesForScope > 0 && allowed,
                        models = downloadedChoices(stage),
                        selectedModel = selectedModelId(stage),
                        sectionLabel = when (stage) {
                            Stage.DETECTION -> "Text detector"
                            Stage.MASKING -> "Masking model"
                            Stage.OCR -> "OCR model"
                            Stage.INPAINTING -> "Inpainting model"
                            Stage.TRANSLATION -> "Model"
                        },
                        onPickModel = { choice -> pickModel(stage, choice) },
                        // The bubble pass belongs to detection, so its models
                        // live in detection's drop-up, under a divider (1.225).
                        bubbleModels = if (stage == Stage.DETECTION) {
                            downloadedBubbleChoices()
                        } else {
                            emptyList()
                        },
                        bubbleSelected = StageModels.bubble(settings.bubbleModel).id,
                        onPickBubble = { choice -> pickBubble(choice) },
                        onClick = { vm.toggleStage(stage) },
                        // The masking drop-up carries the run's mask dilation,
                        // under its models.
                        footer = if (stage == Stage.MASKING && !forProjects) {
                            { MaskDilationRuns(vm, settings) }
                        } else {
                            null
                        },
                        onRun = if (forProjects) {
                            ({
                                confirmingBatchStage = stage
                                confirmingBatchRun = true
                            })
                        } else {
                            ({
                                // The run reads `settings.instructions`; a draft
                                // typed a moment ago must land before it does.
                                flushInstructions()
                                onRunStage(stage)
                            })
                        },
                    )
                }

                Spacer(Modifier.height(12.dp))
                if (forProjects) {
                    Text(
                        "Run can be undone, but per project not all at once.",
                        style = LemonType.tiny,
                        color = colors.info,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                PrimaryButton(
                    text = when {
                        forProjects -> "Run selected stages on ticked projects"
                        runActive -> "Running…"
                        state.runStatus == RunStatus.PAUSED -> "Paused — tap **Resume** on the run bar"
                        else -> "Run selected stages"
                    },
                    icon = Icons.Filled.PlayArrow,
                    enabled = canRun,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (forProjects) {
                            // The list's run touches every ticked project and
                            // records one undo step per project, so the tap
                            // opens a confirmation instead of starting it.
                            confirmingBatchStage = null
                            confirmingBatchRun = true
                        } else {
                            // The translation request reads `settings.instructions`;
                            // save what is on screen before the first page goes out.
                            flushInstructions()
                            onDismiss()
                            vm.run()
                        }
                    },
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        forProjects ->
                            "Runs the selected stages on ${pluralize(projectCount, "project")}, in order."
                        state.running -> "A run is already in progress."
                        runnableStages.isEmpty() && state.scope == Scope.SELECTED_TEXT ->
                            "Detection is not available for a text box. Select **Masking**, **OCR**, **Inpainting**, or **Translation**."
                        runnableStages.isEmpty() -> "Select at least one stage."
                        pagesForScope == 0 && state.scope == Scope.SELECTED_TEXT ->
                            "Select a text box on the canvas or in **Properties**."
                        pagesForScope == 0 -> "No pages match the selected scope."
                        state.scope == Scope.SELECTED_TEXT ->
                            "Runs the selected stages on " +
                                "${pluralize(state.selectedTexts.size, "text box", "text boxes")}."
                        else -> "Runs the selected stages on ${pluralize(pagesForScope, "page")}."
                    },
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                )

                Spacer(Modifier.height(14.dp))
                Divider()
                Spacer(Modifier.height(10.dp))

                FieldLabel("Translation output")
                Spacer(Modifier.height(6.dp))
                if (forProjects) {
                    // Each project brings its own languages and guidance; these
                    // stage ticks and the Settings models apply to the batch
                    // (1.212).
                    Text(
                        "Each project uses its own languages and instructions.",
                        style = LemonType.small,
                        color = colors.mutedForeground,
                    )
                    Spacer(Modifier.height(10.dp))
                    ProviderAndModelFields(vm, settings)
                } else {
                // The pair belongs to the chapter (1.193): the source follows
                // Settings until this sheet names one, the target is its own.
                FieldLabel("Source language")
                Spacer(Modifier.height(5.dp))
                DropdownField(
                    value = run?.sourceLanguage ?: settings.sourceLanguage,
                    options = Languages.SOURCES.map { it to it },
                    modifier = Modifier.fillMaxWidth(),
                    onSelect = { language -> vm.setProjectSourceLanguage(language) },
                )

                Spacer(Modifier.height(10.dp))
                FieldLabel("Target language")
                Spacer(Modifier.height(5.dp))
                DropdownField(
                    value = run?.targetLanguage ?: settings.targetLanguage,
                    options = Languages.TARGETS.map { it to it },
                    modifier = Modifier.fillMaxWidth(),
                    onSelect = { language -> vm.setProjectLanguage(language) },
                )

                Spacer(Modifier.height(10.dp))
                ProviderAndModelFields(vm, settings)
                FieldLabel("Instructions")
                Spacer(Modifier.height(5.dp))
                // The same editor as Settings → Translation: profile button,
                // then a field that saves itself a second after typing stops.
                // The text and the label come from the same rule (1.194).
                InstructionsEditor(
                    profile = projectProfile,
                    instructions = shownInstructions,
                    onSave = { text -> saveInstructions(text) },
                    onOpenProfiles = {
                        // An empty list means the folder has not been read yet,
                        // not that there are no profiles.
                        pickingSlot = 0
                        vm.refreshInstructionProfiles()
                        showInstructionProfiles = true
                    },
                    minHeight = 64,
                    onDraftChange = { instructionsDraft.value = it },
                    pendingImports = settings.instructionImportPending,
                    onRetryImports = vm::retryInstructionImports,
                    onAppear = vm::reloadInstructions,
                    // The chapter's second slot, one field per profile (1.329).
                    secondProfile = secondProfile,
                    secondInstructions = shownSecond,
                    onSaveSecond = { text -> saveSecondInstructions(text) },
                    onOpenSecondProfiles = {
                        pickingSlot = 1
                        vm.refreshInstructionProfiles()
                        showInstructionProfiles = true
                    },
                    onSecondDraftChange = { secondDraft.value = it },
                )
                }
                Spacer(Modifier.height(28.dp))
            }
        }
    }

    if (confirmingBatchRun) {
        val batchStage = confirmingBatchStage
        AlertDialog(
            onDismissRequest = {
                confirmingBatchRun = false
                confirmingBatchStage = null
            },
            title = {
                Text(
                    if (batchStage != null) {
                        "Run ${batchStage.label} on ${pluralize(projectCount, "project")}?"
                    } else {
                        "Run on ${pluralize(projectCount, "project")}?"
                    },
                    style = LemonType.heading,
                )
            },
            text = {
                Text(
                    if (batchStage != null) {
                        "**${batchStage.label}** runs on every ticked project, in order. " +
                            "Each changed project keeps its own Undo step for the run."
                    } else {
                        "The selected stages run on every ticked project, in order. " +
                            "Each changed project keeps its own Undo step for the run."
                    },
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        confirmingBatchRun = false
                        confirmingBatchStage = null
                        // The batch sheet has no editor, but a run still reads
                        // Settings' guidance; the flush keeps this path the same
                        // as the single-project sheet (1.333).
                        flushInstructions()
                        onDismiss()
                        if (batchStage != null) onRunStage(batchStage) else onRun?.invoke()
                    },
                ) { Text("Run", color = colors.primary) }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmingBatchRun = false
                    confirmingBatchStage = null
                }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    if (showInstructionProfiles) {
        InstructionProfilesDialog(
            profiles = settings.instructionProfiles,
            profilesLoaded = settings.instructionProfilesLoaded,
            trashSort = settings.instructionTrashSort,
            onSortTrash = { sort -> vm.updateSettings { it.copy(instructionTrashSort = sort) } },
            // The slot that opened the window is the one a row switches.
            active = if (pickingSlot == 1) secondProfile else projectProfile,
            // The heading names the slot, so the window cannot be mistaken for
            // the other one (1.329).
            title = if (pickingSlot == 1) {
                "Secondary instructions profile"
            } else {
                "Primary instructions profile"
            },
            wordCounts = settings.instructionWords,
            created = settings.instructionCreated,
            sort = settings.instructionSort,
            onSort = { sort -> vm.updateSettings { it.copy(instructionSort = sort) } },
            onSelect = { name ->
                if (pickingSlot == 1) {
                    vm.selectProjectInstructionProfile2(name)
                } else {
                    vm.selectProjectInstructionProfile(name)
                }
            },
            onNone = {
                if (pickingSlot == 1) {
                    vm.selectProjectInstructionProfile2("")
                } else {
                    vm.selectProjectInstructionProfile("")
                }
            },
            onRename = vm::renameInstructionProfile,
            onDelete = vm::deleteInstructionProfiles,
            // A new profile lands in the slot whose window was opened: the
            // primary replaces itself and keeps the second, the secondary is
            // added beside the primary, which stays as it was (1.334).
            onNew = { name ->
                if (state.project != null) {
                    vm.newProjectInstructionProfile(name, secondary = pickingSlot == 1)
                } else {
                    vm.newInstructionProfile(name)
                }
            },
            newProfileName = Untitled.profileName(
                settings.untitledProfileCounter,
                settings.instructionProfiles,
            ),
            ownGuidanceName = state.project?.name.orEmpty(),
            ownGuidance = ownGuidance && pickingSlot == 0,
            pendingImports = settings.instructionImportPending,
            importsDismissed = settings.instructionImportDismissed,
            onRetryImports = vm::retryInstructionImports,
            onDismissImports = vm::dismissInstructionImports,
            trash = settings.instructionTrash,
            onRefreshTrash = vm::refreshInstructionTrash,
            onRestoreTrash = vm::restoreInstructionProfiles,
            onForgetTrash = vm::forgetInstructionProfiles,
            onEmptyTrash = vm::emptyInstructionTrash,
            onDismiss = { showInstructionProfiles = false },
        )
    }
}
