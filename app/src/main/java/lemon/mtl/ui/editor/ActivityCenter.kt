package lemon.mtl.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.model.ActivityEntry
import lemon.mtl.model.ActivityState
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The run's progress as a strip directly under the processing bar, not a
 * floating card: a dot, the current step, its percentage and a stop button,
 * with a hairline progress rule across the full width.
 */
@Composable
fun ProcessingStrip(
    entries: List<ActivityEntry>,
    onStop: () -> Unit,
    onDismiss: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entries.isEmpty()) return
    val colors = LocalLemon.current
    Column(modifier.fillMaxWidth().background(colors.toolbar)) {
        entries.forEach { entry ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            when (entry.state) {
                                ActivityState.RUNNING -> colors.primary
                                ActivityState.DONE -> colors.primary.copy(alpha = 0.45f)
                                ActivityState.FAILED -> colors.destructive
                                ActivityState.STOPPED -> colors.mutedForeground
                            },
                        ),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    entry.title,
                    style = LemonType.label,
                    color = if (entry.state == ActivityState.FAILED) colors.destructive else colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                if (entry.state == ActivityState.RUNNING) {
                    Text(
                        "${(entry.progress.coerceIn(0f, 1f) * 100).toInt()}%",
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                    Spacer(Modifier.width(4.dp))
                    GhostIconButton(
                        Icons.Filled.Cancel,
                        "Stop",
                        size = 28,
                        tint = colors.mutedForeground,
                        onClick = onStop,
                    )
                } else {
                    Text(
                        when (entry.state) {
                            ActivityState.DONE -> "Done"
                            ActivityState.FAILED -> "Failed"
                            ActivityState.STOPPED -> "Stopped"
                            ActivityState.RUNNING -> ""
                        },
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                    GhostIconButton(
                        Icons.Filled.Close,
                        "Dismiss",
                        size = 28,
                        onClick = { onDismiss(entry.id) },
                    )
                }
            }
            if (entry.state == ActivityState.RUNNING) {
                LinearProgressIndicator(
                    progress = { entry.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = colors.primary,
                    trackColor = colors.muted,
                )
            }
        }
    }
}
