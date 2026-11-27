package lemon.mtl.ui.components

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import kotlin.math.roundToInt

/**
 * Numeric field that keeps the user's text while they type.
 *
 * The old version fed every keystroke back into the model *and* re-keyed the
 * field from it, so "18" was rewritten to "5" after the first character. This
 * one never rewrites the text while focused: a parseable value is applied
 * straight away (so a tap elsewhere cannot lose it), and Done or focus loss
 * clamps and normalises it.
 */
@Composable
fun NumberField(
    value: Float,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    min: Float = 0f,
    max: Float = 1000f,
    decimals: Int = 0,
    placeholder: String = "",
) {
    var text by remember { mutableStateOf(formatNumber(value, decimals)) }
    var focused by remember { mutableStateOf(false) }
    /** Last value this field sent, so an outside change can win without a fight. */
    var lastSent by remember { mutableFloatStateOf(value) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(value, focused) {
        if (!focused || value != lastSent) {
            text = formatNumber(value, decimals)
            lastSent = value
        }
    }

    fun parsed(): Float? = text.trim().replace(',', '.').toFloatOrNull()

    fun commit() {
        val next = parsed()
        if (next == null) {
            text = formatNumber(value, decimals)
            return
        }
        val clamped = next.coerceIn(min, max)
        text = formatNumber(clamped, decimals)
        lastSent = clamped
        onCommit(clamped)
    }

    LemonTextField(
        value = text,
        onValueChange = { raw ->
            text = raw
            // Apply what is already valid without touching the text, so a
            // tap outside the field still keeps the value.
            raw.trim().replace(',', '.').toFloatOrNull()?.let { next ->
                if (next in min..max) {
                    lastSent = next
                    onCommit(next)
                }
            }
        },
        modifier = modifier,
        placeholder = placeholder,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (decimals == 0) KeyboardType.Number else KeyboardType.Decimal,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(
            onDone = {
                commit()
                focusManager.clearFocus()
            },
        ),
        onFocusChanged = { isFocused ->
            if (isFocused) {
                focused = true
            } else if (focused) {
                focused = false
                commit()
            }
        },
    )
}

/** `#RRGGBB` field with the same keep-what-you-typed behaviour as [NumberField]. */
@Composable
fun HexColorField(
    value: Long,
    onCommit: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** Fires when editing ends (Done or focus loss), not on every keystroke. */
    onCommitFinished: ((Long) -> Unit)? = null,
) {
    var text by remember { mutableStateOf(formatHex(value)) }
    var focused by remember { mutableStateOf(false) }
    var lastSent by remember { mutableLongStateOf(value) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(value, focused) {
        if (!focused || value != lastSent) {
            text = formatHex(value)
            lastSent = value
        }
    }

    fun parse(): Long? {
        val digits = text.trim().removePrefix("#")
        if (digits.length != 6) return null
        val parsed = digits.toLongOrNull(16) ?: return null
        return 0xFF000000L or (parsed and 0xFFFFFF)
    }

    fun commit() {
        val parsed = parse()
        if (parsed == null) {
            text = formatHex(value)
            return
        }
        text = formatHex(parsed)
        lastSent = parsed
        onCommit(parsed)
        onCommitFinished?.invoke(parsed)
    }

    LemonTextField(
        value = text,
        onValueChange = { raw ->
            text = raw
            parse()?.let {
                lastSent = it
                onCommit(it)
            }
        },
        modifier = modifier,
        placeholder = "#FFFFFF",
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(
            onDone = {
                commit()
                focusManager.clearFocus()
            },
        ),
        onFocusChanged = { isFocused ->
            if (isFocused) {
                focused = true
            } else if (focused) {
                focused = false
                commit()
            }
        },
    )
}

internal fun formatNumber(value: Float, decimals: Int): String =
    if (decimals == 0) value.roundToInt().toString()
    else value.toString().trimEnd('0').trimEnd('.')

internal fun formatHex(color: Long): String =
    String.format(java.util.Locale.US, "#%06X", color and 0xFFFFFF)
