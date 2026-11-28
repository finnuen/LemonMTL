package lemon.mtl.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import lemon.mtl.model.FontCatalog
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.rememberFontFamily
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.SettingsState

/**
 * Custom fonts: the `.ttf`/`.otf` files the user added, listed above the rest
 * of the typesetting controls.
 *
 * The Hugging Face library is no longer a list to browse — a project that
 * already stores one of its ids still resolves the face, and the default face
 * still comes from there — so this card shows only the user's own fonts. There
 * are usually few, so the whole list is visible; a star sorts a face to the top
 * and puts it in the fallback chain for glyphs the chosen face lacks.
 */
@Composable
fun FontsTab(
    settings: SettingsState,
    onAddLocal: () -> Unit,
    onRemoveLocal: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
) {
    val colors = LocalLemon.current
    val favourites = settings.favoriteFonts
    // Favourites first, then A-Z: the list is short enough to show whole.
    val custom = remember(settings.localFonts, favourites) {
        settings.localFonts.sortedWith(
            compareBy({ if (it.id in favourites) 0 else 1 }, { it.label.lowercase() }),
        )
    }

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
                        onClick = { onRemoveLocal(font.id) },
                    )
                }
            }
        }
    }
}

/**
 * Applying one face to a whole project rewrites every textbox, so it asks first
 * and describes what will change. It sits below the default-style card, after
 * the face it applies has been chosen.
 */
@Composable
fun ApplyDefaultFontCard(
    settings: SettingsState,
    projectName: String?,
    textCount: Int,
    onApplyDefaultFont: () -> Unit,
) {
    val colors = LocalLemon.current
    var confirmingApply by remember { mutableStateOf(false) }

    Card {
        Text("Apply the default font to all text", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        Text(
            if (projectName == null) {
                "Open a project to switch all of its textboxes to the default face."
            } else {
                "Every textbox in “$projectName” moves to ${FontCatalog.label(settings.defaultFont)}. " +
                    "One undo brings the old faces back."
            },
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(8.dp))
        OutlineButton(
            text = "Apply to all text",
            enabled = projectName != null && textCount > 0,
            onClick = { confirmingApply = true },
        )
    }

    if (confirmingApply) {
        AlertDialog(
            onDismissRequest = { confirmingApply = false },
            title = { Text("Apply to all text?", style = LemonType.heading) },
            text = {
                Text(
                    "All $textCount textbox(es) in “${projectName ?: "the open project"}” will use " +
                        "${FontCatalog.label(settings.defaultFont)}. Pages keep their size, colour " +
                        "and position. Undo restores the faces.",
                    style = LemonType.body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingApply = false
                        onApplyDefaultFont()
                    },
                ) { Text("Apply", color = colors.primary) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingApply = false }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }
}
