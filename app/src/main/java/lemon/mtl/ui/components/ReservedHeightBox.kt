package lemon.mtl.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics

/**
 * Keeps the height of [reserve] while laying [content] out vertically centred
 * (1.393).
 *
 * A project row needs one height across sorts and run states without leaving an
 * empty text line under the visible ones: the hidden reserve holds the space and
 * the two visible lines move to the middle, so the number and buttons beside
 * them stay centred on what is actually drawn.
 */
@Composable
fun ReservedHeightBox(
    reserve: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        Box(Modifier.alpha(0f).clearAndSetSemantics { }) { reserve() }
        content()
    }
}
