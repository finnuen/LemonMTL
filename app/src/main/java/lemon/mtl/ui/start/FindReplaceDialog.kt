package lemon.mtl.ui.start

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lemon.mtl.domain.literalText
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.Text
import lemon.mtl.ui.components.ToggleRow
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The first step of the project list's Find & replace: what text to look for,
 * what to put in its place, and whether case matters. The caller asks for
 * confirmation before anything is written.
 */
@Composable
internal fun FindReplaceDialog(
    projectNames: List<String>,
    onDismiss: () -> Unit,
    onContinue: (find: String, replace: String, caseSensitive: Boolean) -> Unit,
) {
    val colors = LocalLemon.current
    var find by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }
    val target = when (projectNames.size) {
        0 -> "No projects selected."
        1 -> "In **${literalText(projectNames.single())}**."
        else -> "In ${projectNames.size} projects: " +
            projectNames.joinToString(", ") { "**${literalText(it)}**" }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Find & replace", style = LemonType.heading) },
        text = {
            Column {
                Text(target, style = LemonType.small, color = colors.mutedForeground)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Replaces matches in both source and translation text.",
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                )
                Spacer(Modifier.height(10.dp))
                FieldLabel("Find")
                Spacer(Modifier.height(4.dp))
                LemonTextField(
                    value = find,
                    onValueChange = { find = it },
                    placeholder = "Text to find",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                FieldLabel("Replace with")
                Spacer(Modifier.height(4.dp))
                LemonTextField(
                    value = replace,
                    onValueChange = { replace = it },
                    placeholder = "Replacement text",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                ToggleRow(
                    title = "Case sensitive",
                    description = "Match upper and lower case exactly.",
                    checked = caseSensitive,
                    onCheckedChange = { caseSensitive = it },
                )
            }
        },
        dismissButton = {
            TextButton(
                enabled = find.isNotEmpty(),
                onClick = { onContinue(find, replace, caseSensitive) },
            ) { Text("Replace\u2026", color = colors.primary) }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        containerColor = colors.popover,
    )
}
