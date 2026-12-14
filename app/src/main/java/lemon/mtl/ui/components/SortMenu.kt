package lemon.mtl.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * A sort chip: the current order is the button, and the menu lists every
 * choice. The caller maps the chosen index back to its sort enum (1.368).
 */
@Composable
fun SortMenu(
    currentLabel: String,
    choices: List<String>,
    enabled: Boolean = true,
    onSelect: (Int) -> Unit,
) {
    val colors = LocalLemon.current
    var open by remember { mutableStateOf(false) }
    Box {
        Text(
            "$currentLabel \u25BE",
            style = LemonType.tiny,
            color = if (enabled) colors.primary else colors.mutedForeground.copy(alpha = 0.45f),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(enabled = enabled) { open = true }
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
        DropdownMenu(
            expanded = open && enabled,
            onDismissRequest = { open = false },
            modifier = Modifier
                .background(colors.popover)
                .widthIn(min = 190.dp),
        ) {
            choices.forEachIndexed { index, label ->
                val selected = label == currentLabel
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
                        open = false
                        onSelect(index)
                    },
                )
            }
        }
    }
}
