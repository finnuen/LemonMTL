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
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Numeric field that keeps the user's text while they type.
 *
 * The old version fed every keystroke back into the model *and* re-keyed the
 * field from it, so "18" was rewritten to "5" after the first character. This
 * one keeps what was typed: a parseable value is applied straight away (so a
 * tap elsewhere cannot lose it), and Done or focus loss clamps and normalises
 * it. **A number above the maximum falls back to it as it is typed** (1.184):
 * a 1-100 field shows "100" the moment "150" is reached, and the value applied
 * is that limit too. Below the minimum nothing is rewritten (1.187) - the value
 * applied is the minimum, which keeps "1" typeable as the start of "15" - and
 * the text is normalised to the minimum on commit.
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
    /**
     * What to show while the field is not being edited. Defaults to [value];
     * a derived readout (a minimum size of 0 meaning "auto", whose real size
     * is the auto-fit result) passes the number to show here, while [value]
     * stays the stored one. Focusing shows [value], so a derived display can
     * never be written back as a real setting by leaving the field.
     */
    displayValue: Float = value,
    /** Fires when editing ends (Done or focus loss), not on every keystroke. */
    onCommitFinished: ((Float) -> Unit)? = null,
    /** Decimals while focused; lets a legacy 25.5 stay exact under a whole display. */
    focusDecimals: Int = decimals,
    /** Reports a focus change, so a caller can keep the canvas aimed at the box. */
    onEditingChanged: ((Boolean) -> Unit)? = null,
    /** A unit drawn inside the field's right edge, such as `%`. */
    suffix: String = "",
    /** False draws the field dimmed, blank and unfocusable (1.374). */
    enabled: Boolean = true,
) {
    var text by remember(enabled) {
        mutableStateOf(if (enabled) formatNumber(displayValue, decimals) else "")
    }
    var focused by remember { mutableStateOf(false) }
    /** Last value this field sent, so an outside change can win without a fight. */
    var lastSent by remember { mutableFloatStateOf(value) }
    /** The stored value when editing began: leaving without changing it is a no-op. */
    var startValue by remember { mutableFloatStateOf(value) }
    /** The user touched the text; an external value must not replace a draft. */
    var dirty by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(value, displayValue, focused, enabled) {
        if (!enabled) {
            text = ""
            lastSent = value
            dirty = false
        } else if (!focused) {
            text = formatNumber(displayValue, decimals)
            lastSent = value
            dirty = false
        } else if (value != lastSent && !dirty) {
            text = formatNumber(value, decimals)
            lastSent = value
        }
    }

    fun parsed(): Float? = text.trim().replace(',', '.').toFloatOrNull()

    fun commit() {
        val next = parsed()
        if (next == null) {
            text = formatNumber(value, decimals)
            lastSent = value
            dirty = false
            return
        }
        val clamped = next.coerceIn(min, max)
        val changed = clamped != startValue
        text = formatNumber(clamped, decimals)
        lastSent = clamped
        dirty = false
        // A visit that leaves the number as it was must not rewrite the layer:
        // setFontSize(0) on a fixed box changes autoFit and marks minApplied.
        if (changed) {
            onCommit(clamped)
            onCommitFinished?.invoke(clamped)
        }
    }

    LemonTextField(
        value = text,
        onValueChange = { raw ->
            val typed = raw.trim().replace(',', '.').toFloatOrNull()
            dirty = true
            if (typed != null && typed > max) {
                // Above the top: the limit is what is meant, so the text falls
                // back to it right away and the value goes with it. Leaving
                // "150" in the box while only "15" had been applied is how an
                // export ran at 15 % from a field that said 150 (1.184).
                text = formatNumber(max, decimals)
                lastSent = max
                onCommit(max)
            } else {
                // In range, or still below the floor: keep what was typed. A
                // value under the minimum is applied AS the minimum without
                // rewriting the text, because "1" is usually the first digit of
                // "15" - rewriting it to the floor made 15 read as 55 (1.187).
                text = raw
                if (typed != null) {
                    val applied = typed.coerceIn(min, max)
                    lastSent = applied
                    onCommit(applied)
                }
            }
        },
        modifier = modifier,
        placeholder = placeholder,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (decimals == 0) KeyboardType.Number else KeyboardType.Decimal,
            imeAction = ImeAction.Done,
        ),
        // The unit sits inside the box, so a stepper can read `< 100% >` rather
        // than trailing a `%` after its `>` (1.183).
        trailing = if (suffix.isBlank()) {
            null
        } else {
            {
                androidx.compose.material3.Text(
                    suffix,
                    style = lemon.mtl.ui.theme.LemonType.tiny,
                    color = lemon.mtl.ui.theme.LocalLemon.current.mutedForeground,
                )
            }
        },
        keyboardActions = KeyboardActions(
            onDone = {
                commit()
                focusManager.clearFocus()
            },
        ),
        onFocusChanged = { isFocused ->
            onEditingChanged?.invoke(isFocused)
            if (isFocused) {
                focused = true
                // Editing starts from the stored value, not the derived
                // readout: 0 (auto) must be visible so that leaving the field
                // does not turn the shown auto-fit size into a real floor.
                startValue = value
                text = formatNumber(value, focusDecimals)
                lastSent = value
                dirty = false
            } else if (focused) {
                focused = false
                commit()
            }
        },
    )
}

/**
 * `#RRGGBB` field with the same keep-what-you-typed behaviour as [NumberField].
 */
@Composable
fun HexColorField(
    value: Long,
    onCommit: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** Fires when editing ends (Done or focus loss), not on every keystroke. */
    onCommitFinished: ((Long) -> Unit)? = null,
    /** False draws the field dimmed, blank and unfocusable (1.374). */
    enabled: Boolean = true,
) {
    var text by remember(enabled) {
        mutableStateOf(if (enabled) formatHex(value) else "")
    }
    var focused by remember { mutableStateOf(false) }
    var lastSent by remember { mutableLongStateOf(value) }
    var startValue by remember { mutableLongStateOf(value) }
    var dirty by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(value, focused, enabled) {
        if (!enabled) {
            text = ""
            lastSent = value
            dirty = false
        } else if (!focused) {
            text = formatHex(value)
            lastSent = value
            dirty = false
        } else if (value != lastSent && !dirty) {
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
            lastSent = value
            dirty = false
            return
        }
        val changed = parsed != startValue
        text = formatHex(parsed)
        lastSent = parsed
        dirty = false
        if (changed) {
            onCommit(parsed)
            onCommitFinished?.invoke(parsed)
        }
    }

    LemonTextField(
        value = text,
        onValueChange = { raw ->
            text = raw
            dirty = true
            parse()?.let {
                lastSent = it
                onCommit(it)
            }
        },
        modifier = modifier,
        placeholder = "#FFFFFF",
        enabled = enabled,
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
                startValue = value
                dirty = false
            } else if (focused) {
                focused = false
                commit()
            }
        },
    )
}

internal fun formatNumber(value: Float, decimals: Int): String {
    if (decimals == 0) return value.roundToInt().toString()
    // Round to the shown precision; a fitted size is a binary-search result
    // like 25.530273, and printing all of it in a 54 dp field is noise.
    val factor = 10f.pow(decimals)
    val rounded = (value * factor).roundToInt() / factor
    return rounded.toString().trimEnd('0').trimEnd('.')
}

internal fun formatHex(color: Long): String =
    String.format(java.util.Locale.US, "#%06X", color and 0xFFFFFF)
