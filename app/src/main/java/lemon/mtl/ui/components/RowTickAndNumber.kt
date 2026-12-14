package lemon.mtl.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The checkbox and 1-based row number at the start of a numbered list row (text
 * layers, archived projects).
 *
 * The tick's 14 dp glyph is centred in its 28 dp box, leaving 7 dp of clear
 * space on its right. The number is centred in a narrow 12 dp column and
 * followed by 7 dp, so the gap on either side of the number is the same — about
 * 7 dp plus half the column's spare width — and stays close to the checkbox
 * (1.368, tightened in 1.369). A 3-digit number overflows visibly into that
 * clear space instead of wrapping.
 */
@Composable
fun RowTickAndNumber(
    position: Int,
    selected: Boolean,
    contentDescription: String,
    onToggle: () -> Unit,
) {
    val colors = LocalLemon.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (selected) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                contentDescription = contentDescription,
                tint = if (selected) colors.primary else colors.mutedForeground,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            "$position",
            style = LemonType.tiny,
            color = if (selected) colors.primary else colors.mutedForeground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
            modifier = Modifier.width(12.dp),
        )
        Spacer(Modifier.width(7.dp))
    }
}
