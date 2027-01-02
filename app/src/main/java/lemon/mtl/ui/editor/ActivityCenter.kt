package lemon.mtl.ui.editor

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import lemon.mtl.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import lemon.mtl.domain.estimateRemainingMs
import lemon.mtl.domain.formatDuration
import lemon.mtl.model.ActivityEntry
import lemon.mtl.model.ActivityState
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import kotlin.random.Random

/**
 * The run's progress as a strip directly under the processing bar, not a
 * floating card: a dot, the current step, its percentage and a stop button,
 * with a hairline progress rule across the full width.
 */
@Composable
fun ProcessingStrip(
    entries: List<ActivityEntry>,
    onStop: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onDismiss: (String) -> Unit,
    onUndo: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entries.isEmpty()) return
    val colors = LocalLemon.current
    Column(modifier.fillMaxWidth().background(colors.toolbar)) {
        entries.forEach { entry ->
            ProcessingRow(
                entry, onStop, onPause, onResume, onDismiss, onUndo,
                STRIP_ROW_HEIGHT, showDetail = true,
            )
        }
    }
}

/**
 * The project list's process panel: a heading, then the entries, three rows at
 * most with those rows scrolling past that (1.258). It sits in the footer above
 * the separator, so a run starting grows the panel upward instead of pushing
 * every project row down, and *Close Lemon MTL* below it never moves. The rows
 * are the only part that scrolls. The canvas keeps [ProcessingStrip].
 */
@Composable
fun ProcessingPanel(
    entries: List<ActivityEntry>,
    onStop: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onDismiss: (String) -> Unit,
    onUndo: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entries.isEmpty()) return
    Column(modifier.fillMaxWidth()) {
        RunProgressHeader(entries)
        Column(
            Modifier
                .fillMaxWidth()
                // About three rows; a row is a line or a line plus its detail, so
                // the cap is three tall rows rather than three fixed heights.
                .heightIn(max = (PANEL_ROWS * 50).dp)
                .verticalScroll(rememberScrollState()),
        ) {
            entries.forEach { entry ->
                ProcessingRow(
                    entry, onStop, onPause, onResume, onDismiss, onUndo,
                    PANEL_ROW_HEIGHT, showDetail = true,
                )
            }
        }
    }
}

/**
 * One thin line above the project list's entries: the estimated time left of
 * the running job, or the finished duration while its result row is still up.
 * It stays out of the way until progress makes an estimate meaningful.
 */
