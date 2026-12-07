package lemon.mtl.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.theme.LocalLemon

/**
 * The eye the app uses everywhere: a lens outline with a filled iris, and -
 * when [crossed] - the diagonal slash of the reference icon, with a
 * transparent gap on both sides of it so the line reads as passing over the
 * eye rather than through it (1.176).
 *
 * Drawn rather than an `ImageVector` because that gap is an erase: a vector's
 * paths can fill but cannot cut, while `BlendMode.Clear` in an offscreen layer
 * does exactly it. Both states share the shape, so toggling one layer does not
 * swap the glyph's silhouette.
 *
 * [crossed] means "hidden" - the same sense as the page bar's eye.
 */
@Composable
fun EyeIcon(
    crossed: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalLemon.current.mutedForeground,
) {
    Canvas(
        modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription },
    ) {
        // One 24-unit grid, scaled to whatever box the caller gave: the same
        // proportions at 15 dp in the page bar and 28 dp in a sheet.
        val unit = size.minDimension / 24f
        fun at(x: Float, y: Float) = Offset(x * unit, y * unit)

        val stroke = 2.1f * unit
        // The lens: two cubic arcs. Two quadratics flat-lined the curve at half
        // the control height, which read as a squashed eye at 15 dp, so the
        // shape is rounder now - about 1.5 wide to tall, the same as the
        // reference (1.178).
        val lens = Path().apply {
            moveTo(2.2f * unit, 12f * unit)
            cubicTo(
                6.4f * unit, 3.4f * unit,
                17.6f * unit, 3.4f * unit,
                21.8f * unit, 12f * unit,
            )
            cubicTo(
                17.6f * unit, 20.6f * unit,
                6.4f * unit, 20.6f * unit,
                2.2f * unit, 12f * unit,
            )
            close()
        }
        drawPath(
            path = lens,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawCircle(tint, radius = 4.1f * unit, center = at(12f, 12f))

        if (crossed) {
            val from = at(3.2f, 20.8f)
            val to = at(20.8f, 3.2f)
            // Clear cuts the lens and the iris back to transparent, which is
            // the gap; the slash is then drawn over the hole it made.
            drawLine(
                color = Color.Black,
                start = from,
                end = to,
                strokeWidth = stroke + 3.2f * unit,
                cap = StrokeCap.Round,
                blendMode = BlendMode.Clear,
            )
            drawLine(
                color = tint,
                start = from,
                end = to,
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * [GhostIconButton]'s box around an [EyeIcon], so a visibility toggle keeps
 * the size, the ripple and the dimming of every other icon button.
 */
@Composable
fun EyeButton(
    crossed: Boolean,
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
        EyeIcon(
            crossed = crossed,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size((size * 0.47f).dp),
        )
    }
}
