package lemon.mtl.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * A rubber eraser in the same filled style as the Material glyphs beside it:
 * one solid tilted block, the sleeve as a band of negative space near the
 * working end, and the surface under it.
 *
 * Drawn in an upright frame and turned -45 degrees, so the corners are properly
 * rounded instead of the pointy diamond a hand-rotated outline gives. The tint
 * comes from `Icon(tint = ...)`; the black is coverage only.
 */
val EraserIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Eraser",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        group(rotate = -45f, pivotX = 11.6f, pivotY = 10.4f) {
            // Long part of the body: the sleeve cuts it at 9.5.
            path(fill = SolidColor(Color.Black)) {
                moveTo(9.5f, 7.0f)
                lineTo(16.5f, 7.0f)
                quadTo(18.0f, 7.0f, 18.0f, 8.5f)
                lineTo(18.0f, 12.3f)
                quadTo(18.0f, 13.8f, 16.5f, 13.8f)
                lineTo(9.5f, 13.8f)
                close()
            }
            // The rubber end beyond the sleeve.
            path(fill = SolidColor(Color.Black)) {
                moveTo(7.7f, 7.0f)
                lineTo(6.7f, 7.0f)
                quadTo(5.2f, 7.0f, 5.2f, 8.5f)
                lineTo(5.2f, 12.3f)
                quadTo(5.2f, 13.8f, 6.7f, 13.8f)
                lineTo(7.7f, 13.8f)
                close()
            }
        }
        // The surface, a rounded bar rather than a stroke so its weight
        // matches the filled body.
        path(fill = SolidColor(Color.Black)) {
            moveTo(7.1f, 18.9f)
            lineTo(16.9f, 18.9f)
            quadTo(17.8f, 18.9f, 17.8f, 19.8f)
            quadTo(17.8f, 20.7f, 16.9f, 20.7f)
            lineTo(7.1f, 20.7f)
            quadTo(6.2f, 20.7f, 6.2f, 19.8f)
            quadTo(6.2f, 18.9f, 7.1f, 18.9f)
            close()
        }
    }.build()
}
