package lemon.mtl.ui.start

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import lemon.mtl.domain.ReplaceScope
import lemon.mtl.domain.literalText
import lemon.mtl.ui.components.AlertDialog
import lemon.mtl.ui.components.DialogContentMaxHeight
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.Text
import lemon.mtl.ui.components.ToggleRow
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The first step of the project list's Find & replace: what text to look for,
 * what to put in its place, where to look, and whether case matters. The
 * caller asks for confirmation before anything is written.
 */
@Composable
internal fun FindReplaceDialog(
    projectNames: List<String>,
    onDismiss: () -> Unit,
    onContinue: (
        find: String,
        replace: String,
        caseSensitive: Boolean,
        wordOnly: Boolean,
        scope: ReplaceScope,
    ) -> Unit,
) {
    val colors = LocalLemon.current
    var find by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }
    var wordOnly by remember { mutableStateOf(true) }
    var scope by remember { mutableStateOf(ReplaceScope.TRANSLATION) }
    val canReplace = find.isNotEmpty() && find != replace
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
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = DialogContentMaxHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(target, style = LemonType.small, color = colors.mutedForeground)
                Spacer(Modifier.height(8.dp))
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
                Spacer(Modifier.height(10.dp))
                FieldLabel("Replace in")
                Spacer(Modifier.height(4.dp))
                ScopePill(scope) { scope = it }
                Spacer(Modifier.height(6.dp))
                ToggleRow(
                    title = "Case sensitive",
                    description = "Match upper and lower case exactly.",
                    checked = caseSensitive,
                    onCheckedChange = { caseSensitive = it },
                )
                ToggleRow(
                    title = "Replace word only",
                    description = "Replaces only whole words: spaces or symbols (or the text edge) must surround the match, so **M → N** doesn't make **Member → Nenber**.",
                    checked = wordOnly,
                    onCheckedChange = { wordOnly = it },
                )
            }
        },
        dismissButton = {
            TextButton(
                enabled = canReplace,
                onClick = { onContinue(find, replace, caseSensitive, wordOnly, scope) },
            ) {
                Text(
                    "Replace",
                    color = if (canReplace) colors.primary else colors.mutedForeground.copy(alpha = 0.45f),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        containerColor = colors.popover,
    )
}

@Composable
private fun ScopePill(
    selected: ReplaceScope,
    onSelect: (ReplaceScope) -> Unit,
) {
    val colors = LocalLemon.current
    val options = listOf(
        ReplaceScope.SOURCE to "Source",
        ReplaceScope.TRANSLATION to "Translation",
        ReplaceScope.BOTH to "Both",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.muted)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for ((option, label) in options) {
            val active = selected == option
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (active) colors.primary else Color.Transparent)
                    .clickable { onSelect(option) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = LemonType.small,
                    color = if (active) colors.primaryForeground else colors.foreground,
                )
            }
        }
    }
}
