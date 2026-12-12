package lemon.mtl.ui.settings

import androidx.compose.foundation.border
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lemon.mtl.model.FontCatalog
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.NumberField
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.StepButton
import lemon.mtl.ui.components.rememberFontFamily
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
    onToggleFavorite: (String) -> Unit,
    onArrowStep: (Int) -> Unit,
) {
    val colors = LocalLemon.current
    val favourites = settings.favoriteFonts
    // The font whose file a tap on the trash would delete (1.282).
    var confirmRemove by remember { mutableStateOf<lemon.mtl.model.LocalFont?>(null) }
    // Favourites first, then A-Z: the list is short enough to show whole.
    val custom = remember(settings.localFonts, favourites) {
        settings.localFonts.sortedWith(
            compareBy({ if (it.id in favourites) 0 else 1 }, { it.label.lowercase() }),
        )
    }

    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Arrow button step", style = LemonType.label, color = colors.foreground)
                Text(
                    "How far one arrow in the bar above the toolbar moves the selected text boxes.",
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
        Text("Custom fonts", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        Text(
            "Your own .ttf/.otf files, copied to Lemon MTL/Fonts and kept for every project. " +
                "A star puts a face at the top of the list and in the fallback chain, for glyphs " +
                "the chosen font cannot cover.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(8.dp))
        OutlineButton(text = "Add local font", icon = Icons.Filled.Add, onClick = onAddLocal)
        Spacer(Modifier.height(10.dp))

        if (custom.isEmpty()) {
            Text(
                "No custom fonts yet. Add a .ttf or .otf to use it on a page.",
                style = LemonType.small,
                color = colors.mutedForeground,
            )
        } else {
            custom.forEach { font ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        font.label,
                        style = LemonType.body,
                        fontFamily = rememberFontFamily(font.id),
                        color = colors.foreground,
                        modifier = Modifier.weight(1f),
                    )
                    GhostIconButton(
                        icon = if (font.id in favourites) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = if (font.id in favourites) {
                            "Unfavourite ${font.label}"
                        } else {
                            "Favourite ${font.label}"
                        },
                        size = 28,
                        tint = if (font.id in favourites) colors.primary else colors.mutedForeground,
                        onClick = { onToggleFavorite(font.id) },
                    )
                    GhostIconButton(
                        Icons.Filled.Delete,
                        "Remove font",
                        size = 28,
                        tint = colors.mutedForeground,
                        // Deleting the file is the one thing here that cannot be
                        // undone, so it asks first, like every other delete (1.282).
                        onClick = { confirmRemove = font },
                    )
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
                    "\u201c${font.label}\u201d is deleted from Lemon MTL/Fonts. Text boxes " +
                        "that use it fall back to the default face, and the file cannot be " +
                        "brought back from the app.",
                    style = LemonType.body,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRemoveLocal(font.id)
                    confirmRemove = null
                }) { Text("Remove", color = colors.destructive) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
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
        Text("Apply one part of the default style", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        Text(
            if (projectName == null) {
                "Open a project to apply part of the default style to all of its text."
            } else {
                "Every text box in “$projectName” — one undo brings the old value back."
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
        confirmButton = {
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
        dismissButton = {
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
    ApplyField.FONT -> "All ${pluralize(count, "text box", "text boxes")} in “$project” move to " +
        "${FontCatalog.label(settings.defaultFont)}. Colours, positions and sizes stay as they are."

    // The global minimum is a one-time action now, not a render floor: every
    // box whose actual size is below it gets a larger frame so its auto-fit
    // reaches it, and no exact size is written. Every box is marked, so a later
    // run will not raise a size the user reduced by hand.
    ApplyField.SIZE -> "Of the ${pluralize(count, "text box", "text boxes")} in “$project”, the " +
        "boxes smaller than ${settings.minFontSize.toInt()} px get the frame they need to auto-fit " +
        "at least that size. Nothing is pinned, so any box can still be reduced; text that is " +
        "already large enough is untouched."

    ApplyField.BORDER -> "All ${pluralize(count, "text box", "text boxes")} in “$project” get a " +
        "${settings.defaultBorderWidth} px outline. Colours and sizes stay as they are."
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
