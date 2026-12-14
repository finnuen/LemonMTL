package lemon.mtl.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
 * repeats one, so a hold does not overshoot. The loop is a child of the press
 * and is cancelled when the finger lifts (1.306): `onPress` alone is not
 * cancelled on release, which kept stepping after the hold had ended.
 */
@Composable
fun StepButton(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onRepeat: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = LocalLemon.current
    // The lambdas are recreated on every recomposition, and a hold causes them
    // (the value changes); the gesture must read the newest ones instead of
    // restarting under the finger.
    val newestClick by rememberUpdatedState(onClick)
    val newestRepeat by rememberUpdatedState(onRepeat)
    val gesture = if (!enabled) {
        Modifier
    } else if (onRepeat == null) {
        Modifier.clickable { newestClick() }
    } else {
        Modifier
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick(label) {
                    newestClick()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        coroutineScope {
                            newestClick()
                            val repeat = launch {
                                while (true) {
                                    delay(STEP_REPEAT_MS)
                                    newestRepeat?.invoke()
                                }
                            }
                            try {
                                tryAwaitRelease()
                            } finally {
                                repeat.cancel()
                            }
                        }
                    },
                )
            }
    }
    Box(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.foreground.copy(alpha = 0.08f))
            .then(gesture),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = LemonType.tiny, color = colors.foreground)
    }
}
