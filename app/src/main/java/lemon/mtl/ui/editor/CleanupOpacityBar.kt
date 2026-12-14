package lemon.mtl.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.components.DragPercent
import lemon.mtl.ui.theme.LocalLemon

/**
 * The cleanup overlay's opacity, opened by holding the page bar's eye.
 *
 * A card floating over the bottom of the canvas, not a row in the column:
 * a row would take 40 dp from the canvas, and the page would shift the moment
 * the control opened (the progress strip is an overlay for the same reason).
 * It is the same sliding Cleanup box as the brush strip (1.347, 1.348) and
 * writes `cleanupOpacityView` live, so the page follows the drag.
 */
@Composable
fun CleanupOpacityBar(
    opacity: Float,
    onOpacityChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLemon.current
    Row(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.popover)
            .border(1.dp, colors.border.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DragPercent(
            label = "Cleanup",
            value = opacity,
            onChange = onOpacityChange,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
