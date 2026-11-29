package lemon.mtl.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.LastPage
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * Page navigation above the bottom toolbar: `«  ‹  current/total  ›  »`.
 *
 * The single arrows are wide targets — they are the ones used all the time —
 * while the jump-to-first/last arrows are deliberately small and muted so a
 * thumb aiming for "next" cannot land on "last". The counter opens "Go to page".
 * The bar is the toolbar's height so the two read as one control area.
 */
@Composable
fun PageNavBar(
    index: Int,
    count: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    hidden: Boolean = false,
    onToggleHidden: () -> Unit = {},
    bordersShown: Boolean = false,
    onToggleBorders: () -> Unit = {},
) {
    if (count <= 0) return
    val colors = LocalLemon.current
    val last = count - 1
    var goTo by remember { mutableStateOf(false) }
    var value by remember(index) { mutableStateOf((index + 1).toString()) }

    Box(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(colors.toolbar),
    ) {
        // Peek at the artwork: hides every textbox and the cleanup overlay.
        GhostIconButton(
            icon = if (hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
            contentDescription = if (hidden) "Show all layers" else "Hide all layers",
            size = 32,
            tint = if (hidden) colors.primary else colors.mutedForeground,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 6.dp),
            onClick = onToggleHidden,
        )
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PageButton(
            icon = Icons.Filled.FirstPage,
            description = "First page",
            enabled = index > 0,
            width = 30.dp,
            iconSize = 14.dp,
            compact = true,
        ) { onSelect(0) }
        PageButton(
            icon = Icons.Filled.ChevronLeft,
            description = "Previous page",
            enabled = index > 0,
            width = 88.dp,
            iconSize = 22.dp,
            compact = false,
        ) { onSelect(index - 1) }
        Box(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    value = (index + 1).toString()
                    goTo = true
                }
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(
                "${index + 1}/$count",
                style = LemonType.label,
                color = colors.foreground,
            )
        }
        PageButton(
            icon = Icons.Filled.ChevronRight,
            description = "Next page",
            enabled = index < last,
            width = 88.dp,
            iconSize = 22.dp,
            compact = false,
        ) { onSelect(index + 1) }
        PageButton(
            icon = Icons.Filled.LastPage,
            description = "Last page",
            enabled = index < last,
            width = 30.dp,
            iconSize = 14.dp,
            compact = true,
        ) { onSelect(last) }
        }
        // The textbox outline switch lives here now, opposite the hide eye: a
        // dashed square, the same size as the page buttons' glyphs.
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp)
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable { onToggleBorders() }
                .semantics {
                    contentDescription = if (bordersShown) "Hide text borders" else "Show text borders"
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(17.dp)) {
                val stroke = 1.4.dp.toPx()
                drawRect(
                    color = if (bordersShown) colors.primary else colors.mutedForeground,
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(
                        width = stroke,
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(3.dp.toPx(), 2.dp.toPx()),
                        ),
                    ),
                )
            }
        }
    }

    if (goTo) {
        AlertDialog(
            onDismissRequest = { goTo = false },
            title = { Text("Go to page", style = LemonType.heading) },
            text = {
                Column {
                    Text("1 to $count", style = LemonType.tiny, color = colors.mutedForeground)
                    Spacer(Modifier.height(6.dp))
                    LemonTextField(
                        value = value,
                        onValueChange = { raw -> value = raw.filter { it.isDigit() }.take(4) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                goTo = false
                                value.toIntOrNull()?.let { onSelect((it - 1).coerceIn(0, last)) }
                            },
                        ),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    goTo = false
                    value.toIntOrNull()?.let { onSelect((it - 1).coerceIn(0, last)) }
                }) { Text("Go") }
            },
            dismissButton = {
                TextButton(onClick = { goTo = false }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }
}

/**
 * [compact] is the small, muted jump-to-end button: a 30 dp target and a 14 dp
 * glyph, so it is reachable on purpose and not by accident.
 */
@Composable
private fun PageButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    width: Dp,
    iconSize: Dp,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalLemon.current
    Box(
        Modifier
            .width(width)
            .height(if (compact) 30.dp else 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (compact) Modifier else Modifier.background(colors.foreground.copy(alpha = 0.06f)),
            )
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = when {
                !enabled -> colors.mutedForeground.copy(alpha = 0.3f)
                compact -> colors.mutedForeground.copy(alpha = 0.8f)
                else -> colors.foreground
            },
            modifier = Modifier.size(iconSize),
        )
    }
}
