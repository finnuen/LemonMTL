package lemon.mtl.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import lemon.mtl.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import lemon.mtl.data.UpdateState
import lemon.mtl.ui.components.MarkdownText
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.PrimaryButton
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The update window: the release's own notes in a tall scroll, then four
 * full-width actions.
 *
 * "Ignore this update" remembers the tag, so the next launch stays quiet until
 * a newer release exists; "Remind me later" only closes this one.
 */
@Composable
fun UpdatePrompt(
    update: UpdateState,
    currentVersion: String,
    onIgnore: () -> Unit,
    onOpenPage: () -> Unit,
    onInstall: () -> Unit,
    onLater: () -> Unit,
) {
    val available = update.available ?: return
    val colors = LocalLemon.current
    val notesScroll = rememberScrollState()
    val progress = update.downloadProgress
    // The window fits its content; the old fixed height is now the cap.
    val maxHeight = with(LocalDensity.current) {
        (LocalWindowInfo.current.containerSize.height * 0.88f).toDp()
    }
    Dialog(
        onDismissRequest = onLater,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = maxHeight),
            shape = RoundedCornerShape(16.dp),
            color = colors.popover,
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    "Version ${available.latest} is available",
                    style = LemonType.heading,
                    color = colors.foreground,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "You have version $currentVersion.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .scrollIndicator(notesScroll)
                        .padding(start = 14.dp)
                        .verticalScroll(notesScroll),
                ) {
                    if (available.notes.isBlank()) {
                        Text(
                            "Release notes could not be loaded. Open the release page to read the notes.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                    } else {
                        MarkdownText(available.notes, skipParagraphs = true)
                    }
                    Spacer(Modifier.height(8.dp))
                }
                if (progress != null) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = colors.primary,
                        trackColor = colors.muted,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Downloading the update… ${(progress * 100).toInt()}%",
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                }
                update.notice?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, style = LemonType.tiny, color = colors.destructive)
                }
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineButton(
                        text = "Ignore this update",
                        modifier = Modifier.fillMaxWidth(),
                        enabled = progress == null,
                        onClick = onIgnore,
                    )
                    OutlineButton(
                        text = "Remind me later",
                        modifier = Modifier.fillMaxWidth(),
                        enabled = progress == null,
                        onClick = onLater,
                    )
                    OutlineButton(
                        text = "Download on GitHub",
                        modifier = Modifier.fillMaxWidth(),
                        enabled = progress == null,
                        onClick = onOpenPage,
                    )
                    PrimaryButton(
                        text = if (update.downloaded) {
                            "Update downloaded, install now"
                        } else {
                            "Download and install now"
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = progress == null,
                        onClick = onInstall,
                    )
                }
            }
        }
    }
}
