package lemon.mtl.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The app's text input. Grows with its content when [singleLine] is false, so
 * multi-line translation boxes are not clipped at a fixed height.
 *
 * [visualTransformation] and [enabled] are there for fields that hide or lock
 * their contents; the API key field uses them to show its first/last indicator
 * while locked.
 */
@Composable
fun LemonTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    style: TextStyle = LemonType.body,
    minHeight: Int = 34,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    /** False draws the field dimmed and takes no focus; the decoration stays tappable. */
    enabled: Boolean = true,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    /** An action drawn inside the field's right edge, e.g. copy or paste. */
    trailing: (@Composable () -> Unit)? = null,
    /**
     * Start a new value with the caret at the beginning. The instructions
     * fields use this: a tall textarea otherwise focuses with the selection at
     * the end, and the focus scrolls the whole field to the bottom.
     */
    startCaret: Boolean = false,
    /**
     * Start with the whole value selected, so one Backspace clears a rename's
     * prefilled name (1.431). Focusing the field still leaves every character
     * selected until the user types or taps to place the caret.
     */
    selectAll: Boolean = false,
) {
    val colors = LocalLemon.current
    val textColor = if (enabled) colors.foreground else colors.foreground.copy(alpha = 0.45f)
    // A String-valued BasicTextField starts with the caret before the first
    // character when something focuses it - a rename dialog or the inline
    // editor - so typing prepends instead of appends. Hold the text as a
    // TextFieldValue instead and start the selection after the last character,
    // or over the whole value for a rename dialog (1.431). A tap or a drag
    // still places the caret where the user aims, and an edit in the middle
    // keeps its place: only a new outside value moves it.
    fun initialRange(text: String): TextRange = when {
        selectAll -> TextRange(0, text.length)
        startCaret -> TextRange(0)
        else -> TextRange(text.length)
    }
    var field by remember(enabled, selectAll) {
        mutableStateOf(TextFieldValue(value, initialRange(value)))
    }
    LaunchedEffect(value) {
        if (field.text != value) {
            field = TextFieldValue(value, initialRange(value))
        }
    }
    // Double tapping a word selects it, as a chat app does (1.314). The core
    // text field only places the caret on the second tap, so the word is taken
    // from the caret it has just set: this runs on the Final pass, after the
    // field has handled the tap, and consumes nothing. Only a short press that
    // stays put counts as a tap, so a drag that happens to end within the
    // double-tap window cannot replace the range the user just selected.
    val selectWordOnDoubleTap = Modifier.pointerInput(enabled) {
        if (!enabled) return@pointerInput
        val tapSlop = 24.dp.toPx()
        awaitPointerEventScope {
            var lastTapUpAt = 0L
            var downAt = 0L
            var downPos = Offset.Zero
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val change = event.changes.firstOrNull() ?: continue
                if (change.pressed && !change.previousPressed) {
                    downAt = change.uptimeMillis
                    downPos = change.position
                    continue
                }
                if (change.pressed || !change.previousPressed) continue
                val now = change.uptimeMillis
                val tap = now - downAt <= DOUBLE_TAP_MS &&
                    (change.position - downPos).getDistance() <= tapSlop
                if (tap && now - lastTapUpAt <= DOUBLE_TAP_MS) {
                    lastTapUpAt = 0L
                    val parts = field
                    val word = wordRangeAt(parts.text, parts.selection.end)
                    if (word != null) field = parts.copy(selection = word)
                } else {
                    lastTapUpAt = if (tap) now else 0L
                }
            }
        }
    }
    BasicTextField(
        value = field,
        onValueChange = { next ->
            field = next
            // A selection-only change is not a new value; carrying the same
            // text to the caller would count as an edit in some fields.
            if (next.text != value) onValueChange(next.text)
        },
        singleLine = singleLine,
        enabled = enabled,
        textStyle = style.copy(color = textColor),
        cursorBrush = SolidColor(if (enabled) colors.primary else Color.Transparent),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        modifier = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.background)
            .border(1.dp, colors.input, RoundedCornerShape(8.dp))
            .heightIn(min = minHeight.dp)
            .onFocusChanged {
                onFocusChanged?.invoke(it.isFocused)
            }
            .then(selectWordOnDoubleTap)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        decorationBox = { inner ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (enabled && field.text.isEmpty() && placeholder.isNotEmpty()) {
                        Text(placeholder, style = style, color = colors.mutedForeground, maxLines = 1)
                    }
                    inner()
                }
                if (trailing != null) {
                    Spacer(Modifier.width(6.dp))
                    trailing()
                }
            }
        },
    )
}

/**
 * Commits after the user stops typing (koharu's 360 ms textareas) and when the
 * field loses focus, so a value is never lost by tapping away.
 */
@Composable
fun CommitTextField(
    value: String,
    onCommit: (String) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    placeholder: String = "",
    minHeight: Int = 52,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    var local by remember { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    // The last text this field sent. An outside value that differs is adopted
    // only while the field is unfocused: while typing, a run answer or a merge
    // must not replace the draft under the user's hands.
    var lastCommitted by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (!focused && value != local) {
            local = value
            lastCommitted = value
        }
    }
    LaunchedEffect(local, value, lastCommitted) {
        if (local != value && local != lastCommitted) {
            delay(400)
            onCommit(local)
            lastCommitted = local
        }
    }
    LemonTextField(
        value = local,
        onValueChange = { local = it },
        modifier = modifier,
        placeholder = placeholder,
        singleLine = singleLine,
        minHeight = minHeight,
        enabled = enabled,
        trailing = trailing,
        onFocusChanged = { isFocused ->
            if (isFocused) {
                focused = true
            } else if (focused) {
                focused = false
                if (local != value && local != lastCommitted) {
                    onCommit(local)
                    lastCommitted = local
                }
            }
        },
    )
}

/** How close two taps must be to count as a double tap. */
private const val DOUBLE_TAP_MS = 320L

/**
 * The word around [caret] in [text], for a double tap: a run of letters and
 * digits, with an apostrophe kept inside a contraction so "don't" is one word
 * (1.314). Null when the caret sits on a space or punctuation, which leaves the
 * tap as a plain caret placement. Pure, so the boundaries are unit-tested.
 */
internal fun wordRangeAt(text: String, caret: Int): TextRange? {
    if (text.isEmpty()) return null
    val at = caret.coerceIn(0, text.length)
    fun isWord(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '\u2019'
    var start = at
    var end = at
    while (start > 0 && isWord(text[start - 1])) start--
    while (end < text.length && isWord(text[end])) end++
    if (start == end) return null
    return TextRange(start, end)
}
