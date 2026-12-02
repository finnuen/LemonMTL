package lemon.mtl.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import lemon.mtl.model.Languages
import lemon.mtl.ai.Providers
import lemon.mtl.domain.RunScope
import lemon.mtl.model.Scope
import lemon.mtl.model.Stage
import lemon.mtl.ui.components.NoOverscroll
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.components.DropdownField
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.ModelPicker
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.PrimaryButton
import lemon.mtl.ui.components.RadioRow
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.settings.InstructionProfilesDialog
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.LemonViewModel
import lemon.mtl.vm.RunStatus
import lemon.mtl.vm.SettingsState
import lemon.mtl.vm.UiState

/**
 * Processing settings on one scroll: scope, stages (each with its own Run),
 * a Run-selected button, then the translation output.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun InferenceSheet(
    vm: LemonViewModel,
    state: UiState,
    settings: SettingsState,
    onRunStage: (Stage) -> Unit,
    onDismiss: () -> Unit,
    /** The project page's Run: no scope, no per-stage Run, a project-wide label. */
    forProjects: Boolean = false,
    projectCount: Int = 0,
    onRun: (() -> Unit)? = null,
) {
    val colors = LocalLemon.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // A modal sheet measures its content with an unbounded height; cap it so
    // the column can scroll instead of pushing Run off the screen.
    val maxContentHeight = with(LocalDensity.current) {
        (LocalWindowInfo.current.containerSize.height * 0.72f).toDp()
    }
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
    // not part of a textbox run even if it is ticked.
    val detectionAllowed = forProjects || state.scope != Scope.SELECTED_TEXT
    val runnableStages = if (forProjects) state.stages else RunScope.stages(state.scope, state.stages)
    val runActive = state.runStatus == RunStatus.RUNNING || state.runStatus == RunStatus.QUEUED
    // The guidance is a draft with an explicit Save, as in Settings: the
    // profile buttons act on what is on screen, and every way out of the
    // sheet writes it first so a dismissal cannot lose it.
    var instructionsDraft by remember(settings.instructions) {
        mutableStateOf(settings.instructions)
    }
    var showInstructionProfiles by remember { mutableStateOf(false) }
    fun saveInstructions() {
        if (instructionsDraft != settings.instructions) {
            vm.updateSettings { it.copy(instructions = instructionsDraft) }
        }
    }
    fun close() {
        saveInstructions()
        onDismiss()
    }
    val canRun = (forProjects || state.runStatus == RunStatus.IDLE) &&
        pagesForScope > 0 && runnableStages.isNotEmpty()

    ModalBottomSheet(
        onDismissRequest = { close() },
        sheetState = sheetState,
        containerColor = colors.popover,
    ) {
        NoOverscroll {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxContentHeight)
                    .verticalScroll(rememberScrollState())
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
                            Scope.SELECTED_PAGES -> "${state.selectedPages.size} ticked in the rail"
                            Scope.SELECTED_TEXT -> when {
                                state.selectedTexts.isEmpty() -> "Select a text box in Properties"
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
                    StageOption(
                        number = stage.ordinal + 1,
                        label = stage.label,
                        detail = if (stage == Stage.DETECTION && !detectionAllowed) {
                            "Not needed: the text box is already placed."
                        } else {
                            stage.description
                        },
                        selected = stage in state.stages,
                        enabled = detectionAllowed || stage != Stage.DETECTION,
                        runEnabled = (forProjects || !state.running) &&
                            pagesForScope > 0 && (detectionAllowed || stage != Stage.DETECTION),
                        onClick = { vm.toggleStage(stage) },
                        onRun = if (forProjects) null else ({ onRunStage(stage) }),
                    )
                }

                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    text = when {
                        forProjects -> "Run selected stages on ticked projects"
                        runActive -> "Running…"
                        state.runStatus == RunStatus.PAUSED -> "Paused — resume from the run bar"
                        else -> "Run selected stages"
                    },
                    icon = Icons.Filled.PlayArrow,
                    enabled = canRun,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        // The run reads the saved guidance, so a draft typed a
                        // moment ago has to land before the stages start.
                        close()
                        if (forProjects) onRun?.invoke() else vm.run()
                    },
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        forProjects ->
                            "Runs the selected stages on ${pluralize(projectCount, "project")}, in order."
                        state.running -> "A run is in progress."
                        runnableStages.isEmpty() && state.scope == Scope.SELECTED_TEXT ->
                            "Detection is not available for a text box; select OCR, Inpainting or Translation."
                        runnableStages.isEmpty() -> "Select at least one stage."
                        pagesForScope == 0 && state.scope == Scope.SELECTED_TEXT ->
                            "Select a text box on the canvas or in Properties."
                        pagesForScope == 0 -> "The chosen scope has no pages."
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

                FieldLabel("Output")
                Spacer(Modifier.height(6.dp))
                FieldLabel("Target language")
                Spacer(Modifier.height(5.dp))
                DropdownField(
                    value = settings.targetLanguage,
                    options = Languages.TARGETS.map { it to it },
                    modifier = Modifier.fillMaxWidth(),
                    onSelect = { language -> vm.updateSettings { s -> s.copy(targetLanguage = language) } },
                )

                Spacer(Modifier.height(10.dp))
                // Only a service with a key is offered: a provider listed here
                // is one the run can actually reach.
                FieldLabel("Translator")
                Spacer(Modifier.height(5.dp))
                val translators = vm.providersWithKey()
                if (translators.isEmpty()) {
                    Text(
                        "No API key yet. Add one in Settings → Provider.",
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                } else {
                    DropdownField(
                        value = Providers.labelOf(settings.provider, settings.customEndpoints),
                        options = translators.map {
                            it to Providers.labelOf(it, settings.customEndpoints)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        onSelect = { id ->
                            // One provider setting, shared with Settings: switching
                            // here reloads that service's model, list and key.
                            if (id != settings.provider) vm.setProvider(id)
                        },
                    )
                }

                Spacer(Modifier.height(10.dp))
                FieldLabel("Translator model")
                Spacer(Modifier.height(5.dp))
                ModelPicker(
                    value = settings.geminiModel,
                    models = settings.geminiModels,
                    favorites = settings.favoriteModels,
                    modifier = Modifier.fillMaxWidth(),
                    onSelect = { model -> vm.updateSettings { s -> s.copy(geminiModel = model) } },
                    onToggleFavorite = vm::toggleFavoriteModel,
                    onRefresh = { vm.listModels { _, _ -> } },
                )
                Text(
                    "The list comes from the translator chosen above.",
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                    modifier = Modifier.padding(top = 6.dp),
                )

                Spacer(Modifier.height(10.dp))
                FieldLabel("Instructions")
                Spacer(Modifier.height(5.dp))
                // The profiles button names the active one and sits with the
                // Save/New pair, above the field, exactly as in Settings →
                // Translation - one editor, two places to reach it.
                OutlineButton(
                    text = "Instructions profiles: ${settings.instructionProfile}",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        // An empty list means the folder has not been read yet,
                        // not that there are no profiles.
                        vm.refreshInstructionProfiles()
                        showInstructionProfiles = true
                    },
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineButton("Save instructions", Modifier.weight(1f)) {
                        saveInstructions()
                    }
                    // Saves what is typed first, so switching to the blank
                    // profile cannot lose the text on screen.
                    OutlineButton("New profile", Modifier.weight(1f)) {
                        saveInstructions()
                        vm.newInstructionProfile()
                    }
                }
                Spacer(Modifier.height(6.dp))
                LemonTextField(
                    value = instructionsDraft,
                    onValueChange = { instructionsDraft = it },
                    placeholder = "Optional guidance for tone, names, and formatting.",
                    modifier = Modifier.fillMaxWidth(),
                    minHeight = 64,
                )
                Spacer(Modifier.height(28.dp))
            }
        }
    }

    if (showInstructionProfiles) {
        InstructionProfilesDialog(
            profiles = settings.instructionProfiles,
            active = settings.instructionProfile,
            onSelect = { name ->
                // The draft belongs to the profile it was typed in; write it
                // there before the new one loads.
                saveInstructions()
                vm.selectInstructionProfile(name)
            },
            onRename = vm::renameInstructionProfile,
            onDelete = vm::deleteInstructionProfile,
            onDismiss = { showInstructionProfiles = false },
        )
    }
}

@Composable
private fun StageOption(
    number: Int,
    label: String,
    detail: String,
    selected: Boolean,
    enabled: Boolean,
    runEnabled: Boolean,
    onClick: () -> Unit,
    onRun: (() -> Unit)?,
) {
    val colors = LocalLemon.current
    val labelColor = if (enabled) colors.foreground else colors.mutedForeground.copy(alpha = 0.55f)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (selected && enabled) colors.primary.copy(alpha = 0.16f) else colors.foreground.copy(alpha = 0.05f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "$number",
                style = LemonType.tiny,
                color = if (selected && enabled) colors.primary else colors.mutedForeground,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = LemonType.body, color = labelColor)
            Text(detail, style = LemonType.tiny, color = colors.mutedForeground)
        }
        if (selected && enabled) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = colors.primary, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
        }
        // The project page runs everything at once, so its stage rows carry no
        // Run of their own.
        if (onRun != null) {
            OutlineButton("Run", enabled = runEnabled, onClick = { onRun() })
        }
    }
}
