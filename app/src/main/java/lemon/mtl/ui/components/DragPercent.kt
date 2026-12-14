package lemon.mtl.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import kotlin.math.roundToInt

/**
 * A compact percentage box that slides under a horizontal drag, like finnCrop's
 * volume box (1.347): no track, the label and the number are the control.
 *
 * 2 dp of travel is one percent, so a full 0-100 % sweep is 200 dp - long
 * enough to land on a value, short enough to cross in one swipe. The value is
 * written as the finger moves, so the layer follows it; the number is rounded
 * for display only. The background fills to the value, so the level reads at a
 * glance as well as from the number (1.348).
 */
@Composable
fun DragPercent(
    label: String,
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLemon.current
    val density = LocalDensity.current
    val latestChange by rememberUpdatedState(onChange)
    var draft by remember { mutableFloatStateOf(value) }
    // An outside change wins, but the state object stays the same: the drag
    // detector holds it, and re-keying it would leave the detector writing to
    // a state the composition no longer reads.
    LaunchedEffect(value) { draft = value }
    val perPercent = with(density) { 2.dp.toPx() }
    Box(
        modifier
            .height(28.dp)
            .clip(RoundedCornerShape(7.dp))
            // The fill is the value: the well shows through the part not taken
            // yet, so the level reads at a glance as well as from the number.
            .drawBehind {
                drawRect(colors.well)
                drawRect(
                    color = colors.primary.copy(alpha = 0.20f),
                    size = Size(size.width * draft, size.height),
                )
            }
            .border(1.dp, colors.foreground.copy(alpha = 0.12f), RoundedCornerShape(7.dp))
            .pointerInput(perPercent) {
                detectDragGestures { change, drag ->
                    change.consume()
                    val next = (draft + drag.x / (perPercent * 100f)).coerceIn(0f, 1f)
                    draft = next
                    latestChange(next)
                }
            }
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "$label: ${(draft * 100).roundToInt()}%",
            style = LemonType.tiny,
            color = colors.foreground,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
    }
}
