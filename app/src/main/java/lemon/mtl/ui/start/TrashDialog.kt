package lemon.mtl.ui.start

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
import androidx.compose.material3.AlertDialog
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.data.ProjectRepository
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.ProjectMeta
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The projects waiting in `Lemon MTL/Trash/Projects`, with a way back.
 *
 * Android's own recycle bin covers media through MediaStore; a project is a
 * folder of JSON, images, overlays and masks, which no public API can move to
 * that bin. The app keeps its own next to the projects instead, and this window
 * is the restore path.
 */
@Composable
internal fun TrashDialog(
    entries: List<ProjectRepository.Trashed>,
    onRestore: (ProjectRepository.Trashed) -> Unit,
    onForget: (ProjectRepository.Trashed) -> Unit,
    onEmpty: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val scroll = rememberScrollState()
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf<ProjectRepository.Trashed?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Recycle bin", style = LemonType.heading) },
        text = {
            // The explanation stays; only the deleted projects scroll (1.247).
            Column(Modifier.heightIn(max = 360.dp)) {
                Text(
                    "A deleted project waits here instead of being removed, so a mistaken " +
                        "delete can be undone.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                    modifier = Modifier.padding(start = 14.dp),
                )
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .scrollIndicator(scroll)
                        .padding(start = 14.dp)
                        .verticalScroll(scroll),
                ) {
                    if (entries.isEmpty()) {
                        Text("Recycle bin is empty.", style = LemonType.body, color = colors.mutedForeground)
                    }
                    entries.forEach { entry ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    literalText(entry.name),
                                    style = LemonType.body,
                                    color = colors.foreground,
                                    maxLines = 1,
                                    // The dialog is narrower than the project list;
                                    // keep the end of a long name visible rather
                                    // than clipping it under the Restore button.
                                    overflow = TextOverflow.MiddleEllipsis,
                                )
                                ProjectMeta(
                                    pages = entry.pages,
                                    verb = "deleted",
                                    at = entry.deletedAt,
                                    translated = entry.translated,
                                )
                            }
                            Text(
                                "Restore",
                                style = LemonType.body,
                                color = colors.primary,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onRestore(entry) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                            GhostIconButton(
                                Icons.Filled.Delete,
                                "Delete forever",
                                size = 30,
                                tint = colors.destructive,
                            ) { confirmForget = entry }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = colors.primary) }
        },
        dismissButton = {
            TextButton(
                enabled = entries.isNotEmpty(),
                onClick = { confirmEmpty = true },
            ) {
                Text(
                    "Empty bin",
                    color = if (entries.isEmpty()) colors.mutedForeground else colors.destructive,
                )
            }
        },
        containerColor = colors.popover,
    )

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text("Empty bin?", style = LemonType.heading) },
            text = {
                Text(
                    "The ${pluralize(entries.size, "project folder")} in the **Recycle bin** will " +
                        "be removed from this device, along with the pages inside. This cannot be undone.",
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    onEmpty()
                    confirmEmpty = false
                }) { Text("Empty bin", color = colors.destructive) }
            },
            confirmButton = {
                TextButton(onClick = { confirmEmpty = false }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    confirmForget?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirmForget = null },
            title = { Text("Delete forever?", style = LemonType.heading) },
            text = {
                Text(
                    "Deleting removes **${literalText(entry.name)}** and all of its pages from this " +
                        "device. This cannot be undone.",
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    onForget(entry)
                    confirmForget = null
                }) { Text("Delete forever", color = colors.destructive) }
            },
            confirmButton = {
                TextButton(onClick = { confirmForget = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }
}
