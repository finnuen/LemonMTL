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
 * The checkbox used by every list row (layers, archived projects, instruction
 * profiles, custom fonts, project and page rows). A 20 dp glyph in a 24 dp
 * box keeps the same visual size and hit area everywhere (1.373).
 */
@Composable
fun RowTick(
    selected: Boolean,
    contentDescription: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLemon.current
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (selected) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
            contentDescription = contentDescription,
            tint = if (selected) colors.primary else colors.mutedForeground,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * The checkbox and 1-based row number at the start of a numbered list row (text
 * layers, archived projects, instructions profiles, custom fonts).
 *
 * [RowTick]'s 20 dp glyph is centred in its 24 dp box, leaving 4.5 dp of clear
 * space on its right. The number is centred in a narrow 10 dp column and
 * followed by 4.5 dp, so the gap on either side of the number is the same and
 * tight — about 4.5 dp plus half the column's spare width (1.368, tightened in
 * 1.373). A 3-digit number overflows visibly into that clear space instead of
 * wrapping.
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
        RowTick(selected, contentDescription, onToggle)
        Text(
            "$position",
            style = LemonType.tiny,
            color = if (selected) colors.primary else colors.mutedForeground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
            modifier = Modifier.width(10.dp),
        )
        Spacer(Modifier.width(4.5.dp))
    }
}
