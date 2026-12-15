package lemon.mtl.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * A closed list whose current value is the button. Used wherever koharu has a
 * select: fonts, sizes, direction, languages and the Gemini model.
 */
@Composable
fun <T> DropdownField(
    value: String,
    options: List<Pair<T, String>>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String = "Select…",
    onSelect: (T) -> Unit,
) {
    val colors = LocalLemon.current
    var expanded by remember { mutableStateOf(false) }
    // A disabled field closes its menu and stays closed if re-enabled (1.388).
    LaunchedEffect(enabled) { if (!enabled) expanded = false }
    Box(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (enabled) colors.background else colors.muted)
                .border(1.dp, colors.input, RoundedCornerShape(8.dp))
                .clickable(enabled = enabled) { expanded = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                value.ifBlank { placeholder },
                style = LemonType.body,
                color = if (value.isBlank()) colors.mutedForeground else colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text("▾", style = LemonType.small, color = colors.mutedForeground)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .background(colors.popover)
                .widthIn(min = 180.dp),
        ) {
            options.forEach { (item, label) ->
                val selected = label == value
                DropdownMenuItem(
                    text = {
                        Text(
                            label,
                            style = LemonType.body,
                            color = if (selected) colors.primary else colors.foreground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        if (selected) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(14.dp),
                            )
                        } else {
                            Box(Modifier.size(14.dp))
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(item)
                    },
                )
            }
        }
    }
}
