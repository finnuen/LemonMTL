package lemon.mtl.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import lemon.mtl.ui.components.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import lemon.mtl.domain.ListSelection
import lemon.mtl.domain.pluralize
import lemon.mtl.domain.textBoxLabel
import lemon.mtl.model.TextDefaults
import lemon.mtl.render.FontProvider
import lemon.mtl.render.PageRenderer
import lemon.mtl.ui.components.EyeButton
import lemon.mtl.ui.components.CommitTextField
import lemon.mtl.ui.components.DeleteSelectedDialog
import lemon.mtl.ui.components.NoOverscroll
import lemon.mtl.ui.components.StepButton
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.components.dragSelectItem
import lemon.mtl.ui.components.dragSelectSurface
import lemon.mtl.ui.components.rememberDragSelect
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.SelectRangeDialog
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
 * far to reach the layer list. Opening with a text box selected starts at the
 * type controls; opening with nothing selected scrolls straight to the Layers
 * section (1.433).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PropertiesSheet(
    vm: LemonViewModel,
    state: UiState,
    fontStack: List<String>,
    textDefaults: TextDefaults = TextDefaults(),
    favorites: Set<String> = emptySet(),
    /** Settings → Fonts' Border width step (1.526). */
    borderWidthStep: Int = 1,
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
    val layers = page?.text.orEmpty()

    // The layer list is a plain Column inside this sheet's scroll, so the
    // gesture hit-tests row bounds. One undo point covers the whole drag; the
    // selection itself is updated live. No edge auto-scroll: the rows live in
    // the sheet's own scroll, and moving that under the finger read as the
    // sheet jumping (1.371).
    val sheetScroll = rememberScrollState()
    // Remember the selection at open: a selection change while the sheet is
    // open must not jump the scroll position under the user's finger (1.433).
    val startWithType = remember { state.selectedTexts.isNotEmpty() }
    var layersTop by remember { mutableStateOf<Int?>(null) }
    var scrolledToLayers by remember { mutableStateOf(false) }
    LaunchedEffect(layersTop, sheetScroll.maxValue) {
        if (startWithType || scrolledToLayers) return@LaunchedEffect
        val top = layersTop ?: return@LaunchedEffect
        val max = sheetScroll.maxValue
        // max == 0 means the whole sheet already fits; wait for a later
        // layout if the height cap has not settled yet.
        if (max <= 0) return@LaunchedEffect
        sheetScroll.animateScrollTo(top.coerceIn(0, max))
        scrolledToLayers = true
    }
    // The type block reads the layer held at the press while the drag runs. A
    // selection that changed mid-gesture would insert the type controls above
    // the list and shift every row out from under the finger.
    var typeBeforeDrag by remember { mutableStateOf(selected.firstOrNull()) }
    val layerDrag = rememberDragSelect(
        itemCount = layers.size,
        selectedIds = state.selectedTexts,
        idAt = { layers.getOrNull(it)?.id },
        onSelection = { vm.setTextSelection(it) },
        scrollBy = {},
        onBegin = {
            typeBeforeDrag = selected.firstOrNull()
            vm.beginTextSelectionUndo()
        },
        onFinish = {
            vm.endTextSelectionDrag()
            typeBeforeDrag = null
        },
    )
    val primary = if (layerDrag.active) typeBeforeDrag else selected.firstOrNull()
    // What the box is drawn at right now, floor included. Recomputed on every
    // composition: a remembered value went stale after a box resize or a font
    // download, which is the readout the size fields show.
    val context = LocalContext.current
    // Recompute in the same frame the preview redraws after a font download.
    @Suppress("UNUSED_VARIABLE")
    val fontRevision by FontProvider.revision.collectAsState()
    val effectiveFontSize = if (page != null && primary != null) {
        PageRenderer.fittedFontSize(context, page, primary, fontStack, textDefaults)
    } else {
        0f
    }
    var textExpanded by remember { mutableStateOf(true) }
    /** Which layers the header's trash is about to delete, or null when idle. */
    var deletingLayers by remember { mutableStateOf<Set<String>?>(null) }
    var selectingLayers by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.popover,
    ) {
        NoOverscroll {
            Column(
                Modifier
                    .scrollIndicator(sheetScroll)
                    .padding(horizontal = 16.dp)
                    .heightIn(max = maxSheetHeight)
                    .verticalScroll(sheetScroll),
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
                            selected.isEmpty() -> "No layer selected"
                            selected.size == 1 -> "1 layer selected"
                            else -> "${selected.size} layers selected"
                        },
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                }
                Spacer(Modifier.height(6.dp))

                // The type block is always present, dimmed and blank with no
                // layer selected, so selecting a box changes its contents
                // without moving the layer list (1.374).
                Column(
                    Modifier
                        .fillMaxWidth()
                        .alpha(if (primary != null) 1f else 0.4f),
                ) {
                    TextProperties(
                        vm = vm,
                        primary = primary,
                        effectiveSize = if (primary != null) effectiveFontSize else 0f,
                        favorites = favorites,
                        borderWidthStep = borderWidthStep,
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
                        value = primary?.source.orEmpty(),
                        onCommit = { text -> primary?.let { vm.setSourceText(it.id, text) } },
                        modifier = Modifier.fillMaxWidth(),
                        minHeight = 40,
                        enabled = primary != null,
                        trailing = if (primary != null) {
                            {
                                ClipboardActions(
                                    value = primary.source,
                                    clipLabel = "Source text",
                                    pasteLabel = "Paste source text",
                                    copyLabel = "Copy source text",
                                    onPaste = { text -> vm.setSourceText(primary.id, text) },
                                )
                            }
                        } else {
                            null
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    FieldLabel("Translation")
                    Spacer(Modifier.height(3.dp))
                    CommitTextField(
                        value = primary?.translation.orEmpty(),
                        onCommit = { text -> primary?.let { vm.setTranslation(it.id, text) } },
                        modifier = Modifier.fillMaxWidth(),
                        minHeight = 44,
                        enabled = primary != null,
                        trailing = if (primary != null) {
                            {
                                ClipboardActions(
                                    value = primary.translation,
                                    clipLabel = "Translation",
                                    pasteLabel = "Paste translation",
                                    copyLabel = "Copy translation",
                                    onPaste = { text -> vm.setTranslation(primary.id, text) },
                                )
                            }
                        } else {
                            null
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    Divider()
                    Spacer(Modifier.height(8.dp))
                }

                // ---- layers ---------------------------------------------------
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coordinates ->
                            layersTop = coordinates.positionInParent().y.roundToInt()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Layers", style = LemonType.label, color = colors.foreground)
                    Spacer(Modifier.weight(1f))
                    if (state.selectedTexts.isNotEmpty()) {
                        Text(
                            "${state.selectedTexts.size} selected",
                            style = LemonType.tiny,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    // The same entry point as the pages rail and the project
                    // list: select all / deselect all, the inverse, or a range
                    // (1.366). Dimmed, not gone, when there are no layers (1.374).
                    val layersSelectable = layers.isNotEmpty()
                    Text(
                        "Select…",
                        style = LemonType.tiny,
                        color = if (layersSelectable) colors.primary else colors.mutedForeground.copy(alpha = 0.45f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = layersSelectable) { selectingLayers = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        pluralize(layers.size, "text layer", "text layers"),
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                }
                Spacer(Modifier.height(6.dp))

                if (page == null) {
                    Text(
                        "Open a page to view its layers.",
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
                    // The mask the fill will use, as a tinted wash. It is a
                    // view aid: an export never draws it, and the eye is not
                    // saved with the project.
                    if (page.maskFile != null) {
                        StaticLayerRow(
                            "Mask",
                            Icons.Filled.BlurOn,
                            visible = state.showMask,
                            onToggleVisible = { vm.setMaskVisible(!state.showMask) },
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
                        Text("Text layers", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${layers.size}",
                            style = LemonType.tiny,
                            color = colors.mutedForeground,
                            modifier = Modifier.weight(1f),
                        )
                        EyeButton(
                            crossed = !anyVisible,
                            contentDescription = if (anyVisible) "Hide all text layers" else "Show all text layers",
                            size = 28,
                            tint = if (anyVisible) colors.mutedForeground else colors.primary,
                            onClick = { vm.toggleAllTextVisibility() },
                        )
                        GhostIconButton(
                            Icons.Filled.Delete,
                            if (selected.isEmpty()) {
                                "Delete all text layers"
                            } else {
                                "Delete ${selected.size} ticked text boxes"
                            },
                            size = 28,
                            tint = colors.mutedForeground,
                            // The tick decides the scope: ticked boxes when there
                            // are any, everything when there are none — which is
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
                        Column(Modifier.dragSelectSurface(layerDrag)) {
                            page.text.forEachIndexed { index, layer ->
                                LayerRow(
                                    layer = layer,
                                    index = index,
                                    selected = layer.id in state.selectedTexts,
                                    // The row is a plain select; the tick on its left adds
                                    // the layer to the selection like a page tick.
                                    dragModifier = Modifier.dragSelectItem(layerDrag, index),
                                    onSelect = {
                                        if (!layerDrag.clickMuted) vm.selectText(layer.id, false)
                                    },
                                    onToggle = {
                                        if (!layerDrag.clickMuted) vm.selectText(layer.id, true)
                                    },
                                    onVisibility = {
                                        if (!layerDrag.clickMuted) vm.toggleVisibility(layer.id)
                                    },
                                    onDelete = {
                                        if (layerDrag.clickMuted) return@LayerRow
                                        // A ticked row's trash acts on the ticks;
                                        // an unticked row's trash deletes only
                                        // that box. More than one asks first.
                                        val rowSelected = layer.id in state.selectedTexts
                                        val targets = if (rowSelected) {
                                            state.selectedTexts
                                        } else {
                                            setOf(layer.id)
                                        }
                                        if (targets.size > 1) {
                                            deletingLayers = targets
                                        } else {
                                            vm.deleteLayers(targets)
                                        }
                                    },
                                )
                            }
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
            note = "The selected text boxes are removed from this page. **Undo** restores them and their text.",
            items = labels,
            onConfirm = {
                deletingLayers = null
                vm.deleteLayers(ids)
            },
            onDismiss = { deletingLayers = null },
        )
    }

    if (selectingLayers) {
        val allIds = layers.mapTo(HashSet()) { it.id }
        SelectRangeDialog(
            title = "Select text layers",
            nouns = "text layer" to "text layers",
            total = layers.size,
            selectedCount = layers.count { it.id in state.selectedTexts },
            onAll = { vm.selectTexts(allIds) },
            onNone = { vm.selectTexts(emptySet()) },
            onInvert = { vm.selectTexts(allIds - state.selectedTexts) },
            onRange = { positions ->
                val (next, added) = ListSelection.addRange(
                    state.selectedTexts,
                    layers.map { it.id },
                    positions,
                )
                vm.selectTexts(next)
                added
            },
            onDismiss = { selectingLayers = false },
        )
    }
}

/**
 * Paste and copy inside a text field's right edge. One row for the source and
 * one for the translation, so both fields behave the same.
 */
@Composable
private fun ClipboardActions(
    value: String,
    clipLabel: String,
    pasteLabel: String,
    copyLabel: String,
    onPaste: (String) -> Unit,
) {
    val colors = LocalLemon.current
    val context = LocalContext.current
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    Row(verticalAlignment = Alignment.CenterVertically) {
        GhostIconButton(Icons.Filled.ContentPaste, pasteLabel, size = 30) {
            val pasted = clipboard?.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(context)
                ?.toString()
            if (!pasted.isNullOrEmpty()) onPaste(pasted)
        }
        Box(
            Modifier
                .width(1.dp)
                .height(16.dp)
                .background(colors.border),
        )
        GhostIconButton(Icons.Filled.ContentCopy, copyLabel, size = 30) {
            clipboard?.setPrimaryClip(ClipData.newPlainText(clipLabel, value))
        }
    }
}
