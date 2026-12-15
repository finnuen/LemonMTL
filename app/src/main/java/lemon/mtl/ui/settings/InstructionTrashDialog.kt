package lemon.mtl.ui.settings

import lemon.mtl.domain.literalText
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
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The instructions profiles waiting in `Lemon MTL/Trash/Instructions`, with a
 * way back.
 *
 * It is opened from the profiles window, so it sits on top of that window. It
 * is the same shape as the project recycle bin, but its Empty bin only removes
 * guidance files; the project bin is a separate folder.
 */
@Composable
internal fun InstructionTrashDialog(
    entries: List<ProjectRepository.TrashedInstruction>,
    onRestore: (ProjectRepository.TrashedInstruction) -> Unit,
    onForget: (ProjectRepository.TrashedInstruction) -> Unit,
    onEmpty: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val scroll = rememberScrollState()
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf<ProjectRepository.TrashedInstruction?>(null) }
    val date = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Recycle bin", style = LemonType.heading) },
        text = {
            // The explanation stays; only the deleted profiles scroll (1.247).
            Column(Modifier.heightIn(max = 360.dp)) {
                Text(
                    "Deleted instruction profiles wait here so a wrong delete can be undone.",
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
                        Text("The recycle bin is empty.", style = LemonType.body, color = colors.mutedForeground)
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
                                    // The end of a long profile name is what tells
                                    // two of them apart; keep it visible.
                                    overflow = TextOverflow.MiddleEllipsis,
                                )
                                Text(
                                    // The count goes after the date, the way the
                                    // profiles list prints it under each name.
                                    "Deleted ${date.format(Date(entry.deletedAt))} · " +
                                        pluralize(entry.words, "word"),
                                    style = LemonType.tiny,
                                    color = colors.mutedForeground,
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
                    "${pluralize(entries.size, "guidance file")} in the **Recycle bin** will be " +
                        "permanently deleted from this device. This cannot be undone.",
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
                    "**${literalText(entry.name)}** will be permanently deleted from this device. This cannot be undone.",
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
