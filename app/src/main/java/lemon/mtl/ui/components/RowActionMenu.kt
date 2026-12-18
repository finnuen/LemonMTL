package lemon.mtl.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/** One entry in a row's three-dot [RowActionMenu]. */
data class RowMenuItem(
    val label: String,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * The row-level three-dot menu shared by the Archived and Recycle bin
 * windows (1.445). The popup is anchored to the button alone and opens upward
 * when there is room, matching the project and search result rows.
 */
@Composable
fun RowActionMenu(
    contentDescription: String,
    actions: List<RowMenuItem>,
    enabled: Boolean = true,
) {
    if (actions.isEmpty()) return
    val colors = LocalLemon.current
    var open by remember { mutableStateOf(false) }
    Box {
        GhostIconButton(
            Icons.Filled.MoreVert,
            contentDescription,
            size = 32,
            tint = colors.mutedForeground,
            enabled = enabled,
        ) { open = true }
        if (open && enabled) {
            Popup(
                popupPositionProvider = DropUpOrDownPosition,
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colors.popover,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .width(206.dp)
                        .border(1.dp, colors.border, RoundedCornerShape(8.dp)),
                ) {
                    Column {
                        actions.forEach { action ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        action.label,
                                        style = LemonType.body,
                                        color = if (action.destructive) colors.destructive else colors.foreground,
                                    )
                                },
                                onClick = {
                                    open = false
                                    action.onClick()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
