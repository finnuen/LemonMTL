package lemon.mtl.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The cleanup overlay's opacity, opened by holding the page bar's eye.
 *
 * A row above the page bar rather than a sheet: the number is judged against
 * the page, so the control must not cover it. It keeps a local draft and
 * writes the setting on release, like the brush strip's cleanup slider - the
 * two edit the same preference and must look the same.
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
            .fillMaxWidth()
            .height(40.dp)
            .background(colors.toolbar)
            .padding(start = 14.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Cleanup", style = LemonType.tiny, color = colors.mutedForeground)
        Slider(
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = { onOpacityChange(draft) },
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
