package lemon.mtl.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import lemon.mtl.domain.pluralize
import lemon.mtl.domain.textBoxLabel
import lemon.mtl.model.TextRole
import lemon.mtl.ui.components.CommitTextField
import lemon.mtl.ui.components.DeleteSelectedDialog
import lemon.mtl.ui.components.NoOverscroll
import lemon.mtl.ui.components.StepButton
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.LemonViewModel
import lemon.mtl.vm.UiState

/**
 * Bottom sheet holding koharu's right-hand panel: type controls for the
 * selected layers above, the layer stack below, on one scroll.
 *
 * The sheet is sized by its content, like any other bottom sheet; the type
 * block is deliberately compact ([TextProperties]) so it rarely has to scroll
 * far to reach the layer list.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PropertiesSheet(
    vm: LemonViewModel,
    state: UiState,
    fontStack: List<String>,
    favorites: Set<String> = emptySet(),
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Cap the scroll area so a long layer list cannot push the sheet to the
    // status bar; the sheet is as tall as its content below that. The window
    // container size, not Configuration.screenHeightDp (lint's preference).
    val windowHeight = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.height.toDp()
    }
    val maxSheetHeight = windowHeight * 0.72f
    val page = state.page
    val selected = state.selectedLayers
    val primary = selected.firstOrNull()
    val layers = page?.text.orEmpty()
    var textExpanded by remember { mutableStateOf(true) }
    /** Which layers the header's trash is about to delete, or null when idle. */
    var deletingLayers by remember { mutableStateOf<Set<String>?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.popover,
    ) {
        NoOverscroll {
            Column(
                Modifier
                    .padding(horizontal = 16.dp)
                    .heightIn(max = maxSheetHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Properties", style = LemonType.heading, color = colors.foreground)
                    Spacer(Modifier.weight(1f))
                    GhostIconButton(
                        Icons.Filled.Close,
                        "Close properties",
                        size = 30,
                        tint = colors.mutedForeground,
                        onClick = onDismiss,
                    )
                }
                Spacer(Modifier.height(8.dp))

                // ---- type -----------------------------------------------------
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.TextFields,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Type", style = LemonType.label, color = colors.foreground)
                    Spacer(Modifier.weight(1f))
                    Text(
                        when {
                            selected.isEmpty() -> "no layer"
                            selected.size > 1 -> "${selected.size} layers"
                            else -> "1 layer"
                        },
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                }
                Spacer(Modifier.height(6.dp))

                if (primary == null) {
                    Text(
                        "Tick a layer below to edit its text and type.",
                        style = LemonType.small,
                        color = colors.mutedForeground,
                    )
                    Spacer(Modifier.height(10.dp))
                } else {
                    val context = LocalContext.current
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    TextProperties(
                        vm = vm,
                        primary = primary,
                        favorites = favorites,
                    )
                    Spacer(Modifier.height(8.dp))
                    Divider()
                    Spacer(Modifier.height(8.dp))

                    // The box drawn by the same renderer as the canvas, above
                    // the fields so a font or colour change shows immediately.
                    TextboxPreview(layer = primary, fontStack = fontStack)
                    Spacer(Modifier.height(10.dp))
                    FieldLabel("Source text")
                    Spacer(Modifier.height(3.dp))
                    CommitTextField(
                        value = primary.source,
                        onCommit = { text -> vm.setSourceText(primary.id, text) },
                        modifier = Modifier.fillMaxWidth(),
                        minHeight = 40,
                        trailing = {
                            GhostIconButton(
                                Icons.Filled.ContentCopy,
                                "Copy source text",
                                size = 30,
                            ) {
                                clipboard?.setPrimaryClip(
                                    ClipData.newPlainText("Source text", primary.source),
                                )
                            }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    FieldLabel("Translation")
                    Spacer(Modifier.height(3.dp))
                    CommitTextField(
                        value = primary.translation,
                        onCommit = { text -> vm.setTranslation(primary.id, text) },
                        modifier = Modifier.fillMaxWidth(),
                        minHeight = 44,
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GhostIconButton(
                                    Icons.Filled.ContentPaste,
                                    "Paste translation",
                                    size = 30,
                                ) {
                                    val pasted = clipboard?.primaryClip
                                        ?.takeIf { it.itemCount > 0 }
                                        ?.getItemAt(0)
                                        ?.coerceToText(context)
                                        ?.toString()
                                    if (!pasted.isNullOrEmpty()) {
                                        vm.setTranslation(primary.id, pasted)
                                    }
                                }
                                Box(
                                    Modifier
                                        .width(1.dp)
                                        .height(16.dp)
                                        .background(colors.border),
                                )
                                GhostIconButton(
                                    Icons.Filled.ContentCopy,
                                    "Copy translation",
                                    size = 30,
                                ) {
                                    clipboard?.setPrimaryClip(
                                        ClipData.newPlainText("Translation", primary.translation),
                                    )
                                }
                            }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Shown whenever the frame is not the balloon already,
                        // including a custom box from before 1.11 (autoFrame
                        // still true, but its role pins it to the drawn box).
                        if (!primary.autoFrame || primary.role != TextRole.DIALOGUE) {
                            PropertyChip("Fit to balloon", selected = false) {
                                vm.fitLayerToBalloon(primary.id)
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        PropertyChip(
                            "Sound effect",
                            selected = primary.role == TextRole.SOUND_EFFECT,
                        ) {
                            vm.setLayerRole(
                                primary.id,
                                if (primary.role == TextRole.SOUND_EFFECT) {
                                    TextRole.FREE_TEXT
                                } else {
                                    TextRole.SOUND_EFFECT
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Divider()
                    Spacer(Modifier.height(8.dp))
                }

                // ---- layers ---------------------------------------------------
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Layers", style = LemonType.label, color = colors.foreground)
                    Spacer(Modifier.weight(1f))
                    if (layers.isNotEmpty()) {
                        // One tick for the lot; the same control clears them again.
                        val allTicked = state.selectedTexts.containsAll(layers.map { it.id })
                        Text(
                            if (allTicked) "Deselect all" else "Select all",
                            style = LemonType.tiny,
                            color = colors.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { vm.toggleAllTextSelection() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        "${layers.size} text",
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                }
                Spacer(Modifier.height(6.dp))

                if (page == null) {
                    Text(
                        "Select a page to inspect its layers.",
                        style = LemonType.small,
                        color = colors.mutedForeground,
                    )
                } else {
                    StaticLayerRow("Original artwork", Icons.Filled.Image, locked = true)
                    if (page.cleanupFile != null) {
                        StaticLayerRow(
                            "Cleanup",
                            Icons.Filled.Brush,
                            visible = page.cleanupVisible,
                            onToggleVisible = { vm.setCleanupVisible(!page.cleanupVisible) },
                            onDelete = { vm.removeCleanup(page.id) },
                        )
                    }
                    // The textboxes live in one folder, with an eye for the lot.
                    val anyVisible = layers.any { it.visible }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { textExpanded = !textExpanded }
                            .padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (textExpanded) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = if (textExpanded) "Collapse text layers" else "Expand text layers",
                            tint = colors.mutedForeground,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Text Layer", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${layers.size}",
                            style = LemonType.tiny,
                            color = colors.mutedForeground,
                            modifier = Modifier.weight(1f),
                        )
                        GhostIconButton(
                            if (anyVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                            if (anyVisible) "Hide all text layers" else "Show all text layers",
                            size = 28,
                            tint = if (anyVisible) colors.mutedForeground else colors.primary,
                            onClick = { vm.toggleAllTextVisibility() },
                        )
                        GhostIconButton(
                            Icons.Filled.Delete,
                            if (selected.isEmpty()) {
                                "Delete all text layers"
                            } else {
                                "Delete the ${selected.size} ticked text boxes"
                            },
                            size = 28,
                            tint = colors.mutedForeground,
                            // The tick decides the scope: ticked boxes when there
                            // are any, everything when there are none â€” which is
                            // what the trash meant before, so nothing is lost.
                            onClick = {
                                deletingLayers = if (selected.isEmpty()) {
                                    layers.map { it.id }.toSet()
                                } else {
                                    selected.map { it.id }.toSet()
                                }
                            },
                        )
                    }
                    if (textExpanded) {
                        page.text.forEachIndexed { index, layer ->
                            LayerRow(
                                layer = layer,
                                index = index,
                                selected = layer.id in state.selectedTexts,
                                // The row is a plain select; the tick on its left adds
                                // the layer to the selection like a page tick.
                                onSelect = { vm.selectText(layer.id, false) },
                                onToggle = { vm.selectText(layer.id, true) },
                                onVisibility = { vm.toggleVisibility(layer.id) },
                                onDelete = {
                                    // The row's trash means that row until
                                    // something is ticked, and the ticks after
                                    // that â€” in which case it asks, listing them.
                                    if (selected.isEmpty()) {
                                        vm.deleteLayers(setOf(layer.id))
                                    } else {
                                        deletingLayers = selected.map { it.id }.toSet()
                                    }
                                },
                                onMoveUp = { vm.reorderLayer(layer.id, 1) },
                                onMoveDown = { vm.reorderLayer(layer.id, -1) },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }

    deletingLayers?.let { ids ->
        val project = state.project
        val labels = layers.mapIndexedNotNull { index, layer ->
            if (layer.id !in ids) return@mapIndexedNotNull null
            val name = textBoxLabel(layer.translation, layer.source, index)
            if (project != null && page != null) "${project.name} / ${page.label} / $name" else name
        }
        DeleteSelectedDialog(
            title = "Delete ${pluralize(labels.size, "text box", "text boxes")}?",
            note = "They are removed from this page. Undo brings them and their text back.",
            items = labels,
            onConfirm = {
                deletingLayers = null
                vm.deleteLayers(ids)
            },
            onDismiss = { deletingLayers = null },
        )
    }
}
