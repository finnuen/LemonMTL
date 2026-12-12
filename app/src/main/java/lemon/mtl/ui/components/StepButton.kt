package lemon.mtl.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/** How long a held step waits between repeats. */
private const val STEP_REPEAT_MS = 100L

/**
 * The `<` / `>` half of a stepped number field: a quiet square that steps the
 * value by one. Shared by the selection bar's outline width and the Properties
 * sheet's, so the two look and behave the same.
 *
 * A press steps at once; [onRepeat], when given, then steps every 100 ms while
 * the finger stays down, so a long way can be covered without lifting it
 * (1.305). The first step is the button's own (`onClick`), and the repeats are
 * whichever smaller step the caller names - the font size taps four points and
 * repeats one, so a hold does not overshoot.
 */
@Composable
fun StepButton(
    label: String,
    modifier: Modifier = Modifier,
    onRepeat: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = LocalLemon.current
    Box(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.foreground.copy(alpha = 0.08f))
            // The action lands on the press, like the arrows that repeat, and
            // a repeat runs until the finger lifts (which cancels this block).
            .pointerInput(onClick, onRepeat) {
                detectTapGestures(
                    onPress = {
                        onClick()
                        if (onRepeat != null) {
                            while (true) {
                                delay(STEP_REPEAT_MS)
                                onRepeat()
                            }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = LemonType.tiny, color = colors.foreground)
    }
}
