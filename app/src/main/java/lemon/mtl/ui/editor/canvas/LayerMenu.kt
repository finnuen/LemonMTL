package lemon.mtl.ui.editor.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import lemon.mtl.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The menu a long press on a text box opens: Select (or Deselect when the box
 * was already selected), Process, Copy, Hide, Delete.
 *
 * One row of actions at the point that was held, clamped inside the canvas so
 * an edge press still shows the whole menu. A tap anywhere else closes it; that
 * scrim is drawn under the row, so the actions win the tap. Select/Deselect
 * changes only the held box; the other actions target the selected boxes.
 */
@Composable
fun LayerMenuOverlay(
    at: Offset,
    canvasWidth: Int,
    canvasHeight: Int,
    /** The held box was already selected before the press: the first action removes it. */
    selected: Boolean,
    onSelect: () -> Unit,
    onHide: () -> Unit,
    onDelete: () -> Unit,
    /** Copy the target boxes' translation (or source when blank) to the clipboard (1.421). */
    onCopy: () -> Unit,
    /** Run stages 2-5 on the selected boxes (1.405). */
    onProcess: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    // Back closes the menu first; without this it fell through to the editor's
    // root handler and asked whether to close the whole project.
    BackHandler { onDismiss() }
    val density = LocalDensity.current
    // Leave the held point just outside the row: the long press that opened the
    // menu is still under the finger, and its release must not land on the
    // first action. The row is measured first, so a long label or a larger
    // font size is still clamped inside the canvas (1.415). Prefer the space
    // above the finger; near the top edge fall back below it.
    val xGap = with(density) { 10.dp.toPx() }
    val yGap = with(density) { 30.dp.toPx() }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
        SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
            val placeable = subcompose(Unit) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.popover)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MenuItem(if (selected) "Deselect" else "Select", colors.foreground, onSelect)
                    MenuItem("Process", colors.foreground, onProcess)
                    MenuItem("Copy", colors.foreground, onCopy)
                    MenuItem("Hide", colors.foreground, onHide)
                    MenuItem("Delete", colors.destructive, onDelete)
                }
            }.first().measure(Constraints())
            val width = placeable.width
            val height = placeable.height
            val canvasWidth = constraints.maxWidth
            val canvasHeight = constraints.maxHeight
            val maxX = (canvasWidth - width).coerceAtLeast(0)
            val maxY = (canvasHeight - height).coerceAtLeast(0)
            val x = (at.x + xGap).roundToInt().coerceIn(0, maxX)
            val above = at.y - yGap - height
            val y = if (above >= 0f) {
                above.roundToInt().coerceIn(0, maxY)
            } else {
                (at.y + yGap).roundToInt().coerceIn(0, maxY)
            }
            layout(canvasWidth, canvasHeight) {
                placeable.place(IntOffset(x, y))
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        style = LemonType.label,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}
