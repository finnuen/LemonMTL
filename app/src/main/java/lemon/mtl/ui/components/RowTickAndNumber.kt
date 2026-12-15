package lemon.mtl.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material3.Icon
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
 * profiles, custom fonts, project and page rows). A 20 dp glyph in a 28 dp
 * box keeps the same visual size and a larger hit area everywhere (1.373;
 * enlarged from 24 dp in 1.389).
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
            .size(28.dp)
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
 * [RowTick]'s 20 dp glyph is centred in its 28 dp box, leaving 4 dp of clear
 * space on its right. The number is centred in a 10 dp column for 1–2 digits
 * and widens by 6 dp for every further digit (1.389), followed by 4.5 dp, so
 * 3- and 4-digit numbers do not overlap the name.
 */
@Composable
fun RowTickAndNumber(
    position: Int,
    selected: Boolean,
    contentDescription: String,
    onToggle: () -> Unit,
) {
    val colors = LocalLemon.current
    val digits = position.toString().length
    val numberWidth = (10 + maxOf(0, digits - 2) * 6).dp
    Row(verticalAlignment = Alignment.CenterVertically) {
        RowTick(selected, contentDescription, onToggle)
        Text(
            "$position",
            style = LemonType.tiny,
            color = if (selected) colors.primary else colors.mutedForeground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier.widthIn(min = numberWidth),
        )
        Spacer(Modifier.width(4.5.dp))
    }
}
