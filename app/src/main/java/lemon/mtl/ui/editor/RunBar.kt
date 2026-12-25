package lemon.mtl.ui.editor

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import lemon.mtl.ui.components.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import lemon.mtl.domain.RunScope
import lemon.mtl.domain.literalText
import lemon.mtl.model.Scope
import lemon.mtl.model.Stage
import lemon.mtl.render.FontProvider
import lemon.mtl.render.PageRenderer
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.PrimaryButton
import lemon.mtl.ui.editor.canvas.CanvasComposite
import lemon.mtl.ui.editor.canvas.CanvasInteraction
import lemon.mtl.ui.editor.canvas.CanvasViewport
import lemon.mtl.ui.editor.canvas.maskOverlay
import lemon.mtl.ui.icons.BroomIcon
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.BackgroundRuns
import lemon.mtl.vm.LemonViewModel
import lemon.mtl.vm.ReadOnlySource
import lemon.mtl.vm.RunStatus
import lemon.mtl.vm.SettingsState
import lemon.mtl.vm.Tool
import lemon.mtl.vm.UiState

/**
 * Scope plus the enabled stages, numbered in pipeline order:
 * 1 Detection, 2 OCR, 3 Inpainting, 4 Translation.
 *
 * The run control is deliberately twice a normal button's width: while a run
 * is going it is the stop-and-pause control, and a small target there is a
 * mis-tap waiting to happen.
 */
@Composable
internal fun RunBar(
    scope: Scope,
    stages: Set<Stage>,
    canRun: Boolean,
    editing: Boolean,
    runStatus: RunStatus,
    tool: Tool,
    selectedTexts: Set<String>,
    textsTouchable: Boolean,
    onBroom: () -> Unit,
    onDeleteSelected: () -> Unit,
    /** A hold on the trash also clears the boxes' cleanup areas (1.200, 400 ms in 1.390). */
    onDeleteSelectedWithCleanup: () -> Unit,
    onOpenProcessing: () -> Unit,
    onRun: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
) {
    val colors = LocalLemon.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(BarHeight)
            .background(colors.toolbar)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .height(30.dp)
                .alpha(if (editing) 0.45f else 1f)
                // Content width, not the bar's leftover: a stretched pill put
                // all its spare room on the right, so the inset there was
                // wider than the 8 dp on the left. The trash takes the rest.
                .clip(RoundedCornerShape(8.dp))
                .background(colors.foreground.copy(alpha = 0.06f))
                .clickable(enabled = !editing) { onOpenProcessing() }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                scope.label,
                style = LemonType.tiny,
                color = colors.mutedForeground,
                maxLines = 1,
            )
            Text("  ·  ", style = LemonType.tiny, color = colors.mutedForeground)
            Stage.values().forEach { stage ->
                // Detection places boxes; a textbox scope already has one.
                val enabled = stage in stages && (stage != Stage.DETECTION || scope != Scope.SELECTED_TEXT)
                Box(
                    Modifier
                        .padding(horizontal = 1.5.dp)
                        .size(17.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (enabled) colors.primary.copy(alpha = 0.16f)
                            else colors.foreground.copy(alpha = 0.05f),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${stage.ordinal + 1}",
                        style = LemonType.tiny,
                        color = if (enabled) colors.primary else colors.mutedForeground.copy(alpha = 0.6f),
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        // Deleting a box is a button, not a gesture: tap, double tap and
        // long press already mean select, edit and menu, and a hidden delete
        // in that set is a trap. With a selection the button is the trash;
        // with none it is the broom that enters delete-text-box mode (1.390).
        val broomMode = tool == Tool.BROOM
        if (broomMode || selectedTexts.isEmpty()) {
            BroomControl(
                enabled = textsTouchable,
                active = broomMode,
                modifier = Modifier.weight(1f),
                onClick = onBroom,
            )
        } else {
            TrashControl(
                enabled = true,
                modifier = Modifier.weight(1f),
                onTap = onDeleteSelected,
                onHold = onDeleteSelectedWithCleanup,
            )
        }
        Spacer(Modifier.width(8.dp))
        RunControl(
            status = runStatus,
            enabled = canRun && !editing,
            disabled = editing,
            onRun = onRun,
            onPause = onPause,
            onResume = onResume,
            onStop = onStop,
        )
    }
}

/** How long the trash button must be held to clear cleanup too (1.390). */
internal const val TRASH_HOLD_MS = 400L

/**
 * The delete button beside Run: the same shape, height and fill weight, in
 * the destructive colour and wide enough for the icon alone. A bare icon
 * between two filled buttons read as an accident.
 *
 * A quick tap deletes the boxes; a 400 ms hold also clears their cleanup areas
 * (1.200; hold shortened from 500 ms in 1.390), which brings the artwork back
 * under them. The hold timer is explicit so the threshold is exact rather than
 * the platform's long-press timeout.
 */
@Composable
internal fun TrashControl(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
    onHold: () -> Unit,
) {
    val colors = LocalLemon.current
    val currentTap by rememberUpdatedState(onTap)
    val currentHold by rememberUpdatedState(onHold)
    val description = "Delete the selected text boxes. Hold to also clear their cleanup."
    Row(
        modifier
            .height(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) colors.destructive.copy(alpha = 0.85f) else colors.muted)
            .semantics {
                role = Role.Button
                contentDescription = description
                onClick(label = "Delete selected text boxes") {
                    if (enabled) {
                        currentTap()
                        true
                    } else {
                        false
                    }
                }
                onLongClick(label = "Delete and clear cleanup") {
                    if (enabled) {
                        currentHold()
                        true
                    } else {
                        false
                    }
                }
            }
            .then(
                if (enabled) {
                    Modifier.pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                var held = false
                                coroutineScope {
                                    val hold = launch {
                                        delay(TRASH_HOLD_MS)
                                        held = true
                                        currentHold()
                                    }
                                    val released = tryAwaitRelease()
                                    hold.cancel()
                                    if (released && !held) currentTap()
                                }
                            },
                        )
                    }
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Filled.Delete,
            contentDescription = null,
            tint = if (enabled) Color.White else colors.mutedForeground,
            modifier = Modifier.size(15.dp),
        )
    }
}

