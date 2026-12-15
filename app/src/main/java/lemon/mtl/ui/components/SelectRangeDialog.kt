package lemon.mtl.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import lemon.mtl.domain.parsePositions
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * How to tick more than one row at a time: all of them (or none, when they are
 * all ticked already), the inverse of what is ticked, or a range of positions.
 *
 * The left button toggles the lot the way the text layer's old Select all /
 * Deselect all link did: everything not ticked -> tick all, all ticked -> clear
 * them. The right button inverts the ticks. A range only ever **adds** to the
 * ticks already there — a user who ticked pages 1, 2 and 3 by hand and then asks
 * for 10-20 ends up with all six — so a range can never quietly undo a
 * hand-made selection (1.366).
 *
 * An action does not close the window (1.367): the count and the left button's
 * label update in place, and a short toast says what happened. Only Close, Back
 * or a tap outside dismisses it.
 */
@Composable
fun SelectRangeDialog(
    title: String,
    /** What a row is called: "page", "project", "text layer". */
    unit: String,
    total: Int,
    selectedCount: Int,
    onAll: () -> Unit,
    onNone: () -> Unit,
    /** Flip every row: ticked become unticked and the rest ticked. */
    onInvert: () -> Unit,
    /** Applies the positions; returns how many rows were newly added (1.388). */
    onRange: (Set<Int>) -> Int,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val context = LocalContext.current
    var field by remember { mutableStateOf("") }
    val positions = remember(field, total) { parsePositions(field, total) }
    // The hint is the actual last position, so a caller with 42 pages does not
    // have to guess whether the list is 20, 38 or 42 long. A range starts at 1.
    val rangeHint = if (total > 0) "1-$total" else "No positions"
    // The one button both selects everything and clears it, like the text
    // layer's old link: all ticked -> the next press is Deselect all.
    val allSelected = total > 0 && selectedCount >= total

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = LemonType.heading) },
        text = {
            Column {
                Text(
                    if (selectedCount == 0) {
                        "Nothing is ticked yet."
                    } else {
                        "${pluralize(selectedCount, unit, unit + "s")} ticked."
                    },
                    style = LemonType.body,
                    color = colors.foreground,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineButton(
                        text = if (allSelected) "Deselect all" else "Select all ($total)",
                        modifier = Modifier.weight(1f),
                        enabled = total > 0,
                        compact = true,
                        onClick = {
                            if (allSelected) {
                                onNone()
                                Toast.makeText(context, "Selection cleared", Toast.LENGTH_SHORT).show()
                            } else {
                                onAll()
                                Toast.makeText(
                                    context,
                                    "Selected ${pluralize(total, unit, unit + "s")}",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                    )
                    OutlineButton(
                        text = "Invert selection",
                        modifier = Modifier.weight(1f),
                        enabled = total > 0,
                        compact = true,
                        onClick = {
                            onInvert()
                            Toast.makeText(context, "Selection inverted", Toast.LENGTH_SHORT).show()
                        },
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Or a range of positions, added to what is already ticked.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LemonTextField(
                        value = field,
                        onValueChange = { field = it },
                        modifier = Modifier.weight(1f),
                        placeholder = rangeHint,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Spacer(Modifier.width(8.dp))
                    PrimaryButton(
                        text = if (positions.isEmpty()) "Add" else "Add ${positions.size}",
                        enabled = positions.isNotEmpty(),
                        onClick = {
                            val added = onRange(positions)
                            field = ""
                            Toast.makeText(
                                context,
                                if (added == 0) {
                                    "Nothing new added"
                                } else {
                                    "Added ${pluralize(added, unit, unit + "s")}"
                                },
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = colors.primary) }
        },
        containerColor = colors.popover,
    )
}
