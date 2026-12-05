package lemon.mtl.ui.start

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import lemon.mtl.data.ProjectRepository
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The finished projects kept in `Lemon MTL/Archived`, out of the working list.
 *
 * Archiving is not deleting: a project is moved here intact and can be
 * restored, so the list stays short without losing a chapter that is done.
 */
@Composable
internal fun ArchivedDialog(
    entries: List<ProjectRepository.Archived>,
    onRestore: (ProjectRepository.Archived) -> Unit,
    onForget: (ProjectRepository.Archived) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    var confirmForget by remember { mutableStateOf<ProjectRepository.Archived?>(null) }
    val date = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Archived", style = LemonType.heading) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "Finished projects kept here are hidden from the project list. Restore one " +
                        "to work on it again.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
                Spacer(Modifier.height(8.dp))
                if (entries.isEmpty()) {
                    Text("Nothing archived.", style = LemonType.body, color = colors.mutedForeground)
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
                                entry.name,
                                style = LemonType.body,
                                color = colors.foreground,
                                maxLines = 1,
                                // The dialog is narrower than the project list;
                                // keep the end of a long name visible rather
                                // than clipping it under the Restore button.
                                overflow = TextOverflow.MiddleEllipsis,
                            )
                            Text(
                                buildAnnotatedString {
                                    append(
                                        "${pluralize(entry.pages, "page")}, " +
                                            "archived ${date.format(Date(entry.archivedAt))}",
                                    )
                                    // The project list writes the mark this way
                                    // in the palette's primary; one paragraph
                                    // keeps it wrapping with the rest of the
                                    // line instead of being pushed off the edge.
                                    if (entry.translated) {
                                        withStyle(SpanStyle(color = colors.primary)) {
                                            append(" · Translated")
                                        }
                                    }
                                },
                                style = LemonType.tiny,
                                color = colors.mutedForeground,
                            )
                        }
                        TextButton(onClick = { onRestore(entry) }) {
                            Text("Restore", color = colors.primary)
                        }
                        GhostIconButton(
                            Icons.Filled.Delete,
                            "Delete forever",
                            size = 30,
                            tint = colors.destructive,
                        ) { confirmForget = entry }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = colors.primary) }
        },
        containerColor = colors.popover,
    )

    confirmForget?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirmForget = null },
            title = { Text("Delete forever?", style = LemonType.heading) },
            text = {
                Text(
                    "\u201c${entry.name}\u201d and every page in it are removed from this " +
                        "device. This cannot be undone.",
                    style = LemonType.body,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onForget(entry)
                    confirmForget = null
                }) { Text("Delete forever", color = colors.destructive) }
            },
            dismissButton = {
                TextButton(onClick = { confirmForget = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }
}
