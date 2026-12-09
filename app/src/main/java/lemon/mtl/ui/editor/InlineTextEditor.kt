package lemon.mtl.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The inline editor opened by double-tapping a textbox in Select mode.
 *
 * It is the bottom row of the editor while typing — a chat-style input that
 * sits directly above the keyboard — so the box the canvas zoomed into stays
 * visible. Enter starts a second row; the only way to finish is the **Done**
 * button at the right, Back, or a tap outside. The draft lives in
 * `EditorScreen`, so all three commit the same text.
 */
@Composable
fun InlineTextEditor(
    /** The box being edited: a switch to another box re-focuses the field. */
    boxId: String,
    value: String,
    source: String,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLemon.current
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }
    val latestValue by rememberUpdatedState(value)
    var focused by remember { mutableStateOf(false) }
    val copyTranslation = {
        if (latestValue.isNotBlank()) {
            clipboard?.setPrimaryClip(ClipData.newPlainText("Translation", latestValue))
            Toast.makeText(context, "Translation copied", Toast.LENGTH_SHORT).show()
        }
    }

    // The card is laid out in the same frame it appears, and a focus request
    // made before the field is attached is dropped. Retry briefly instead of
    // opening onto a field the user has to tap a second time. Keyed on the box:
    // handing the editor to another box replaces the card's text, and the
    // keyboard must not fold away with it.
    LaunchedEffect(boxId) {
        repeat(3) {
            delay(100)
            if (focused) return@LaunchedEffect
            runCatching { focusRequester.requestFocus() }
        }
    }
    LaunchedEffect(focused) {
        if (focused) keyboard?.show()
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp, 12.dp, 0.dp, 0.dp))
            .background(colors.popover)
            .border(1.dp, colors.border, RoundedCornerShape(12.dp, 12.dp, 0.dp, 0.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Translation", style = LemonType.label, color = colors.foreground)
            if (source.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    source.replace('\n', ' '),
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            LemonTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = false,
                minHeight = 44,
                placeholder = "Type the translation",
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                // Enter adds a row, as in a chat box; Done is the button.
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(max = 120.dp)
                    .pointerInput(Unit) {
                        // Watch the field's events after they are dispatched,
                        // without consuming them: the caret and keyboard keep
                        // working, and a tap also copies the translation.
                        awaitPointerEventScope {
                            var down: Offset? = null
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                for (change in event.changes) {
                                    val start = down
                                    if (change.pressed && start == null) {
                                        down = change.position
                                    } else if (!change.pressed && start != null) {
                                        if ((change.position - start).getDistance() <=
                                            viewConfiguration.touchSlop
                                        ) {
                                            copyTranslation()
                                        }
                                        down = null
                                    }
                                }
                            }
                        }
                    },
            )
            Spacer(Modifier.width(6.dp))
            TextButton(
                onClick = onDone,
                modifier = Modifier.height(44.dp),
            ) {
                Text("Done", color = colors.primary)
            }
        }
    }
}