@Composable
private fun RunProgressHeader(entries: List<ActivityEntry>) {
    // Any running job that reports progress gets the estimate, not only a run:
    // an export reports a fraction per page and a batch import one per file, so
    // the same maths applies to all of them (1.512). A paused or queued job
    // keeps its ETA on screen too (1.536): activeElapsed is frozen while it is
    // not running, so the number waits with it instead of disappearing.
    val active = entries.firstOrNull {
        (it.state == ActivityState.RUNNING ||
            it.state == ActivityState.PAUSED ||
            it.state == ActivityState.QUEUED) &&
            it.progress > 0.01f
    }
    val finished = if (active == null) {
        entries.filter {
            it.durationMs > 0L && it.finishedAt > 0L &&
                (it.state == ActivityState.DONE ||
                    it.state == ActivityState.FAILED ||
                    it.state == ActivityState.STOPPED)
        }.maxByOrNull { it.finishedAt }
    } else {
        null
    }
    if (active == null && finished == null) return
    val colors = LocalLemon.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val ticking = active?.state == ActivityState.RUNNING
    LaunchedEffect(active?.id, active?.state) {
        while (ticking) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val line = if (active != null) {
        val remaining = estimateRemainingMs(
            active.activeElapsed(now),
            active.progress,
        ) ?: return
        "ETA: ${formatDuration(remaining, roundUpSeconds = true)}"
    } else {
        "Finished in ${formatDuration(finished!!.durationMs.coerceAtLeast(1000L))}"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            line,
            style = LemonType.tiny,
            color = colors.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How many entries the project list shows before its rows scroll. */
private const val PANEL_ROWS = 3

/** The canvas strip's row: as tall as the page bar's controls above it. */
private val STRIP_ROW_HEIGHT = 30.dp

/** The project list's row: a little tighter, since it sits under the list. */
private val PANEL_ROW_HEIGHT = 26.dp

/** One entry, shared by the canvas strip and the project list's panel. */
@Composable
private fun ProcessingRow(
    entry: ActivityEntry,
    onStop: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onDismiss: (String) -> Unit,
    onUndo: (String) -> Unit,
    height: Dp,
    showDetail: Boolean,
) {
    val colors = LocalLemon.current
    val display = displayedProgress(entry)
    // A second line needs the air. One line keeps the row at the page bar's
    // height, which is what made it look right beside it (1.272).
    val twoLines = showDetail && entry.detail.isNotBlank()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = height)
            // The rule is drawn inside the row's height, on its bottom edge. As
            // a sibling below the row it added two pixels of its own and made
            // the gap under the text look bigger than the one above it (1.261).
            .drawWithContent {
                drawContent()
                if (entry.state == ActivityState.RUNNING || entry.state == ActivityState.PAUSED) {
                    val rule = 2.dp.toPx()
                    val top = size.height - rule
                    drawRect(
                        color = colors.muted,
                        topLeft = Offset(0f, top),
                        size = Size(size.width, rule),
                    )
                    drawRect(
                        color = if (entry.state == ActivityState.RUNNING) {
                            colors.primary
                        } else {
                            colors.mutedForeground
                        },
                        topLeft = Offset(0f, top),
                        size = Size(size.width * display.coerceIn(0f, 1f), rule),
                    )
                }
            }
            .padding(horizontal = 10.dp, vertical = if (twoLines) 7.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(
                    when (entry.state) {
                        ActivityState.RUNNING -> colors.primary
                        ActivityState.QUEUED -> colors.primary.copy(alpha = 0.65f)
                        ActivityState.PAUSED -> colors.primary.copy(alpha = 0.55f)
                        ActivityState.DONE -> colors.primary.copy(alpha = 0.45f)
                        ActivityState.FAILED -> colors.destructive
                        ActivityState.STOPPED -> colors.mutedForeground
                    },
                ),
        )
        Spacer(Modifier.width(8.dp))
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                entry.title,
                style = LemonType.label,
                color = if (entry.state == ActivityState.FAILED) colors.destructive else colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // The detail is what the title cannot say: where an export went, or
            // why an import failed. Both bars draw it (1.269).
            if (twoLines) {
                Spacer(Modifier.height(4.dp))
                Text(
                    entry.detail,
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        when (entry.state) {
            ActivityState.RUNNING -> {
                Text(
                    "${(display * 100).toInt()}%",
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                )
                Spacer(Modifier.width(4.dp))
                // The page in flight finishes before the pause lands.
                if (entry.pausable) {
                    GhostIconButton(
                        Icons.Filled.Pause,
                        "Pause",
                        size = 22,
                        tint = colors.mutedForeground,
                        onClick = { onPause(entry.id) },
                    )
                    Spacer(Modifier.width(6.dp))
                }
                if (entry.stoppable) {
                    GhostIconButton(
                        Icons.Filled.Stop,
                        "Stop",
                        size = 22,
                        tint = colors.mutedForeground,
                        onClick = { onStop(entry.id) },
                    )
                }
            }

            ActivityState.QUEUED -> {
                Text(
                    "In queue",
                    style = LemonType.tiny,
                    color = colors.primary.copy(alpha = 0.65f),
                )
                Spacer(Modifier.width(6.dp))
                if (entry.stoppable) {
                    GhostIconButton(
                        Icons.Filled.Stop,
                        "Stop",
                        size = 22,
                        tint = colors.mutedForeground,
                        onClick = { onStop(entry.id) },
                    )
                }
            }

            ActivityState.PAUSED -> {
                Text(
                    "Paused",
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                )
                Spacer(Modifier.width(6.dp))
                GhostIconButton(
                    Icons.Filled.PlayArrow,
                    "Resume",
                    size = 22,
                    tint = colors.primary,
                    onClick = { onResume(entry.id) },
                )
                // A gap, so Stop is not a mis-tap on Resume.
                Spacer(Modifier.width(6.dp))
                GhostIconButton(
                    Icons.Filled.Stop,
                    "Stop",
                    size = 22,
                    tint = colors.mutedForeground,
                    onClick = { onStop(entry.id) },
                )
            }

            else -> {
                // A result the user may want back in one tap (1.530): a word,
                // not an icon, so it reads as an offer rather than a control
                // that was always there.
                if (entry.state == ActivityState.DONE && entry.undoable) {
                    // A compact word, not Material's TextButton: its 48 dp
                    // minimum touch target made this row twice as tall as every
                    // other result line (1.535), the same reason Archived and
                    // the recycle bins use a clickable Text for Restore.
                    Text(
                        "Undo",
                        style = LemonType.tiny,
                        color = colors.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onUndo(entry.id) }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    Spacer(Modifier.width(2.dp))
                }
                Text(
                    when (entry.state) {
                        ActivityState.DONE -> "Done"
                        ActivityState.FAILED -> "Failed"
                        ActivityState.STOPPED -> "Stopped"
                        else -> ""
                    },
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                )
                GhostIconButton(
                    Icons.Filled.Close,
                    "Dismiss",
                    size = 22,
                    onClick = { onDismiss(entry.id) },
                )
            }
        }
    }
}

/**
 * The value the strip shows, which is the model's [ActivityEntry.progress] with
 * a small randomised creep ahead of it.
 *
 * A single native call can block for seconds — one 528 px detection pass, the
 * ONNX encoder of an OCR batch, one LaMa tile — and a bar that sits still reads
 * as a hung app. While the real value is unchanged this walks forward by a
 * random 0.15-0.5 % every 110-260 ms, never more than 8 points past the last
 * real value and never past 97 %, so it still finishes where the run finishes.
 * A new real value is caught up with in a couple of frames, and a stage that
 * restarts (detection 100 % -> OCR 0 %) snaps back down rather than lying.
 *
 * Display only: the notification keeps the real numbers.
 */
@Composable
private fun displayedProgress(entry: ActivityEntry): Float {
    val real by rememberUpdatedState(entry.progress.coerceIn(0f, 1f))
    var shown by remember(entry.id) { mutableFloatStateOf(entry.progress.coerceIn(0f, 1f)) }
    LaunchedEffect(entry.id, entry.state) {
        if (entry.state != ActivityState.RUNNING) {
            shown = real
            return@LaunchedEffect
        }
        val random = Random(entry.id.hashCode())
        while (true) {
            delay(110L + random.nextLong(0, 150))
            val target = real
            shown = when {
                target >= 1f -> 1f
                // A stage reset: the real value fell well below what was shown.
                target + 0.08f < shown -> target
                // A real update: close most of the gap this tick.
                shown < target -> minOf(target, shown + (target - shown) * 0.45f + 0.002f)
                // Nothing new: creep toward the cap, never past it.
                else -> minOf(0.97f, target + 0.08f, shown + 0.0015f + random.nextFloat() * 0.0035f)
            }
        }
    }
    return shown
}
