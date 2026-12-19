package lemon.mtl.ui.components

import lemon.mtl.domain.literalText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import lemon.mtl.ui.components.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The one confirmation for acting on more than one thing.
 *
 * It lists what is about to go, because "delete 3 items" is not something a
 * person can check: at this point in the app the only record of what was ticked
 * is the list itself, which is behind the dialog. [note] says whether the
 * deletion comes back with Undo, and optional [warning] is shown in red for
 * consequences the action can still have while it runs.
 */
@Composable
fun DeleteSelectedDialog(
    title: String,
    note: String,
    items: List<String>,
    /** The action's own word: Delete, Move to Trash, … */
    confirmLabel: String = "Delete",
    /** False for an action that is not a loss, such as Archive. */
    destructive: Boolean = true,
    /** Optional red warning under [note], such as a warning not to close the app. */
    warning: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val listState = rememberLazyListState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = LemonType.heading) },
        text = {
            Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                Text(note, style = LemonType.body, color = colors.foreground)
                if (warning != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(warning, style = LemonType.small, color = colors.destructive)
                }
                if (items.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(8.dp))
                            .scrollIndicator(listState)
                            .background(colors.muted)
                            .padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                        state = listState,
                    ) {
                        itemsIndexed(items) { index, label ->
                            if (index > 0) Spacer(Modifier.height(6.dp))
                            Text(literalText(label), style = LemonType.small, color = colors.foreground)
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = if (destructive) colors.destructive else colors.primary)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        containerColor = colors.popover,
    )
}
