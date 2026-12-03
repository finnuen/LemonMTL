package lemon.mtl.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The `<` / `>` half of a stepped number field: a quiet square that steps the
 * value by one. Shared by the selection bar's outline width and the Properties
 * sheet's, so the two look and behave the same.
 */
@Composable
fun StepButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalLemon.current
    Box(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.foreground.copy(alpha = 0.08f))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = LemonType.tiny, color = colors.foreground)
    }
}
