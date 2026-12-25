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

@Composable
internal fun TitleBar(
    projectName: String,
    subtitle: String,
    canUndo: Boolean,
    canRedo: Boolean,
    onPages: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onProperties: () -> Unit,
) {
    val colors = LocalLemon.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(BarHeight)
            .background(colors.titlebar)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GhostIconButton(Icons.Filled.ViewSidebar, "Open pages", onClick = onPages)
        Box(
            Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.primary.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            Text("小", style = LemonType.tiny, color = colors.primary)
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                literalText(projectName),
                style = LemonType.label,
                color = colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                literalText(subtitle),
                style = LemonType.tiny,
                color = colors.mutedForeground,
                maxLines = 1,
            )
        }
        GhostIconButton(Icons.Filled.Undo, "Undo", size = 34, enabled = canUndo, onClick = onUndo)
        GhostIconButton(Icons.Filled.Redo, "Redo", size = 34, enabled = canRedo, onClick = onRedo)
        GhostIconButton(Icons.Filled.Tune, "Open properties", size = 34, onClick = onProperties)
    }
}

@Composable
internal fun EmptyCanvas(onImport: () -> Unit, onPages: () -> Unit) {
    val colors = LocalLemon.current
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "No page open. Select or import a page to begin.",
            style = LemonType.body,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Import pages", onClick = onImport)
            GhostIconButton(Icons.Filled.ViewSidebar, "Open pages", size = 34, onClick = onPages)
        }
    }
}

/**
 * An invisible strip along a canvas edge. A horizontal drag that clears the
 * threshold opens a side surface: rightwards from the left edge for the pages
 * drawer, leftwards from the right edge for Properties.
 */
@Composable
internal fun EdgeSwipe(
    modifier: Modifier,
    direction: Int,
    onSwipe: () -> Unit,
) {
    val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 44.dp.toPx() }
    Box(
        // The system back gesture owns the screen edges in gesture navigation;
        // reserve this strip so the drawer/Properties swipe reaches the app.
        modifier
            .systemGestureExclusion()
            .pointerInput(onSwipe, direction) {
            var total = 0f
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = { if (total * direction >= threshold) onSwipe() },
                onDragCancel = { total = 0f },
            ) { change, dragAmount ->
                total += dragAmount
                change.consume()
            }
        },
    )
}
