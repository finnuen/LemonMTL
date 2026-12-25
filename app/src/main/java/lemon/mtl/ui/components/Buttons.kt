package lemon.mtl.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

@Composable
fun GhostIconButton(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color = LocalLemon.current.mutedForeground,
    size: Int = 36,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(size.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size((size * 0.47f).dp),
        )
    }
}

@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    /** Tighter text and padding, for two buttons sharing one row (1.537). */
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalLemon.current
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) colors.primary else colors.muted)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = if (compact) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            // The fill is the primary colour only while the button is enabled;
            // disabled it is `muted`, so the primary foreground would be a dark
            // icon on a dark button. Follow the label instead.
            Icon(
                icon,
                contentDescription = null,
                tint = if (enabled) colors.primaryForeground else colors.mutedForeground,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text,
            style = if (compact) LemonType.small else LemonType.label,
            color = if (enabled) colors.primaryForeground else colors.mutedForeground,
            maxLines = 1,
        )
    }
}

@Composable
fun OutlineButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    /** Tighter text and padding, for two buttons sharing one row. */
    compact: Boolean = false,
    /**
     * The outline colour. Null is the card border; the theme's field colour
     * makes the button read like an input, which the Close Lemon MTL pill needs
     * against the canvas (1.245).
     */
    borderColor: Color? = null,
    /**
     * An optional hold action. Set, the button answers a 500 ms hold with it
     * instead of the tap, which is how `Deselect all` clears every level.
     */
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = LocalLemon.current
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, borderColor ?: colors.border, RoundedCornerShape(8.dp))
            .then(
                if (onLongClick == null) {
                    Modifier.clickable(enabled = enabled) { onClick() }
                } else {
                    Modifier.combinedClickable(
                        enabled = enabled,
                        onClick = { onClick() },
                        onLongClick = { onLongClick() },
                    )
                },
            )
            .padding(horizontal = if (compact) 8.dp else 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (enabled) colors.foreground else colors.mutedForeground,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text,
                style = if (compact) LemonType.small else LemonType.label,
                color = if (enabled) colors.foreground else colors.mutedForeground,
                maxLines = 1,
            )
        }
    }
}
