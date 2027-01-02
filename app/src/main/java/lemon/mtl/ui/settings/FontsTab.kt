package lemon.mtl.ui.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import lemon.mtl.ui.components.AlertDialog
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.model.FontCatalog
import lemon.mtl.model.FontSizePivot
import lemon.mtl.model.FontSort
import lemon.mtl.ui.components.DeleteSelectedDialog
import lemon.mtl.ui.components.DropdownField
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.NumberField
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.RowTickAndNumber
import lemon.mtl.ui.components.SelectRangeDialog
import lemon.mtl.ui.components.SortMenu
import lemon.mtl.ui.components.StepButton
import lemon.mtl.ui.components.dragSelectItem
import lemon.mtl.ui.components.dragSelectSurface
import lemon.mtl.ui.components.rememberDragSelect
import lemon.mtl.ui.components.rememberFontFamily
import lemon.mtl.domain.ListSelection
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.SettingsState

/**
 * Custom fonts: the `.ttf`/`.otf` files the user added, managed at the bottom
 * of the typesetting tab.
 *
 * The Hugging Face library is browsed from the font picker's search; this card
 * is only the user's own faces. There are usually few, so the whole list is
 * visible; a star sorts a face to the top and puts it in the fallback chain for
 * glyphs the chosen face lacks.
 */
