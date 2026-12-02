package lemon.mtl.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The instructions profiles: switch, rename, delete.
 *
 * One window, used by both places the guidance is edited - Settings → Translation
 * and the run sheet - so a profile made in one appears in the other. Each profile
 * is a file in `Lemon MTL/Instructions/`, which is why renaming and deleting are
 * offered here rather than in a text editor alone.
 */
@Composable
internal fun InstructionProfilesDialog(
    profiles: List<String>,
    active: String,
    onSelect: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    /** Starts a blank profile; the editor saves its text into the old one first. */
    onNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    var renaming by remember { mutableStateOf<String?>(null) }
    var nameDraft by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Instructions profiles", style = LemonType.heading) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                OutlineButton("+ New profile", Modifier.fillMaxWidth()) {
                    onNew()
                    onDismiss()
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "The active profile is the guidance sent with a translation. Each one is a " +
                        "file in Lemon MTL/Instructions/.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
                Spacer(Modifier.height(10.dp))
                if (profiles.isEmpty()) {
                    Text(
                        "Reading profiles…",
                        style = LemonType.body,
                        color = colors.mutedForeground,
                    )
                }
                profiles.forEach { name ->
                    val current = name == active
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (current) colors.accent.copy(alpha = 0.18f) else Color.Transparent,
                            )
                            .clickable {
                                onSelect(name)
                                onDismiss()
                            }
                            .padding(start = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            name,
                            style = LemonType.body,
                            color = if (current) colors.primary else colors.foreground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        GhostIconButton(Icons.Filled.Edit, "Rename profile", size = 32) {
                            nameDraft = name
                            renaming = name
                        }
                        GhostIconButton(
                            Icons.Filled.Delete,
                            "Delete profile",
                            size = 32,
                            enabled = profiles.size > 1,
                        ) { deleting = name }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        containerColor = colors.popover,
    )

    renaming?.let { from ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename profile", style = LemonType.heading) },
            text = {
                LemonTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    placeholder = "Profile name",
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = nameDraft.isNotBlank() && nameDraft.trim() != from,
                    onClick = {
                        onRename(from, nameDraft)
                        renaming = null
                    },
                ) { Text("Rename", color = colors.primary) }
            },
            dismissButton = {
                TextButton(onClick = { renaming = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    deleting?.let { name ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete profile?", style = LemonType.heading) },
            text = {
                Text(
                    "\u201c$name\u201d and its guidance file will be removed. This cannot be undone.",
                    style = LemonType.body,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(name)
                    deleting = null
                }) { Text("Delete profile", color = colors.destructive) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }
}
