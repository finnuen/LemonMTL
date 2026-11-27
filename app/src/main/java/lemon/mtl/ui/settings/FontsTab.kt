package lemon.mtl.ui.settings

import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lemon.mtl.model.FontCatalog
import lemon.mtl.model.FontLibrary
import lemon.mtl.model.Fonts
import lemon.mtl.ui.components.EmptyHint
import lemon.mtl.ui.components.FontName
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.rememberFontFamily
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.SettingsState
import androidx.compose.foundation.layout.Arrangement

/**
 * The font library: koharu's thousand faces (names only in the APK; a face is
 * fetched when it is picked) plus the files the user imported, searched rather
 * than scrolled.
 *
 * A star is what puts a face in the fallback chain, so a CJK face starred here
 * covers kana the chosen comic face lacks. Imported fonts keep their remove
 * button; a library face has no file to delete until it has been used.
 */
@Composable
fun FontsTab(
    settings: SettingsState,
    projectName: String?,
    textCount: Int,
    onAddLocal: () -> Unit,
    onRemoveLocal: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onApplyDefaultFont: () -> Unit,
) {
    val colors = LocalLemon.current
    var query by remember { mutableStateOf("") }
    var limit by remember { mutableIntStateOf(ROWS) }
    var confirmingApply by remember { mutableStateOf(false) }
    val favourites = settings.favoriteFonts
    // Every row asks whether its face is on disk; a download or a delete bumps
    // the revision, which is what makes those rows re-evaluate.
    val libraryRevision by FontLibrary.revision.collectAsState()

    val library = remember(query, limit, favourites, libraryRevision) {
        FontLibrary.search(query, limit).sortedWith(
            compareBy({ if (it.id in favourites) 0 else 1 }, { it.name.lowercase() }),
        )
    }
    val custom = remember(settings.localFonts, query) {
        val text = query.trim()
        if (text.isEmpty()) {
            settings.localFonts
        } else {
            settings.localFonts.filter { it.label.contains(text, ignoreCase = true) }
        }
    }

    // Applying one face to a whole project rewrites every textbox, so it asks
    // first and describes what will change.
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
    Spacer(Modifier.height(12.dp))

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

    Card {
        Text("Font library", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        Text(
            "${FontLibrary.all().size} faces from the same font set koharu desktop uses. " +
                "A face downloads the first time it is picked; a star also keeps it for text " +
                "your chosen font cannot cover.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlineButton(text = "Add local font", icon = Icons.Filled.Add, onClick = onAddLocal)
            Text(
                "Your own .ttf/.otf, copied to Lemon MTL/Fonts",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
        }
        Spacer(Modifier.height(10.dp))
        LemonTextField(
            value = query,
            onValueChange = {
                query = it
                limit = ROWS
            },
            placeholder = "Search fonts",
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))

        if (custom.isNotEmpty()) {
            Text("Your fonts", style = LemonType.tiny, color = colors.mutedForeground)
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
                        Icons.Filled.Delete,
                        "Remove font",
                        size = 28,
                        tint = colors.mutedForeground,
                        onClick = { onRemoveLocal(font.id) },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
        }

        if (library.isEmpty() && custom.isEmpty()) {
            Spacer(Modifier.height(6.dp))
            EmptyHint("No font matches “${query.trim()}”.")
        } else {
            if (query.isBlank() && library.isNotEmpty()) {
                Text("Library", style = LemonType.tiny, color = colors.mutedForeground)
            }
            library.forEach { entry ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FontName(
                        entry.id,
                        modifier = Modifier.weight(1f),
                        height = 20.dp,
                        color = colors.foreground,
                    )
                    // Only a face that is on disk has something to delete: the
                    // library itself is just names.
                    if (FontLibrary.fileFor(entry.id) != null) {
                        GhostIconButton(
                            Icons.Filled.Delete,
                            "Delete the download of ${entry.name}",
                            size = 28,
                            tint = colors.mutedForeground,
                            onClick = { onDeleteDownload(entry.id) },
                        )
                    }
                    GhostIconButton(
                        icon = if (entry.id in favourites) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = if (entry.id in favourites) {
                            "Unfavourite ${entry.name}"
                        } else {
                            "Favourite ${entry.name}"
                        },
                        size = 28,
                        tint = if (entry.id in favourites) colors.primary else colors.mutedForeground,
                        onClick = { onToggleFavorite(entry.id) },
                    )
                }
            }

            if (query.isBlank() && library.size >= limit && limit < FontLibrary.all().size) {
                TextButton(onClick = { limit += ROWS }) {
                    Text("Show more", color = colors.primary)
                }
            }
            if (query.isNotBlank() && library.size >= limit) {
                Text(
                    "Showing the first $limit matches — type more to narrow it down.",
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                )
            }
        }
    }
}

private const val ROWS = 40
