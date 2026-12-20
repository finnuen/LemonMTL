package lemon.mtl.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import lemon.mtl.ui.theme.LocalLemon

/**
 * Shared maximum height of a modal window's content column. The model picker's
 * search field plus scrolling list fills this, and every list-bearing modal
 * uses the same cap so the tallest windows match (1.458).
 */
internal val DialogContentMaxHeight = 460.dp

/**
 * The app's AlertDialog with a compact action row (1.443). Material3's default
 * dialog reserves a tall empty band under the content; this keeps the same
 * title/text/footer ordering while trimming the top and bottom space so a
 * scrolling list gets more of the window.
 */
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    containerColor: Color = Color.Unspecified,
) {
    val colors = LocalLemon.current
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(),
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 280.dp, max = 560.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = if (containerColor == Color.Unspecified) colors.popover else containerColor,
            // Dialog content is a separate composition, so it does not inherit
            // the root Surface's content color; without this the default black
            // text is unreadable on the dark popover (1.491).
            contentColor = colors.foreground,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 6.dp),
            ) {
                if (title != null) {
                    title()
                    if (text != null) Spacer(Modifier.height(8.dp))
                }
                if (text != null) {
                    text()
                    Spacer(Modifier.height(6.dp))
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (dismissButton != null) {
                        dismissButton()
                        Spacer(Modifier.width(8.dp))
                    }
                    confirmButton()
                }
            }
        }
    }
}
