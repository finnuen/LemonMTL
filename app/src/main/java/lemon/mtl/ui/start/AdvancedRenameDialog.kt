package lemon.mtl.ui.start

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import lemon.mtl.domain.RenameRules
import lemon.mtl.domain.RenameTarget
import lemon.mtl.ui.components.AlertDialog
import lemon.mtl.ui.components.DialogContentMaxHeight
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.Text
import lemon.mtl.ui.components.ToggleRow
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The `[Advanced]` link under a rename field: opens the rule window on the
 * ticked entries, or on the row when nothing is ticked.
 */
@Composable
fun AdvancedRenameLink(onClick: () -> Unit) {
    val colors = LocalLemon.current
    Text(
        "Advanced\u2026",
        style = LemonType.tiny,
        color = colors.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 4.dp),
    )
}

/**
 * The advanced half of Rename (1.513): one rule stack - clear the original
 * name, find & replace, remove words, prefix/suffix, numbering - applied to
 * every target, with an exact CSV override last.
 *
 * The preview is the dialog's safety net: nothing is renamed until Apply, and
 * every old -> new pair is shown first, a row that would vanish marked as such.
 */
@Composable
fun AdvancedRenameDialog(
    targets: List<RenameTarget>,
    /** Exact old -> new names from an imported CSV, applied last. */
    overrides: Map<String, String> = emptyMap(),
    onDismiss: () -> Unit,
    onApply: (List<Pair<RenameTarget, String>>) -> Unit,
) {
    val colors = LocalLemon.current
    var rules by remember { mutableStateOf(RenameRules(overrides = overrides)) }
    val plan = remember(rules, targets) { rules.plan(targets) }
    val renames = plan.mapNotNull { (target, newName) -> newName?.let { target to it } }
    val scroll = rememberScrollState()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Advanced rename", style = LemonType.heading) },
        text = {
            Column(
                Modifier
                    .heightIn(max = DialogContentMaxHeight)
                    .scrollIndicator(scroll)
                    .padding(start = 14.dp)
                    .verticalScroll(scroll),
            ) {
                ToggleRow(
                    title = "Keep original name",
                    description = "Off starts every name from nothing.",
                    checked = rules.keepOriginal,
                ) { rules = rules.copy(keepOriginal = it) }
                FieldLabel("Find & replace")
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LemonTextField(
                        value = rules.find,
                        onValueChange = { rules = rules.copy(find = it) },
                        modifier = Modifier.weight(1f),
                        placeholder = "Find",
                    )
                    LemonTextField(
                        value = rules.replace,
                        onValueChange = { rules = rules.copy(replace = it) },
                        modifier = Modifier.weight(1f),
                        placeholder = "Replace",
                    )
                }
                ToggleRow(title = "Match case", checked = rules.caseSensitive) {
                    rules = rules.copy(caseSensitive = it)
                }
                FieldLabel("Remove words")
                Spacer(Modifier.height(4.dp))
                LemonTextField(
                    value = rules.removeWords,
                    onValueChange = { rules = rules.copy(removeWords = it) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = "Space, comma or semicolon between words",
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        FieldLabel("Prefix")
                        Spacer(Modifier.height(4.dp))
                        LemonTextField(
                            value = rules.prefix,
                            onValueChange = { rules = rules.copy(prefix = it) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        FieldLabel("Suffix")
                        Spacer(Modifier.height(4.dp))
                        LemonTextField(
                            value = rules.suffix,
                            onValueChange = { rules = rules.copy(suffix = it) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                ToggleRow(title = "Numbering", checked = rules.numbering) {
                    rules = rules.copy(numbering = it)
                }
                if (rules.numbering) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            FieldLabel("Start")
                            Spacer(Modifier.height(4.dp))
                            LemonTextField(
                                value = rules.numberStart.toString(),
                                onValueChange = {
                                    it.toIntOrNull()?.let { n -> rules = rules.copy(numberStart = n) }
                                },
                                placeholder = "1",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            FieldLabel("Step")
                            Spacer(Modifier.height(4.dp))
                            LemonTextField(
                                value = rules.numberStep.toString(),
                                onValueChange = {
                                    it.toIntOrNull()?.let { n ->
                                        rules = rules.copy(numberStep = n.coerceAtLeast(1))
                                    }
                                },
                                placeholder = "1",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            FieldLabel("Digits")
                            Spacer(Modifier.height(4.dp))
                            LemonTextField(
                                value = rules.numberPadding.toString(),
                                onValueChange = {
                                    it.toIntOrNull()?.let { n -> rules = rules.copy(numberPadding = n) }
                                },
                                placeholder = "3",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                    }
                    ToggleRow(title = "Number before the name", checked = rules.numberBefore) {
                        rules = rules.copy(numberBefore = it)
                    }
                }
                Spacer(Modifier.height(10.dp))
                FieldLabel("Preview")
                Spacer(Modifier.height(4.dp))
                plan.forEach { (target, newName) ->
                    Text(
                        "${target.name} \u2192 ${newName ?: "(removed)"}",
                        style = LemonType.small,
                        color = if (newName == null) colors.mutedForeground else colors.foreground,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = renames.isNotEmpty(),
                onClick = { onApply(renames) },
            ) {
                Text(
                    if (renames.isEmpty()) "Rename" else "Rename ${renames.size}",
                    color = if (renames.isNotEmpty()) colors.primary else colors.mutedForeground,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = colors.primary) }
        },
        containerColor = colors.popover,
    )
}