@Composable
fun FontsTab(
    settings: SettingsState,
    onAddLocal: () -> Unit,
    onRemoveLocal: (String) -> Unit,
    onRemoveLocalMany: (Set<String>) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSetFavorite: (Set<String>, Boolean) -> Unit,
    onSort: (FontSort) -> Unit = {},
    onArrowStep: (Int) -> Unit,
    onRotateStep: (Int) -> Unit,
    onFontSizeStep: (Int) -> Unit = {},
    onFontSizePivot: (FontSizePivot) -> Unit = {},
    onBorderWidthStep: (Int) -> Unit = {},
    /** True while a slide-select runs, so the page's own scroll stands still (1.286). */
    onSelectingChange: (Boolean) -> Unit = {},
) {
    val colors = LocalLemon.current
    val favourites = settings.favoriteFonts
    // The font whose file a tap on the trash would delete (1.282).
    var confirmRemove by remember { mutableStateOf<lemon.mtl.model.LocalFont?>(null) }
    // A ticked row's star and trash act on the ticked set; an unticked row
    // acts on itself alone, the rule shared with projects, pages and layers (1.435).
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selecting by remember { mutableStateOf(false) }
    var confirmRemoveMany by remember { mutableStateOf(false) }
    // The chosen order, Favourites first by default (1.373).
    val custom = remember(settings.localFonts, favourites, settings.fontSort) {
        settings.fontSort.sorted(settings.localFonts, favourites)
    }
    // No edge auto-scroll: the rows live inside the settings page, so the
    // helper's edge zones (measured on the rows' own height) would scroll the
    // page almost immediately, which read as the drag swiping the page (1.286).
    val drag = rememberDragSelect(
        itemCount = custom.size,
        selectedIds = selected,
        idAt = { custom.getOrNull(it)?.id },
        onSelection = { selected = it },
        scrollBy = {},
    )
    // While the finger is dragging a run of ticks, the page stands still (1.286).
    LaunchedEffect(drag.active) { onSelectingChange(drag.active) }
    // Leaving the tab mid-drag must not leave the page's scroll disabled.
    DisposableEffect(Unit) { onDispose { onSelectingChange(false) } }
    // A tick that the list no longer holds (a font deleted elsewhere) must not
    // keep a control pointing at it.
    val customIds = remember(custom) { custom.map { it.id } }
    val ticked = remember(selected, customIds) {
        ListSelection.existing(selected, customIds)
    }
    // Drop stale raw ticks when the list changes, so a removed font id cannot
    // come back ticked if the same file is added again (1.400).
    LaunchedEffect(customIds) {
        selected = ListSelection.existing(selected, customIds)
    }

    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Arrow button step", style = LemonType.label, color = colors.foreground)
                Text(
                    "How far one arrow press in the bar above the toolbar moves the selected text boxes, in page pixels.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
            }
            Spacer(Modifier.width(8.dp))
            StepButton("<", Modifier.width(30.dp).height(30.dp)) {
                onArrowStep((settings.arrowStep - 1).coerceAtLeast(1))
            }
            Spacer(Modifier.width(4.dp))
            NumberField(
                value = settings.arrowStep.toFloat(),
                onCommit = { onArrowStep(it.toInt().coerceIn(1, 50)) },
                modifier = Modifier.width(58.dp),
                min = 1f,
                max = 50f,
            )
            Spacer(Modifier.width(4.dp))
            StepButton(">", Modifier.width(30.dp).height(30.dp)) {
                onArrowStep((settings.arrowStep + 1).coerceAtMost(50))
            }
        }
    }
    Spacer(Modifier.height(10.dp))

    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Rotate button step", style = LemonType.label, color = colors.foreground)
                Text(
                    "How far one rotate press in the bar above the toolbar turns the selected text boxes, in degrees.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
            }
            Spacer(Modifier.width(8.dp))
            StepButton("<", Modifier.width(30.dp).height(30.dp)) {
                onRotateStep((settings.rotateStep - 1).coerceAtLeast(1))
            }
            Spacer(Modifier.width(4.dp))
            NumberField(
                value = settings.rotateStep.toFloat(),
                onCommit = { onRotateStep(it.toInt().coerceIn(1, 90)) },
                modifier = Modifier.width(58.dp),
                min = 1f,
                max = 90f,
            )
            Spacer(Modifier.width(4.dp))
            StepButton(">", Modifier.width(30.dp).height(30.dp)) {
                onRotateStep((settings.rotateStep + 1).coerceAtMost(90))
            }
        }
    }
    Spacer(Modifier.height(10.dp))

    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Font size step", style = LemonType.label, color = colors.foreground)
                Text(
                    "How many points one press of the font size buttons adds or removes.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
            }
            Spacer(Modifier.width(8.dp))
            StepButton("<", Modifier.width(30.dp).height(30.dp)) {
                onFontSizeStep((settings.fontSizeStep - 1).coerceAtLeast(1))
            }
            Spacer(Modifier.width(4.dp))
            NumberField(
                value = settings.fontSizeStep.toFloat(),
                onCommit = { onFontSizeStep(it.toInt().coerceIn(1, 24)) },
                modifier = Modifier.width(58.dp),
                min = 1f,
                max = 24f,
            )
            Spacer(Modifier.width(4.dp))
            StepButton(">", Modifier.width(30.dp).height(30.dp)) {
                onFontSizeStep((settings.fontSizeStep + 1).coerceAtMost(24))
            }
        }
    }
    Spacer(Modifier.height(10.dp))

    Card {
        Column(Modifier.fillMaxWidth()) {
            Text("Font size pivot", style = LemonType.label, color = colors.foreground)
            Spacer(Modifier.height(2.dp))
            Text(
                "Which point of the text box stays fixed when the font size buttons change its size.",
                style = LemonType.small,
                color = colors.mutedForeground,
            )
            Spacer(Modifier.height(8.dp))
            DropdownField(
                value = settings.fontSizePivot.label,
                options = FontSizePivot.entries.map { it to it.label },
                modifier = Modifier.fillMaxWidth(),
                onSelect = onFontSizePivot,
            )
        }
    }
    Spacer(Modifier.height(10.dp))

    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Border width step", style = LemonType.label, color = colors.foreground)
                Text(
                    "How far one press of the outline width buttons moves, in points.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
            }
            Spacer(Modifier.width(8.dp))
            StepButton("<", Modifier.width(30.dp).height(30.dp)) {
                onBorderWidthStep((settings.borderWidthStep - 1).coerceAtLeast(1))
            }
            Spacer(Modifier.width(4.dp))
            NumberField(
                value = settings.borderWidthStep.toFloat(),
                onCommit = { onBorderWidthStep(it.toInt().coerceIn(1, 16)) },
                modifier = Modifier.width(58.dp),
                min = 1f,
                max = 16f,
            )
            Spacer(Modifier.width(4.dp))
            StepButton(">", Modifier.width(30.dp).height(30.dp)) {
                onBorderWidthStep((settings.borderWidthStep + 1).coerceAtMost(16))
            }
        }
    }
    Spacer(Modifier.height(10.dp))

    Card {
        Text("Custom fonts", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        Text(
            "Your own **.ttf**/**.otf** files, copied to **Lemon MTL/Fonts** and kept for every project. " +
                "A star adds a font to the fallback chain for glyphs the chosen font cannot cover, " +
                "and sorts that font first under **Favourites first**.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlineButton(text = "Add local font", icon = Icons.Filled.Add, onClick = onAddLocal)
        }
        Spacer(Modifier.height(4.dp))
        // Sort and Select share one row (1.374), like the other lists; both
        // stay in place, dimmed while the list is empty.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val hasFonts = custom.isNotEmpty()
            Text("Sort", style = LemonType.tiny, color = colors.mutedForeground)
            Spacer(Modifier.width(6.dp))
            SortMenu(
                currentLabel = settings.fontSort.label,
                choices = FontSort.entries.map { it.label },
                enabled = hasFonts,
                onSelect = { index -> onSort(FontSort.entries[index]) },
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
                color = if (hasFonts) colors.primary else colors.mutedForeground.copy(alpha = 0.45f),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = hasFonts) { selecting = true }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(10.dp))

        if (custom.isEmpty()) {
            Text(
                "No custom fonts yet. Add a **.ttf** or **.otf** file to use that font in your projects.",
                style = LemonType.small,
                color = colors.mutedForeground,
            )
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .dragSelectSurface(drag),
            ) {
                custom.forEachIndexed { index, font ->
                    val isTicked = font.id in ticked
                    val starTargets = if (isTicked) ticked else setOf(font.id)
                    val allStarTargetsFavorite = starTargets.isNotEmpty() &&
                        custom.filter { it.id in starTargets }.all { it.id in favourites }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .dragSelectItem(drag, index)
                            // The wash is a rounded row with air above and
                            // below it, so two ticked rows do not run together
                            // into one block (1.286, 1.287).
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isTicked) colors.foreground.copy(alpha = 0.07f)
                                else androidx.compose.ui.graphics.Color.Transparent,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RowTickAndNumber(
                            position = index + 1,
                            selected = isTicked,
                            contentDescription = if (isTicked) {
                                "Deselect ${font.label}"
                            } else {
                                "Select ${font.label}"
                            },
                            onToggle = {
                                // A drag that just ended must not also tick the row
                                // it lifted from.
                                if (!drag.clickMuted) {
                                    selected = if (isTicked) selected - font.id else selected + font.id
                                }
                            },
                        )
                        Text(
                            literalText(font.label),
                            style = LemonType.body,
                            fontFamily = rememberFontFamily(font.id),
                            color = colors.foreground,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        GhostIconButton(
                            icon = if (font.id in favourites) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = when {
                                isTicked && allStarTargetsFavorite -> "Remove ${pluralize(starTargets.size, "font")} from favourites"
                                isTicked -> "Add ${pluralize(starTargets.size, "font")} to favourites"
                                font.id in favourites -> "Remove ${font.label} from favourites"
                                else -> "Add ${font.label} to favourites"
                            },
                            size = 28,
                            tint = if (font.id in favourites) colors.primary else colors.mutedForeground,
                            onClick = {
                                // A drag that ended on this button must not also
                                // press it (1.285).
                                if (drag.clickMuted) return@GhostIconButton
                                if (!isTicked) {
                                    onToggleFavorite(font.id)
                                } else {
                                    // One action can only finish the job: the
                                    // inverse of the ticked rows' own state.
                                    onSetFavorite(starTargets, !allStarTargetsFavorite)
                                }
                            },
                        )
                        GhostIconButton(
                            Icons.Filled.Delete,
                            if (isTicked && starTargets.size > 1) {
                                "Remove ${pluralize(starTargets.size, "font")}"
                            } else {
                                "Remove font"
                            },
                            size = 28,
                            tint = colors.mutedForeground,
                            // Deleting the file is the one thing here that cannot
                            // be undone, so it asks first, like every other
                            // delete (1.282); a ticked row with several ticks asks for all of them.
                            onClick = {
                                if (drag.clickMuted) return@GhostIconButton
                                if (isTicked && starTargets.size > 1) {
                                    confirmRemoveMany = true
                                } else {
                                    confirmRemove = font
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    confirmRemove?.let { font ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove font?", style = LemonType.heading) },
            text = {
                Text(
                    "**${literalText(font.label)}** will be deleted from **Lemon MTL/Fonts**. Text boxes " +
                        "using this font fall back to the default font, and the file cannot be " +
                        "restored from the app.",
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    onRemoveLocal(font.id)
                    selected = selected - font.id
                    confirmRemove = null
                }) { Text("Remove", color = colors.destructive) }
            },
            confirmButton = {
                TextButton(onClick = { confirmRemove = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    if (confirmRemoveMany) {
        val fonts = custom.filter { it.id in ticked }
        DeleteSelectedDialog(
            title = "Remove ${pluralize(fonts.size, "font")}?",
            note = "Their files are deleted from **Lemon MTL/Fonts** and cannot be restored " +
                "from the app. Text boxes using them fall back to the default font.",
            items = fonts.map { it.label },
            confirmLabel = "Remove",
            onConfirm = {
                onRemoveLocalMany(fonts.mapTo(HashSet()) { it.id })
                selected = emptySet()
                confirmRemoveMany = false
            },
            onDismiss = { confirmRemoveMany = false },
        )
    }

    if (selecting) {
        val all = custom.mapTo(HashSet()) { it.id }
        SelectRangeDialog(
            title = "Select fonts",
            nouns = "font" to "fonts",
            total = custom.size,
            selectedCount = ticked.size,
            onAll = { selected = all },
            onNone = { selected = emptySet() },
            onInvert = { selected = all - (selected intersect all) },
            onRange = { positions ->
                val (next, added) = ListSelection.addRange(ticked, custom.map { it.id }, positions)
                selected = next
                added
            },
            onDismiss = { selecting = false },
        )
    }
}

/**
 * Applies one part of the default style to every text box in the open project,
 * in one undo step. Three buttons rather than one: a project whose faces are
 * right but whose sizes are wrong should not have its faces rewritten to fix a
 * size. Each asks first, because it rewrites every box in the project.
 */
@Composable
fun ApplyDefaultFontCard(
    settings: SettingsState,
    projectName: String?,
    textCount: Int,
    onApplyDefaultFont: () -> Unit,
    onApplyMinSize: () -> Unit,
    onApplyDefaultBorder: () -> Unit,
) {
    val colors = LocalLemon.current
    var confirming by remember { mutableStateOf<ApplyField?>(null) }
    val enabled = projectName != null && textCount > 0

    Card {
        Text("Apply a default style setting", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        Text(
            if (projectName == null) {
                "Open a project to apply one of these settings to all of its text."
            } else {
                "Applies to every text box in **${literalText(projectName)}**; one undo restores the previous value."
            },
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ApplyFieldButton("Apply font", enabled, Modifier.weight(1f)) {
                confirming = ApplyField.FONT
            }
            // Nothing to raise until a minimum is set, and the button would
            // otherwise look broken on a fresh install (where it is 0/Auto).
            ApplyFieldButton(
                "Apply minimum font size",
                enabled && settings.minFontSize > 0f,
                Modifier.weight(1f),
            ) {
                confirming = ApplyField.SIZE
            }
            ApplyFieldButton("Apply border width", enabled, Modifier.weight(1f)) {
                confirming = ApplyField.BORDER
            }
        }
    }

    val field = confirming ?: return
    AlertDialog(
        onDismissRequest = { confirming = null },
        title = { Text("Apply to all text?", style = LemonType.heading) },
        text = {
            Text(
                describe(field, settings, textCount, projectName ?: "the open project"),
                style = LemonType.body,
            )
        },
        dismissButton = {
            TextButton(
                onClick = {
                    confirming = null
                    when (field) {
                        ApplyField.FONT -> onApplyDefaultFont()
                        ApplyField.SIZE -> onApplyMinSize()
                        ApplyField.BORDER -> onApplyDefaultBorder()
                    }
                },
            ) { Text("Apply", color = colors.primary) }
        },
        confirmButton = {
            TextButton(onClick = { confirming = null }) { Text("Cancel") }
        },
        containerColor = colors.popover,
    )
}

private enum class ApplyField { FONT, SIZE, BORDER }

/** The confirmation, written out for the value being applied. */
private fun describe(
    field: ApplyField,
    settings: SettingsState,
    count: Int,
    project: String,
): String = when (field) {
    ApplyField.FONT -> "All ${pluralize(count, "text box", "text boxes")} in **${literalText(project)}** switch to " +
        "${literalText(FontCatalog.label(settings.defaultFont))}. Colours, positions and sizes stay unchanged."

    // The global minimum is a one-time action now, not a render floor: every
    // box whose actual size is below it gets a larger frame so its auto-fit
    // reaches it, and no exact size is written. Every box is marked, so a later
    // run will not raise a size the user reduced by hand.
    ApplyField.SIZE -> "Of the ${pluralize(count, "text box", "text boxes")} in **${literalText(project)}**, boxes " +
        "smaller than ${settings.minFontSize.toInt()} px get a larger frame so they auto-fit to " +
        "at least that size. Nothing is pinned, so any box can still be reduced; text that is " +
        "already large enough is left alone."

    ApplyField.BORDER -> "All ${pluralize(count, "text box", "text boxes")} in **${literalText(project)}** get a " +
        "${settings.defaultBorderWidth} px outline. Colours and sizes stay unchanged."
}

/**
 * One of the three apply buttons. The labels share a single row, and "Apply
 * minimum font size" is too long for one line at a readable size, so the text
 * wraps to two lines rather than shrinking to fit.
 */
@Composable
private fun ApplyFieldButton(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalLemon.current
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, colors.border, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = LemonType.small,
            color = if (enabled) colors.foreground else colors.mutedForeground,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}
