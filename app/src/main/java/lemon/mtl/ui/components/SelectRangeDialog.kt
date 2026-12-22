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
import lemon.mtl.ui.components.AlertDialog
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
 * Deselect all link did: anything ticked -> clear them, nothing ticked -> tick
 * all. The tap clears what is ticked on this level; a 500 ms hold clears every
 * tick, including ones kept at another level. The right button inverts the
 * ticks. A range only ever **adds** to the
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
    /** What a ticked row is called, singular and plural: "page" to "pages". */
    nouns: Pair<String, String>,
    /** What ticking every row yields, when that differs from the current ticks. */
    allNouns: Pair<String, String> = nouns,
    total: Int,
    selectedCount: Int,
    onAll: () -> Unit,
    /** Clears this level's ticks; the left button's tap. */
    onNone: () -> Unit,
    /** Clears every tick, every level; a 500 ms hold on the left button. */
    onNoneAll: () -> Unit = onNone,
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
    val rangeHint = if (total > 0) "1-$total" else "None"
    // The one button both selects everything and clears it, like the text
    // layer's old link: anything ticked -> the next press is Deselect all,
    // which is also what clears ticks kept from another level.
    val anySelected = selectedCount > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = LemonType.heading) },
        text = {
            Column {
                Text(
                    if (selectedCount == 0) {
                        "Nothing ticked yet."
                    } else {
                        "${pluralize(selectedCount, nouns.first, nouns.second)} ticked."
                    },
                    style = LemonType.body,
                    color = colors.foreground,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineButton(
                        text = if (anySelected) "Deselect all" else "Select all ($total)",
                        modifier = Modifier.weight(1f),
                        enabled = total > 0,
                        compact = true,
                        onLongClick = if (anySelected) {
                            {
                                onNoneAll()
                                Toast.makeText(context, "All ticks cleared", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            null
                        },
                        onClick = {
                            if (anySelected) {
                                onNone()
                                Toast.makeText(context, "Selection cleared", Toast.LENGTH_SHORT).show()
                            } else {
                                onAll()
                                Toast.makeText(
                                    context,
                                    "Selected ${pluralize(total, allNouns.first, allNouns.second)}",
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
                    "Or type positions to add, such as 2-5 or 1, 3, 5. Existing ticks stay.",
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
                                    "Nothing added"
                                } else {
                                    "Added ${pluralize(added, nouns.first, nouns.second)}"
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
