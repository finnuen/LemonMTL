package lemon.mtl.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import lemon.mtl.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.components.DragPercent
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The cleanup and mask opacity, opened by holding the page bar's eye.
 *
 * A card floating over the bottom of the canvas, not a row in the column:
 * a row would take 40 dp from the canvas, and the page would shift the moment
 * the control opened (the progress strip is an overlay for the same reason).
 * It is the same Opacity row as the brush strip (1.347): two sliding boxes,
 * *Cleanup* and *Mask*, writing the eye's own `cleanupOpacityView` and
 * `maskOpacityView`, so inspecting the page does not move a tool's levels
 * (1.349). While this card is open it previews the mask without changing the
 * persistent Properties mask eye (1.432); the Mask box stores the view opacity
 * for that preview and for when the Properties eye is on.
 */
@Composable
fun CleanupOpacityBar(
    opacity: Float,
    onOpacityChange: (Float) -> Unit,
    maskOpacity: Float,
    onMaskOpacity: (Float) -> Unit,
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Opacity", style = LemonType.tiny, color = colors.mutedForeground)
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DragPercent(
                label = "Cleanup",
                value = opacity,
                onChange = onOpacityChange,
                modifier = Modifier.weight(1f),
            )
            DragPercent(
                label = "Mask",
                value = maskOpacity,
                onChange = onMaskOpacity,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
