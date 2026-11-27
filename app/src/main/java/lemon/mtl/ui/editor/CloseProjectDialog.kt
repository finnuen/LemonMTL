package lemon.mtl.ui.editor

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The one confirmation for leaving a project, used by the drawer's close
 * button and by the system back gesture alike.
 *
 * Both exits must ask: a run or export may be active, and closing stops it.
 * The dialog lives at the app root rather than inside the drawer so the back
 * gesture can raise it even when the drawer is closed.
 */
@Composable
fun CloseProjectDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val colors = LocalLemon.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Close project?", style = LemonType.heading) },
        text = {
            Text(
                "Closing the project stops all processing and returns to the project list. " +
                    "Everything saved so far is kept.",
                style = LemonType.body,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Close project", color = colors.accentForeground) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        containerColor = colors.popover,
    )
}
