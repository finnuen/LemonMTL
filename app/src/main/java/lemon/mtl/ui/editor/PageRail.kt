package lemon.mtl.ui.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Warning
import lemon.mtl.ui.components.AlertDialog
import androidx.compose.material3.Icon
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import lemon.mtl.model.Page
import lemon.mtl.model.Stage
import lemon.mtl.ui.components.CountPill
import lemon.mtl.ui.components.DeleteSelectedDialog
import lemon.mtl.ui.components.DialogContentMaxHeight
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.PrimaryButton
import lemon.mtl.ui.components.RowTick
import lemon.mtl.ui.components.SelectRangeDialog
import lemon.mtl.ui.components.ToggleRow
import lemon.mtl.ui.components.dragSelectItem
import lemon.mtl.ui.components.dragSelectSurface
import lemon.mtl.ui.components.rememberDragSelect
import lemon.mtl.domain.ListSelection
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pageLayerSummary
import lemon.mtl.domain.pageSizeSummary
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.LemonViewModel
import lemon.mtl.vm.UiState
import java.io.File

/**
 * The pages drawer. Top row: leave the project, import, export, settings.
 * Each page row opens the page; the check box on the right is the multi-select
 * that the *Selected pages* scope uses.
 */
@Composable
fun PageRailContent(
    vm: LemonViewModel,
    state: UiState,
    onImport: () -> Unit,
    onExport: () -> Unit,
    onReplaceImage: (String) -> Unit,
    onReplaceImages: (List<String>) -> Unit,
    onClose: () -> Unit,
    onRequestCloseProject: () -> Unit,
    onSettings: () -> Unit,
) {
    val colors = LocalLemon.current
    val project = state.project ?: return
    // Long-press a page row and drag: every row the finger passes takes the
    // anchor's state, and sliding back restores the ones it left.
    val listState = rememberLazyListState()
    val drag = rememberDragSelect(
        itemCount = project.pages.size,
        selectedIds = state.selectedPages,
        idAt = { project.pages.getOrNull(it)?.id },
        onSelection = { vm.setPageSelection(it) },
        scrollBy = { listState.scrollBy(it) },
    )
    var renaming by remember { mutableStateOf<Page?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var moving by remember { mutableStateOf<Page?>(null) }
    /** The pages the Move… dialog will move: the ticks, or the row's page. */
    var movingIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var moveValue by remember { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<Page?>(null) }
    var deletePageIds by remember { mutableStateOf<Set<String>?>(null) }
    var clearTranslationIds by remember { mutableStateOf<Set<String>?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.titlebar),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The title block takes what is left, so the two actions and the
            // close button keep their width at any font scale; the selection
            // count ellipsizes before they do.
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Pages", style = LemonType.label, color = colors.foreground)
                Spacer(Modifier.width(8.dp))
                CountPill(project.pages.size.toString())
                if (state.selectedPages.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${pluralize(state.selectedPages.size, "page", "pages")} selected",
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // The chapter in its names' natural order, for an import that
            // arrived in the picker's order. It asks first: the page order is
            // the chapter, and a mis-tap must not reshuffle it (1.337). Both
            // actions stay in place, dimmed when there is nothing to sort or
            // select, so the header never shifts (1.341, 1.374).
            val sortable = project.pages.size > 1
            val selectable = project.pages.isNotEmpty()
            Text(
                "Sort by name",
                style = LemonType.tiny,
                color = if (sortable) {
                    colors.primary
                } else {
                    colors.mutedForeground.copy(alpha = 0.45f)
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = sortable) { sorting = true }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
            // One entry point for ticking a lot: select all / deselect all,
            // the inverse, or a range, and a range adds to what is ticked
            // rather than replacing it.
            Text(
                "Select…",
                style = LemonType.tiny,
                color = if (selectable) colors.primary else colors.mutedForeground.copy(alpha = 0.45f),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = selectable) { selecting = true }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
            Spacer(Modifier.width(2.dp))
            GhostIconButton(Icons.Filled.Close, "Close pages panel", size = 32, onClick = onClose)
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .padding(horizontal = 10.dp),
        ) {
            GhostIconButton(
                Icons.AutoMirrored.Filled.Logout,
                "Close project",
                size = 34,
                modifier = Modifier.align(Alignment.CenterStart),
                onClick = onRequestCloseProject,
            )
            Row(
                Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PrimaryButton("Import", icon = Icons.Filled.Add, onClick = onImport)
                PrimaryButton("Export", icon = Icons.Filled.IosShare, onClick = onExport)
            }
            GhostIconButton(
                Icons.Filled.Settings,
                "Settings",
                size = 34,
                modifier = Modifier.align(Alignment.CenterEnd),
                onClick = onSettings,
            )
        }

        Spacer(Modifier.height(6.dp))

        if (project.pages.isEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("No pages yet", style = LemonType.body, color = colors.foreground)
                Text(
                    "Import images or a ZIP/CBZ archive to add pages.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().dragSelectSurface(drag),
                state = listState,
                // While the drag runs the list must not scroll under the finger;
                // the edge loop above scrolls it instead.
                userScrollEnabled = !drag.active,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            ) {
                itemsIndexed(project.pages, key = { _, page -> page.id }) { index, page ->
                    PageRow(
                        vm = vm,
                        page = page,
                        // The row's place in the project: the same 1-based number
                        // the Select… range and Move… count with.
                        position = index + 1,
                        active = page.id == state.activePageId,
                        ticked = page.id in state.selectedPages,
                        dragModifier = Modifier.dragSelectItem(drag, index),
                        onClick = {
                            if (!drag.clickMuted) {
                                vm.selectPage(page.id)
                                onClose()
                            }
                        },
                        onTick = {
                            if (!drag.clickMuted) vm.togglePageSelection(page.id)
                        },
                        onMenu = {
                            if (!drag.clickMuted) menuFor = page
                        },
                    )
                }
            }
        }
    }

    if (selecting) {
        SelectRangeDialog(
            title = "Select pages",
            nouns = "page" to "pages",
            total = project.pages.size,
            selectedCount = project.pages.count { it.id in state.selectedPages },
            onAll = { vm.selectPages(project.pages.map { it.id }.toSet()) },
            onNone = { vm.clearPageSelection() },
            onInvert = {
                vm.setPageSelection(
                    project.pages.map { it.id }.toSet() - state.selectedPages,
                )
            },
            onRange = { positions ->
                val ordered = project.pages.map { it.id }
                val (_, added) = ListSelection.addRange(state.selectedPages, ordered, positions)
                vm.selectPages(
                    project.pages
                        .filterIndexed { index, _ -> index + 1 in positions }
                        .map { it.id }
                        .toSet(),
                )
                added
            },
            onDismiss = { selecting = false },
        )
    }

    if (sorting) {
        AlertDialog(
            onDismissRequest = { sorting = false },
            title = { Text("Sort pages by name?", style = LemonType.heading) },
            text = {
                Text(
                    "Sorts all ${pluralize(project.pages.size, "page", "pages")} by name, with " +
                        "numbers ordered naturally: 2 comes before 10. The current page stays open, " +
                        "and **Undo** restores the previous order.",
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    sorting = false
                    vm.sortPagesByName()
                }) { Text("Sort") }
            },
            confirmButton = { TextButton(onClick = { sorting = false }) { Text("Cancel") } },
            containerColor = colors.popover,
        )
    }

    deletePageIds?.let { ids ->
        val chosen = project.pages.filter { it.id in ids }
        DeleteSelectedDialog(
            title = "Delete ${pluralize(chosen.size, "page", "pages")}?",
            note = "The selected pages are removed from **${literalText(project.name)}**. **Undo** restores them and their text.",
            items = chosen.map { "${project.name} / ${it.label}" },
            onConfirm = {
                deletePageIds = null
                vm.deletePages(ids)
            },
            onDismiss = { deletePageIds = null },
        )
    }

    clearTranslationIds?.let { ids ->
        val chosen = project.pages.filter { it.id in ids }
        DeleteSelectedDialog(
            title = if (chosen.size == 1) {
                "Clear translation?"
            } else {
                "Clear translations on ${pluralize(chosen.size, "page", "pages")}?"
            },
            note = if (chosen.size == 1) {
                "Clears every translation on **${literalText(chosen.single().label)}**. " +
                    "Source text and the rest of the page stay unchanged; **Undo** restores the translations."
            } else {
                "Clears every translation on ${pluralize(chosen.size, "page", "pages")}. " +
                    "Source text and the rest of each page stay unchanged; **Undo** restores the translations."
            },
            items = chosen.map { "${project.name} / ${it.label}" },
            confirmLabel = "Clear",
            onConfirm = {
                clearTranslationIds = null
                vm.clearPageTranslations(ids)
            },
            onDismiss = { clearTranslationIds = null },
        )
    }

    menuFor?.let { page ->
        // A row's menu acts on the ticked pages only when this row itself is
        // ticked; a menu opened on an unticked row acts on that page alone.
        val selectionMode = page.id in state.selectedPages
        val targets = if (selectionMode) state.selectedPages else setOf(page.id)
        val targetLabel = if (selectionMode) {
            " ${pluralize(targets.size, "selected page", "selected pages")}"
        } else {
            ""
        }
        AlertDialog(
            onDismissRequest = { menuFor = null },
            title = { Text(literalText(page.label), style = LemonType.heading) },
            text = {
                Column {
                    // Replace is rare, so it sits above the everyday actions.
                    if (!selectionMode) {
                        MenuRow("Replace image…", Icons.Filled.Image) {
                            menuFor = null
                            onReplaceImage(page.id)
                        }
                    } else {
                        MenuRow(
                            "Replace images on ${pluralize(targets.size, "selected page", "selected pages")}…",
                            Icons.Filled.Image,
                        ) {
                            menuFor = null
                            onReplaceImages(project.pages.filter { it.id in targets }.map { it.id })
                        }
                    }
                    if (project.pages.size > 1) {
                        MenuRow("Replace all images…", Icons.Filled.Image) {
                            menuFor = null
                            onReplaceImages(project.pages.map { it.id })
                        }
                    }
                    MenuRow("Rename", Icons.Filled.Edit) {
                        renameValue = page.label
                        renaming = page
                        menuFor = null
                    }
                    MenuRow("Move$targetLabel up", Icons.Filled.ArrowUpward) {
                        vm.movePages(targets, -1)
                        menuFor = null
                    }
                    MenuRow("Move$targetLabel down", Icons.Filled.ArrowDownward) {
                        vm.movePages(targets, 1)
                        menuFor = null
                    }
                    MenuRow("Move$targetLabel…", Icons.Filled.SwapVert) {
                        movingIds = targets
                        moveValue = (
                            project.pages.indexOfFirst { it.id in targets } + 1
                            ).toString()
                        moving = page
                        menuFor = null
                    }
                    val allReviewed = project.pages
                        .filter { it.id in targets }
                        .let { list -> list.isNotEmpty() && list.all { it.reviewed } }
                    MenuRow(
                        when {
                            selectionMode && allReviewed ->
                                "Clear reviewed$targetLabel"
                            selectionMode ->
                                "Mark$targetLabel as reviewed"
                            allReviewed -> "Clear reviewed"
                            else -> "Mark as reviewed"
                        },
                        Icons.Filled.Check,
                    ) {
                        vm.setPagesReviewed(targets, !allReviewed)
                        menuFor = null
                    }
                    val clearablePages = project.pages.count { target ->
                        target.id in targets && target.text.any { it.translation.isNotBlank() }
                    }
                    MenuRow(
                        if (selectionMode) {
                            "Clear translation on ${pluralize(targets.size, "selected page", "selected pages")}"
                        } else {
                            "Clear translation"
                        },
                        Icons.Filled.Clear,
                        enabled = clearablePages > 0,
                    ) {
                        menuFor = null
                        clearTranslationIds = targets
                    }
                    // The red "stage failed" line is a record, not a fault the
                    // page keeps: this clears it on the row's page, or on the
                    // ticks that exist, as one undo step (1.255). Dimmed when
                    // there is nothing to clear.
                    val failedPages = project.pages.count {
                        it.id in targets && it.failedStages.isNotEmpty()
                    }
                    MenuRow(
                        if (selectionMode) {
                            "Dismiss error on ${
                                pluralize(targets.size, "selected page", "selected pages")
                            }"
                        } else {
                            "Dismiss error"
                        },
                        Icons.Filled.Warning,
                        enabled = failedPages > 0,
                    ) {
                        vm.dismissFailedStages(targets)
                        menuFor = null
                    }
                    Spacer(Modifier.height(6.dp))
                    Divider()
                    Spacer(Modifier.height(6.dp))
                    if (!selectionMode) {
                        MenuRow("Delete page", Icons.Filled.Delete, destructive = true) {
                            vm.deletePage(page.id)
                            menuFor = null
                        }
                    } else {
                        // The same button, acting on the ticks when this row is
                        // one of them: a page rail with three ticked pages
                        // deletes those three, and asks first.
                        MenuRow(
                            "Delete ${pluralize(targets.size, "selected page", "selected pages")}",
                            Icons.Filled.Delete,
                            destructive = true,
                        ) {
                            menuFor = null
                            deletePageIds = targets
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { menuFor = null }) { Text("Close", color = colors.primary) } },
            containerColor = colors.popover,
        )
    }

    renaming?.let { page ->
        val renameFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            // The dialog's window is not focus-ready in the first composition.
            kotlinx.coroutines.delay(150)
            renameFocus.requestFocus()
        }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename page", style = LemonType.heading) },
            text = {
                LemonTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    focusRequester = renameFocus,
                    selectAll = true,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    vm.renamePage(page.id, renameValue.trim().ifBlank { page.label })
                    renaming = null
                }) { Text("Rename") }
            },
            confirmButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
            containerColor = colors.popover,
        )
    }

    moving?.let { page ->
        // One page or the whole tick: the dialog says which, and the first of
        // them is the position it asks for (1.186).
        val ids = movingIds.ifEmpty { setOf(page.id) }
        val first = project.pages.firstOrNull { it.id in ids } ?: page
        val count = project.pages.count { it.id in ids }
        val firstPosition = project.pages.indexOfFirst { it.id == first.id } + 1
        val moveFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            // The dialog's window is not focus-ready in the first composition.
            kotlinx.coroutines.delay(150)
            moveFocus.requestFocus()
        }
        val apply: () -> Unit = {
            moveValue.toIntOrNull()?.let { wanted -> vm.movePagesTo(ids, wanted - 1) }
            moving = null
        }
        AlertDialog(
            onDismissRequest = { moving = null },
            title = {
                Text(
                    if (count > 1) "Move ${pluralize(count, "page", "pages")}" else "Move page",
                    style = LemonType.heading,
                )
            },
            text = {
                Column {
                    Text(
                        if (count > 1) {
                            "Enter the new position of **${literalText(first.label)}** (1–${project.pages.size}). " +
                                "${pluralize(count, "page", "pages")} move together in their current order; " +
                                "**${literalText(first.label)}** is first, currently at $firstPosition."
                        } else {
                            "Enter the new position of **${literalText(first.label)}** (1–${project.pages.size}). " +
                                "**${literalText(first.label)}** is currently at $firstPosition."
                        },
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                    Spacer(Modifier.height(6.dp))
                    LemonTextField(
                        value = moveValue,
                        onValueChange = { raw -> moveValue = raw.filter { it.isDigit() }.take(4) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { apply() }),
                        focusRequester = moveFocus,
                    )
                }
            },
            dismissButton = { TextButton(onClick = apply) { Text("Move") } },
            confirmButton = { TextButton(onClick = { moving = null }) { Text("Cancel") } },
            containerColor = colors.popover,
        )
    }

    state.replaceImagePrompt?.let { prompt ->
        var scaleBoxes by remember(prompt) { mutableStateOf(prompt.canScale) }
        AlertDialog(
            onDismissRequest = vm::cancelReplaceImages,
            title = {
                Text(
                    if (prompt.entries.size == 1) {
                        "Replace image?"
                    } else {
                        "Replace ${pluralize(prompt.entries.size, "page image", "page images")}?"
                    },
                    style = LemonType.heading,
                )
            },
            text = {
                Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                    Text(
                        "Matched ${prompt.modeLabel}. Text boxes, translations, cleanup and masks stay on each page. " +
                            "Pressing Replace replaces the image files immediately and cannot be undone.",
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                    if (prompt.dimensionsDiffer) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (prompt.canScale) {
                                "Some replacement images have different dimensions. Scale boxes and typography " +
                                    "below to keep the layout aligned with the new image size."
                            } else {
                                "Some replacement images have different dimensions or aspect ratio; boxes and " +
                                    "overlays may not line up."
                            },
                            style = LemonType.tiny,
                            color = colors.mutedForeground,
                        )
                    }
                    if (prompt.canScale) {
                        ToggleRow(
                            title = "Scale boxes and typography",
                            description = "Multiplies text boxes, regions, cleanup areas, font sizes and border widths to the new image size.",
                            checked = scaleBoxes,
                            onCheckedChange = { scaleBoxes = it },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Column(
                        Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        prompt.entries.forEach { entry ->
                            Text(
                                literalText("${entry.pagePosition}. ${entry.pageLabel} ← ${entry.fileName}"),
                                style = LemonType.tiny,
                                color = colors.foreground,
                            )
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.confirmReplaceImages(scale = prompt.canScale && scaleBoxes) }) {
                    Text("Replace", color = colors.primary)
                }
            },
            confirmButton = {
                TextButton(onClick = vm::cancelReplaceImages) {
                    Text("Cancel", color = colors.primary)
                }
            },
            containerColor = colors.popover,
        )
    }

}

