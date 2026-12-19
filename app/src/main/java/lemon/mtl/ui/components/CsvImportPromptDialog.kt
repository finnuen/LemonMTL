package lemon.mtl.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import lemon.mtl.domain.literalText
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * Asks how a returned translation CSV should meet existing translations.
 * The safe choice is the top row; overwriting is the explicit second row.
 */
@Composable
fun CsvImportPromptDialog(
    projectNames: List<String>,
    onFillEmpty: () -> Unit,
    onOverwrite: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val target = when (projectNames.size) {
        0 -> "This project"
        1 -> "**${literalText(projectNames.single())}**"
        else -> "${projectNames.size} projects"
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(),
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 280.dp, max = 560.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = colors.popover,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
            ) {
                Text("Import translations", style = LemonType.heading, color = colors.foreground)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Some text boxes in $target already have translations. Choose how to apply the CSV.",
                    style = LemonType.body,
                    color = colors.foreground,
                )
                Spacer(Modifier.height(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(
                        text = "Only fill empty translation",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onFillEmpty,
                    )
                    OutlineButton(
                        text = "Overwrite existing translation",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onOverwrite,
                    )
                }
            }
        }
    }
}
