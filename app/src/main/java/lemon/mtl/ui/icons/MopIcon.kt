package lemon.mtl.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * A mop in the same filled style as the Material glyphs: a slanted handle, a
 * wide head and three short strands under it. Used by the run bar's mop mode
 * (1.390). The tint comes from `Icon(tint = ...)`; black is coverage only.
 */
val MopIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Mop",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // Slanted handle from the top-right down to the head.
        path(fill = SolidColor(Color.Black)) {
            moveTo(16.1f, 2.6f)
            lineTo(18.0f, 4.1f)
            lineTo(12.3f, 11.5f)
            lineTo(10.4f, 10.0f)
            close()
        }
        // Mop head, a broad slanted block.
        path(fill = SolidColor(Color.Black)) {
            moveTo(4.6f, 11.2f)
            lineTo(11.7f, 8.9f)
            lineTo(14.3f, 13.6f)
            lineTo(8.1f, 16.4f)
            close()
        }
        // Three strands hanging below the head.
        path(fill = SolidColor(Color.Black)) {
            moveTo(6.4f, 15.8f)
            lineTo(8.1f, 15.0f)
            lineTo(8.8f, 17.1f)
            lineTo(7.1f, 17.9f)
            close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(9.2f, 15.0f)
            lineTo(11.0f, 14.3f)
            lineTo(11.9f, 19.4f)
            lineTo(10.1f, 20.1f)
            close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(12.0f, 14.1f)
            lineTo(13.7f, 13.4f)
            lineTo(15.2f, 18.2f)
            lineTo(13.5f, 18.9f)
            close()
        }
    }.build()
}
