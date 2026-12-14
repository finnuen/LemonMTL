package lemon.mtl.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

@Composable
fun ToggleRow(
    title: String,
    description: String? = null,
    checked: Boolean,
    /** False dims the row and leaves the switch untappable, not hidden. */
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalLemon.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = LemonType.body,
                color = if (enabled) colors.foreground else colors.mutedForeground,
            )
            if (description != null) {
                Text(
                    description,
                    style = LemonType.small,
                    color = colors.mutedForeground.copy(alpha = if (enabled) 1f else 0.7f),
                )
            }
        }
        // The description wraps in the weighted column; without a gap its
        // last word sits against the switch and reads as clipped (1.345).
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            // The theme's outline is the card border, which leaves the thumb a
            // shade off the track and nearly invisible when the switch is off;
            // the secondary-text grey makes the knob read (1.246).
            colors = SwitchDefaults.colors(
                uncheckedThumbColor = colors.mutedForeground,
            ),
        )
    }
}
