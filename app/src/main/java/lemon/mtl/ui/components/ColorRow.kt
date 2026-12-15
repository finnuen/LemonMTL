package lemon.mtl.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import lemon.mtl.data.ColorHistory
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * Two fixed swatches (black and white) followed by the colours the user has
 * actually picked, newest first, as desktop koharu shows under a colour field.
 *
 * The hex field keeps its text while focused and applies valid values live;
 * the history records the value when editing finishes, so typing a hex does
 * not fill it with every intermediate digit. The full colour box opens from
 * the button or the last swatch.
 *
 * [compact] is the one-line form for the brush strip: swatches and the colour
 * box only, no hex field.
 */
@Composable
fun ColorRow(
    value: Long,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    enabled: Boolean = true,
    onChange: (Long) -> Unit,
) {
    val colors = LocalLemon.current
    var pickerOpen by remember { mutableStateOf(false) }
    // A disabled row closes its colour box and stays closed if re-enabled (1.388).
    LaunchedEffect(enabled) { if (!enabled) pickerOpen = false }
    val history = ColorHistory.recent()
    val opaque = ((value ushr 24) and 0xFFL) != 0L
    val known = ColorHistory.DEFAULTS + history
    // A layer coloured before the history existed still shows its swatch.
    val swatches = if (opaque && known.none { it == value }) {
        ColorHistory.DEFAULTS + value + history
    } else {
        ColorHistory.DEFAULTS + history
    }

    fun apply(color: Long) {
        ColorHistory.remember(color)
        onChange(color)
    }

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            swatches.forEach { swatch ->
                val selected = opaque && swatch == value
                Box(
                    Modifier
                        .size(if (compact) 22.dp else 24.dp)
                        .clip(CircleShape)
                        .background(Color(swatch))
                        .border(
                            if (selected) 2.dp else 1.dp,
                            if (selected) colors.primary else colors.border,
                            CircleShape,
                        )
                        .clickable(enabled = enabled) { apply(swatch) },
                )
            }
            if (compact) {
                // The brush strip has no room for the hex row, so its colour
                // box is one more circle at the end of the swatches.
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .border(1.dp, colors.input, CircleShape)
                        .clickable(enabled = enabled) { pickerOpen = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("+", style = LemonType.tiny, color = colors.mutedForeground)
                }
            }
        }
        if (!compact) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(width = 92.dp, height = 34.dp)) {
                    HexColorField(
                        value = value,
                        onCommit = onChange,
                        onCommitFinished = { finished -> ColorHistory.remember(finished) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlineButton("Pick colour…", enabled = enabled) { pickerOpen = true }
            }
        }
    }
    if (pickerOpen && enabled) {
        ColorPickerDialog(
            initial = if (opaque) value else 0xFF000000L,
            onDismiss = { pickerOpen = false },
            onPick = { picked ->
                pickerOpen = false
                apply(picked)
            },
        )
    }
}
