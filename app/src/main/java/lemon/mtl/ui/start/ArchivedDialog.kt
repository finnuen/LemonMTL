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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.data.ProjectRepository
import lemon.mtl.ui.components.ProjectMeta
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The finished projects kept in `Lemon MTL/Archived`, out of the working list.
 *
 * Archiving is not deleting: a project is moved here intact and can be restored,
 * so the list stays short without losing a chapter that is done. The window
 * restores only; an archived project that should go for good is restored first
 * and deleted from the list, which keeps one confirmed delete rather than two
 * (1.241).
 */
@Composable
internal fun ArchivedDialog(
    entries: List<ProjectRepository.Archived>,
    onRestore: (ProjectRepository.Archived) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val scroll = rememberScrollState()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Archived", style = LemonType.heading) },
        text = {
            // The explanation stays; only the archived projects scroll (1.247).
            Column(Modifier.heightIn(max = 360.dp)) {
                Text(
                    "Finished projects kept here are hidden from the project list. Restore one " +
                        "to work on it again.",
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
                                ProjectMeta(
                                    pages = entry.pages,
                                    verb = "archived",
                                    at = entry.archivedAt,
                                    translated = entry.translated,
                                )
                            }
                            TextButton(onClick = { onRestore(entry) }) {
                                Text("Restore", color = colors.primary)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = colors.primary) }
        },
        containerColor = colors.popover,
    )
}