@Composable
private fun MenuRow(
    text: String,
    icon: ImageVector,
    destructive: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = LocalLemon.current
    val disabled = colors.mutedForeground.copy(alpha = 0.45f)
    val tint = when {
        !enabled -> disabled
        destructive -> colors.destructive
        else -> colors.mutedForeground
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = LemonType.body,
            color = when {
                !enabled -> disabled
                destructive -> colors.destructive
                else -> colors.foreground
            },
        )
    }
}

@Composable
private fun PageRow(
    vm: LemonViewModel,
    page: Page,
    position: Int,
    active: Boolean,
    ticked: Boolean,
    dragModifier: Modifier = Modifier,
    onClick: () -> Unit,
    onTick: () -> Unit,
    onMenu: () -> Unit,
) {
    val colors = LocalLemon.current
    val background = when {
        active -> colors.primary.copy(alpha = 0.14f)
        ticked -> colors.foreground.copy(alpha = 0.07f)
        else -> androidx.compose.ui.graphics.Color.Transparent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(dragModifier)
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .clickable { onClick() }
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The page's place, before the thumbnail: the drawer had no number to
        // match the go-to field, the Select… range or the page bar's n/total.
        Text(
            "$position",
            style = LemonType.tiny,
            color = if (active) colors.primary else colors.mutedForeground,
            textAlign = TextAlign.End,
            modifier = Modifier.width(22.dp),
        )
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .size(width = 44.dp, height = 58.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.well)
                .clickable { onClick() },
            contentAlignment = Alignment.Center,
        ) {
            PageThumbnail(vm = vm, page = page)
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(literalText(page.label), style = LemonType.label, color = colors.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // The resolution first, then the count of text layers. What was
            // done to the page follows on a line of its own, drawn only when
            // there is something to say, and a failed stage after that in red
            // (1.255). "4 layers" counted the cleanup and mask too, which told
            // the reader nothing useful.
            Text(
                pageSizeSummary(page),
                style = LemonType.tiny,
                color = colors.mutedForeground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val progress = pageLayerSummary(page)
            if (progress.isNotEmpty()) {
                Text(
                    progress,
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (page.reviewed) {
                Text(
                    "Reviewed",
                    style = LemonType.tiny,
                    color = colors.primary,
                    maxLines = 1,
                )
            }
            if (page.failedStages.isNotEmpty()) {
                Text(
                    failedStageLabel(page),
                    style = LemonType.tiny,
                    color = colors.destructive,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        RowTick(
            selected = ticked,
            contentDescription = if (ticked) "Deselect page" else "Select page",
            onToggle = onTick,
        )
        GhostIconButton(Icons.Filled.MoreVert, "Page actions", size = 30, tint = colors.mutedForeground, onClick = onMenu)
    }
}

private fun failedStageLabel(page: Page): String {
    val labels = page.failedStages.filterNot { it == Page.OCR_PARTIAL }.map { name ->
        Stage.entries.firstOrNull { it.name == name }?.label ?: name
    }
    val parts = buildList {
        if (Page.OCR_PARTIAL in page.failedStages) add("OCR stage partially failed")
        if (labels.size == 1) {
            add("${labels.first()} stage failed")
        } else if (labels.size > 1) {
            add("${labels.joinToString(", ")} stages failed")
        }
    }
    return parts.joinToString(", ")
}

@Composable
private fun PageThumbnail(vm: LemonViewModel, page: Page) {
    val file = remember(page.id, page.imageFile, page.imageRevision) { vm.pageFile(page) }
    var bitmap by remember(file?.absolutePath, page.imageRevision) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file?.absolutePath, page.imageRevision) {
        bitmap = withContext(Dispatchers.IO) {
            file?.takeIf { it.isFile }?.let { decodeThumbnail(it) }
        }
    }
    bitmap?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = page.label,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private fun decodeThumbnail(file: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > 120 || bounds.outHeight / sample > 160) sample *= 2
    return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
}
