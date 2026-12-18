package lemon.mtl.ui.components

import lemon.mtl.domain.literalText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import lemon.mtl.ui.components.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.ai.ModelChoice
import lemon.mtl.model.ModelLibrary
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * A stage's model, picked in a window rather than a dropdown menu.
 *
 * A menu item has room for one line, and this list needs three things per
 * entry: the name, the size, and whether it is on the phone — plus a way to
 * delete it. The font picker set the pattern (a field that opens a dialog with
 * a list), and this follows it.
 */
@Composable
fun StageModelPicker(
    choice: ModelChoice,
    choices: List<ModelChoice>,
    modifier: Modifier = Modifier,
    onSelect: (ModelChoice) -> Unit,
    onDelete: (ModelChoice) -> Unit,
) {
    val colors = LocalLemon.current
    val listState = rememberLazyListState()
    val revision by ModelLibrary.revision.collectAsState()
    var open by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<ModelChoice?>(null) }

    Box(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.background)
                .border(1.dp, colors.input, RoundedCornerShape(8.dp))
                .clickable { open = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                literalText(choice.name + sizeSuffix(choice)),
                style = LemonType.body,
                color = colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text("▾", style = LemonType.small, color = colors.mutedForeground)
        }
    }

    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Model", style = LemonType.heading) },
            text = {
                LazyColumn(
                    Modifier.heightIn(max = DialogContentMaxHeight).scrollIndicator(listState),
                    state = listState,
                    contentPadding = PaddingValues(start = 14.dp),
                ) {
                    items(choices, key = { it.id }) { item ->
                        val installed = isInstalled(item)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    open = false
                                    onSelect(item)
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(16.dp)) {
                                if (item.id == choice.id) {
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
                                    literalText(item.name),
                                    style = LemonType.body,
                                    color = if (item.id == choice.id) colors.primary else colors.foreground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    sizeSuffix(item).trimStart(' ', '·') + " · " +
                                        when {
                                        item.files.isEmpty() -> "Always available"
                                        installed -> "Downloaded"
                                        else -> "Not downloaded"
                                    },
                                    style = LemonType.tiny,
                                    color = if (installed) colors.primary else colors.mutedForeground,
                                )
                            }
                            if (installed) {
                                GhostIconButton(
                                    icon = Icons.Filled.Delete,
                                    contentDescription = "Delete ${item.name}",
                                    size = 30,
                                    tint = colors.mutedForeground,
                                    onClick = {
                                        open = false
                                        deleting = item
                                    },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) {
                    Text("Close", color = colors.primary)
                }
            },
            containerColor = colors.popover,
        )
    }

    val pending = deleting
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this model?", style = LemonType.heading) },
            text = {
                Text(
                    "**${literalText(pending.name)}** takes ${ModelLibrary.sizeLabel(sizeOf(pending))} on this phone. " +
                        "Deleting frees that space, and a run downloads the model again when needed.",
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        deleting = null
                        onDelete(pending)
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

/** The bytes a choice occupies across its files. */
private fun sizeOf(choice: ModelChoice): Long =
    ModelLibrary.entriesNamed(choice.files).sumOf { it.bytes }

/** ` · 101 MB`, or nothing when a choice names no file. */
private fun sizeSuffix(choice: ModelChoice): String {
    val bytes = sizeOf(choice)
    return if (bytes <= 0) "" else " · " + ModelLibrary.sizeLabel(bytes)
}

/** True when every file the choice names is on the phone. */
private fun isInstalled(choice: ModelChoice): Boolean =
    choice.files.isNotEmpty() && choice.files.all { ModelLibrary.fileFor(it) != null }
