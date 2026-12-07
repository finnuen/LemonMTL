package lemon.mtl.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The cleanup overlay's opacity, opened by holding the page bar's eye.
 *
 * A card floating over the bottom of the canvas, not a row in the column:
 * a row would take 40 dp from the canvas, and the page would shift the moment
 * the slider opened (the progress strip is an overlay for the same reason).
 *
 * It is the *view's* value, separate from the brush strip's (which belongs to
 * the eraser and the remove brush): judging a fill and looking at the page sit
 * at different strengths. The slider writes as the finger moves, so the page
 * darkens with the thumb instead of a frame after it lifts.
 */
@Composable
fun CleanupOpacityBar(
    opacity: Float,
    onOpacityChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLemon.current
    var draft by remember(opacity) { mutableFloatStateOf(opacity) }
    Row(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.popover)
            .border(1.dp, colors.border.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
            .padding(start = 14.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Cleanup", style = LemonType.tiny, color = colors.mutedForeground)
        Slider(
            value = draft,
            onValueChange = {
                draft = it
                onOpacityChange(it)
            },
            valueRange = 0f..1f,
            modifier = Modifier
                .padding(horizontal = 10.dp)
                .weight(1f)
                .height(28.dp),
            colors = SliderDefaults.colors(
                thumbColor = colors.primary,
                activeTrackColor = colors.primary,
                inactiveTrackColor = colors.muted,
            ),
        )
        Text(
            "${(draft * 100).toInt()}%",
            style = LemonType.tiny,
            color = colors.mutedForeground,
            textAlign = TextAlign.End,
            modifier = Modifier.width(38.dp),
        )
    }
}
