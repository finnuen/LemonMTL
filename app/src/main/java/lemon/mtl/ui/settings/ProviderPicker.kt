package lemon.mtl.ui.settings

import lemon.mtl.domain.literalText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import lemon.mtl.ui.components.AlertDialog
import lemon.mtl.ui.components.DialogContentMaxHeight
import androidx.compose.material3.Icon
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import lemon.mtl.ai.CustomEndpoint
import lemon.mtl.ai.Provider
import lemon.mtl.ai.ProviderChoice
import lemon.mtl.ai.Providers
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The translation service, picked in a window rather than a dropdown.
 *
 * Single select: tapping a provider checks it, closes the window and uses it
 * while keeping the saved fallback chain and its on/off state as they are;
 * tapping the current provider just closes. The top row opens the separate
 * fallback window; below it sit the two creation buttons, then the groups as
 * before.
 *
 * A custom endpoint can be renamed, deleted and starred; a preset only starred,
 * since the app cannot rename Gemini.
 */
@Composable
internal fun ProviderPickerDialog(
    /** The primary provider id; blank means none is selected. */
    providerId: String,
    customEndpoints: List<CustomEndpoint>,
    favoriteProviders: Set<String>,
    baseUrlOf: (String) -> String,
    onSelect: (String) -> Unit,
    onOpenFallback: () -> Unit,
    onCreate: () -> Unit,
    onCreateLocal: () -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val scroll = rememberScrollState()
    val groups = remember(customEndpoints, favoriteProviders) {
        Providers.groups(Provider.entries.toList(), customEndpoints, favoriteProviders)
    }
    var renaming by remember { mutableStateOf<CustomEndpoint?>(null) }
    var deleting by remember { mutableStateOf<CustomEndpoint?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Translation provider", style = LemonType.heading) },
        text = {
            // The fallback button and the two creation buttons stay; the
            // services scroll under them (1.247).
            Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                Column(Modifier.padding(start = 14.dp)) {
                    OutlineButton("Provider fallback", Modifier.fillMaxWidth()) {
                        onOpenFallback()
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlineButton(
                            "+ Custom endpoint",
                            Modifier.weight(1f),
                            compact = true,
                        ) {
                            onCreate()
                            onDismiss()
                        }
                        OutlineButton(
                            "+ Local endpoint",
                            Modifier.weight(1f),
                            compact = true,
                        ) {
                            onCreateLocal()
                            onDismiss()
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Tap a provider here to change the main provider.",
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                    modifier = Modifier.padding(start = 14.dp),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "Fallback sequence for the second, third, and so on stays as it is.",
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                    modifier = Modifier.padding(start = 14.dp),
                )
                Spacer(Modifier.height(6.dp))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .scrollIndicator(scroll)
                        .padding(start = 14.dp)
                        .verticalScroll(scroll),
                ) {
                    Group("Favourites", groups.favorites, providerId, favoriteProviders, baseUrlOf,
                        onSelect, onDismiss, onToggleFavorite, { renaming = it }, { deleting = it })
                    Group("Custom endpoints", groups.customs, providerId, favoriteProviders, baseUrlOf,
                        onSelect, onDismiss, onToggleFavorite, { renaming = it }, { deleting = it })
                    Group("Local endpoints", groups.locals, providerId, favoriteProviders, baseUrlOf,
                        onSelect, onDismiss, onToggleFavorite, { renaming = it }, { deleting = it })
                    Group("Presets", groups.presets, providerId, favoriteProviders, baseUrlOf,
                        onSelect, onDismiss, onToggleFavorite, { renaming = it }, { deleting = it })

                    if (groups.isEmpty) {
                        Text(
                            "No translation providers available.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = colors.primary) }
        },
        containerColor = colors.popover,
    )

    renaming?.let { endpoint ->
        var name by remember(endpoint.id) { mutableStateOf(endpoint.name) }
        val nameFocus = remember(endpoint.id) { FocusRequester() }
        LaunchedEffect(endpoint.id) {
            // The dialog's window is not focus-ready in the first composition;
            // waiting one frame gives the field focus and selects its name.
            delay(150)
            nameFocus.requestFocus()
        }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename endpoint", style = LemonType.heading) },
            text = {
                LemonTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "Endpoint name",
                    modifier = Modifier.fillMaxWidth(),
                    focusRequester = nameFocus,
                    selectAll = true,
                )
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        renaming = null
                        onRename(endpoint.id, name)
                    },
                ) { Text("Save", color = colors.primary) }
            },
            confirmButton = {
                TextButton(onClick = { renaming = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    deleting?.let { endpoint ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this endpoint?", style = LemonType.heading) },
            text = {
                Text(
                    "**${literalText(endpoint.name)}** will be deleted, along with its base URL, API key, model " +
                        "and favourites. Pages already translated are not changed.",
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        deleting = null
                        onDelete(endpoint.id)
                    },
                ) { Text("Delete", color = colors.destructive) }
            },
            confirmButton = {
                TextButton(onClick = { deleting = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }
}

@Composable
private fun Group(
    title: String,
    rows: List<ProviderChoice>,
    selectedId: String,
    favorites: Set<String>,
    baseUrlOf: (String) -> String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    rename: (CustomEndpoint) -> Unit,
    delete: (CustomEndpoint) -> Unit,
) {
    if (rows.isEmpty()) return
    val colors = LocalLemon.current
    Spacer(Modifier.height(6.dp))
    Text(title, style = LemonType.tiny, color = colors.mutedForeground)
    Spacer(Modifier.height(2.dp))
    rows.forEach { choice ->
        val custom = if (choice.custom) CustomEndpoint(choice.id, choice.label) else null
        val selected = choice.id == selectedId
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    onSelect(choice.id)
                    onDismiss()
                }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                if (selected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    literalText(choice.label),
                    style = LemonType.body,
                    color = if (selected) colors.primary else colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (custom != null) {
                    Text(
                        literalText(baseUrlOf(choice.id).ifBlank { "No base URL set" }),
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (custom != null) {
                GhostIconButton(
                    icon = Icons.Filled.Edit,
                    contentDescription = "Rename ${choice.label}",
                    size = 30,
                    onClick = { rename(custom) },
                )
                GhostIconButton(
                    icon = Icons.Filled.Delete,
                    contentDescription = "Delete ${choice.label}",
                    size = 30,
                    onClick = { delete(custom) },
                )
            }
            val starred = choice.id in favorites
            GhostIconButton(
                icon = if (starred) Icons.Filled.Star else Icons.Filled.StarBorder,
                contentDescription = if (starred) "Remove ${choice.label} from favourites" else "Add ${choice.label} to favourites",
                size = 30,
                tint = if (starred) colors.primary else colors.mutedForeground,
                onClick = { onToggleFavorite(choice.id) },
            )
        }
    }
}

