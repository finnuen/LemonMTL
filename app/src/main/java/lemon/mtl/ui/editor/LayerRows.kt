package lemon.mtl.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.model.TextLayer
import lemon.mtl.model.TextRole
import lemon.mtl.ui.components.EyeButton
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/** One text layer in the stack, with its tick, reorder, visibility and delete actions. */
@Composable
fun LayerRow(
    layer: TextLayer,
    index: Int,
    selected: Boolean,
    dragModifier: Modifier = Modifier,
    onSelect: () -> Unit,
    onToggle: () -> Unit,
    onVisibility: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    val colors = LocalLemon.current
    Row(
        Modifier
            .fillMaxWidth()
            .then(dragModifier)
            .padding(vertical = 1.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onSelect() }
            .padding(horizontal = 4.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The tick is the multi-select, as on a page row; the rest of the row
        // is a plain single select.
        GhostIconButton(
            if (selected) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
            if (selected) "Deselect text box" else "Select text box",
            size = 28,
            tint = if (selected) colors.primary else colors.mutedForeground,
            onClick = onToggle,
        )
        // Its place in the list, 1-based, like a page or project row: the
        // Select… range field counts rows by this number (1.367).
        Text(
            "${index + 1}",
            style = LemonType.tiny,
            color = if (selected) colors.primary else colors.mutedForeground,
            textAlign = TextAlign.End,
            modifier = Modifier.width(22.dp),
        )
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(
                layer.translation.ifBlank { layer.source }.ifBlank { "Text ${index + 1}" },
                style = LemonType.label,
                color = if (selected) colors.accentForeground else colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when (layer.role) {
                    TextRole.DIALOGUE -> "Dialogue"
                    TextRole.FREE_TEXT -> "Free text"
                    TextRole.SOUND_EFFECT -> "Sound effect"
                },
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
        }
        GhostIconButton(Icons.Filled.ArrowUpward, "Move up", size = 24, tint = colors.mutedForeground, onClick = onMoveUp)
        GhostIconButton(Icons.Filled.ArrowDownward, "Move down", size = 24, tint = colors.mutedForeground, onClick = onMoveDown)
        EyeButton(
            crossed = !layer.visible,
            contentDescription = "Visibility",
            size = 26,
            tint = colors.mutedForeground,
            onClick = onVisibility,
        )
        GhostIconButton(Icons.Filled.Delete, "Delete", size = 26, tint = colors.mutedForeground, onClick = onDelete)
    }
}

/** A row for a layer the user cannot select, such as the artwork itself. */
@Composable
fun StaticLayerRow(
    name: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    locked: Boolean = false,
    visible: Boolean? = null,
    onToggleVisible: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val colors = LocalLemon.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = colors.mutedForeground, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(8.dp))
        Text(name, style = LemonType.body, color = colors.foreground, modifier = Modifier.weight(1f))
        if (locked) {
            Icon(
                Icons.Filled.Lock,
                contentDescription = "Locked",
                tint = colors.mutedForeground,
                modifier = Modifier.size(13.dp),
            )
        }
        if (onToggleVisible != null) {
            val shown = visible != false
            EyeButton(
                crossed = !shown,
                contentDescription = if (shown) "Hide $name" else "Show $name",
                size = 26,
                tint = if (shown) colors.mutedForeground else colors.primary,
                onClick = onToggleVisible,
            )
        }
        if (onDelete != null) {
            // The overlay can be thrown away; undo brings it back, because the
            // file it pointed at stays on disk.
            GhostIconButton(
                Icons.Filled.Delete,
                "Delete $name",
                size = 26,
                tint = colors.mutedForeground,
                onClick = onDelete,
            )
        }
    }
}
