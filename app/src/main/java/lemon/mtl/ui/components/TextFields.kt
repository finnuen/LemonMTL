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
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
     * Put the caret after the last character when the field takes focus. The
     * instructions fields use this: tapping a tall textarea otherwise lands at
     * the tapped line's start, and typing prepends to a profile.
     */
    caretToEndOnFocus: Boolean = false,
) {
    val colors = LocalLemon.current
    val textColor = if (enabled) colors.foreground else colors.foreground.copy(alpha = 0.45f)
    // A String-valued BasicTextField starts with the caret before the first
    // character when something focuses it - a rename dialog or the inline
    // editor - so typing prepends instead of appends. Hold the text as a
    // TextFieldValue instead and start the selection after the last character.
    // A tap or a drag still places the caret where the user aims, and an edit
    // in the middle keeps its place: only a new outside value moves it.
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(value) {
        if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    }
    LaunchedEffect(focused) {
        if (focused && caretToEndOnFocus && field.text.isNotEmpty()) {
            // Let the tap place its selection first, then move to the end: a
            // textarea's tap can land at the start of the touched line.
            delay(16)
            if (field.selection.start != field.text.length ||
                field.selection.end != field.text.length
            ) {
                field = field.copy(selection = TextRange(field.text.length))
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
                focused = it.isFocused
                onFocusChanged?.invoke(it.isFocused)
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        decorationBox = { inner ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (field.text.isEmpty() && placeholder.isNotEmpty()) {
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
