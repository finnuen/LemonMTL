package lemon.mtl.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/** One selectable pill, used for alignment and the Auto size switch. */
@Composable
fun PropertyChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    dense: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = LocalLemon.current
    Box(
        modifier
            .height(if (dense) 30.dp else 32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) colors.primary else colors.muted)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = if (dense) 8.dp else 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = LemonType.small,
            color = if (selected) colors.primaryForeground else colors.foreground,
        )
    }
}