/**
 * The broom button beside Run when no text box is selected (1.390): tap it to
 * enter delete-text-box mode, tap it again to leave. In broom mode a tap on a
 * text box deletes the box alone and a 200 ms hold deletes its cleanup too.
 */
@Composable
internal fun BroomControl(
    enabled: Boolean,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalLemon.current
    val background = when {
        !enabled -> colors.muted
        active -> colors.destructive.copy(alpha = 0.85f)
        else -> colors.primary.copy(alpha = 0.85f)
    }
    val description = when {
        !enabled -> "Broom mode is unavailable while layers are hidden."
        active -> "Broom mode is on. Tap to leave broom mode."
        else -> "Turn on broom mode to delete text boxes by tapping each box."
    }
    Row(
        modifier
            .height(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .clickable(enabled = enabled) { onClick() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            BroomIcon,
            contentDescription = description,
            tint = if (enabled) Color.White else colors.mutedForeground,
            modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * Run, or Stop | Pause / Stop | Paused, at twice a normal button's width.
 * [enabled] is false when no stage is ticked: there is nothing to run.
 */
@Composable
internal fun RunControl(
    status: RunStatus,
    enabled: Boolean,
    disabled: Boolean = false,
    onRun: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
) {
    val colors = LocalLemon.current
    val width = 128.dp
    val shape = RoundedCornerShape(8.dp)
    if (status == RunStatus.RUNNING || status == RunStatus.PAUSED || status == RunStatus.QUEUED) {
        Row(
            Modifier
                .width(width)
                .height(30.dp)
                .alpha(if (disabled) 0.45f else 1f)
                .clip(shape)
                .background(colors.primary.copy(alpha = 0.85f)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(enabled = !disabled) { onStop() },
                contentAlignment = Alignment.Center,
            ) {
                Text("Stop", style = LemonType.label, color = colors.primaryForeground)
            }
            Box(
                Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(colors.primaryForeground.copy(alpha = 0.35f)),
            )
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(enabled = !disabled) {
                        if (status == RunStatus.PAUSED) onResume() else onPause()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (status == RunStatus.PAUSED) "Resume" else "Pause",
                    style = LemonType.label,
                    color = colors.primaryForeground,
                )
            }
        }
    } else {
        val active = enabled && !disabled
        Row(
            Modifier
                .width(width)
                .height(30.dp)
                .alpha(if (disabled) 0.45f else 1f)
                .clip(shape)
                .background(if (active) colors.primary.copy(alpha = 0.85f) else colors.muted)
                .then(
                    if (active) Modifier.clickable { onRun() } else Modifier,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            val foreground = if (active) colors.primaryForeground else colors.mutedForeground
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = "Run",
                tint = foreground,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text("Run", style = LemonType.label, color = foreground)
        }
    }
}
