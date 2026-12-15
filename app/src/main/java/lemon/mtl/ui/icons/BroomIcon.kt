package lemon.mtl.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * A broom in the same filled style as the Material glyphs: a slanted handle, a
 * collar and three bristle blocks. Used by the run bar's broom mode. The tint
 * comes from `Icon(tint = ...)`; black is coverage only.
 */
val BroomIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Broom",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // Slanted handle from the top-right down to the collar.
        path(fill = SolidColor(Color.Black)) {
            moveTo(18.3f, 2.0f)
            lineTo(20.2f, 3.9f)
            lineTo(13.7f, 11.3f)
            lineTo(11.8f, 9.4f)
            close()
        }
        // Collar joining the handle to the bristles.
        path(fill = SolidColor(Color.Black)) {
            moveTo(10.5f, 8.0f)
            lineTo(15.1f, 12.6f)
            lineTo(13.1f, 14.6f)
            lineTo(8.5f, 10.0f)
            close()
        }
        // Three bristle blocks, forming a broad fan.
        path(fill = SolidColor(Color.Black)) {
            moveTo(7.5f, 10.5f)
            lineTo(10.2f, 13.2f)
            lineTo(6.5f, 17.5f)
            lineTo(3.0f, 14.0f)
            close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(9.1f, 11.7f)
            lineTo(11.9f, 14.5f)
            lineTo(8.8f, 19.7f)
            lineTo(5.2f, 15.6f)
            close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(10.7f, 12.9f)
            lineTo(13.5f, 15.7f)
            lineTo(11.0f, 20.9f)
            lineTo(7.4f, 17.3f)
            close()
        }
    }.build()
}
