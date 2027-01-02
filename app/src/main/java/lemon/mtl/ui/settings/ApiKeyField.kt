package lemon.mtl.ui.settings

import android.content.ClipboardManager
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import lemon.mtl.ai.cleanCredential
import lemon.mtl.ui.components.LemonTextField

/**
 * Known key prefixes. Any shorter prefix comes after the longer prefixes it
 * starts with. Only these fixed prefixes are recognized; the key body is never
 * scanned, so a hyphen or underscore inside the key cannot turn part of the
 * body into a prefix (1.553).
 */
private val KEY_PREFIXES = listOf(
    "sk-ant-api03-",
    "sk-ant-",
    "sk-proj-",
    "sk-or-v1-",
    "sk-or-",
    "oc_sk_",
    "ok_live_",
    "gsk_",
    "xai-",
    "vck_",
    "hf_",
    "sk-",
    "AIza",
)

/**
 * What the API key field shows when it does not have focus: a few characters
 * from each end, never the whole key. A known provider prefix stays whole,
 * followed by the next four characters and the last four, separated by `...`;
 * without a prefix it is the first four and last four. A prefix with fewer than
 * twelve characters after it falls back to the unprefixed form so at least four
 * characters stay hidden. A short value is all bullets, because showing both
 * ends of it would be showing it.
 */
internal fun keyIndicator(key: String): String {
    val clean = key.cleanCredential()
    if (clean.length <= 10) return "\u2022".repeat(clean.length.coerceAtMost(10))
    val prefix = KEY_PREFIXES.firstOrNull { clean.startsWith(it) }
    // Keep at least four characters hidden after a prefix; a shorter remainder
    // falls back to the unprefixed four-character form (1.554).
    val head = if (prefix != null && clean.length - prefix.length >= 12) {
        prefix + clean.substring(prefix.length, prefix.length + 4)
    } else {
        clean.take(4)
    }
    return "$head...${clean.takeLast(4)}"
}

/**
 * The API key vault shared by the Settings provider card and the provider
 * config window. While focused the whole key is visible and editable; once it
 * loses focus a nonblank key locks to [keyIndicator], dimmed and untappable,
 * and cannot be copied out. A new key comes in through the paste button or a
 * long press on the locked field; X clears it.
 */
@Composable
internal fun ApiKeyField(
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    placeholder: String,
    clearTitle: String,
    clearMessage: String,
    modifier: Modifier = Modifier,
    onFocusChanged: (Boolean) -> Unit = {},
    onDone: () -> Unit = {},
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val locked = !focused && value.isNotBlank()

    fun pastedKey(): String? = context
        .getSystemService(ClipboardManager::class.java)
        ?.primaryClip
        ?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)
        ?.coerceToText(context)
        ?.toString()
        ?.cleanCredential()

    fun pasteKey() {
        val pasted = pastedKey() ?: return
        onValueChange(pasted)
        focused = true
    }

    LaunchedEffect(focused) {
        if (focused) focus.requestFocus()
    }

    CompositionLocalProvider(
        LocalTextToolbar provides NoCopyToolbar(LocalTextToolbar.current),
    ) {
        Box(modifier) {
            LemonTextField(
                // A locked field shows the indicator instead of the key; making
                // it the field's value keeps the same box and trailing buttons.
                value = if (locked) keyIndicator(value) else value,
                onValueChange = onValueChange,
                placeholder = placeholder,
                modifier = Modifier
                    .fillMaxWidth()
                    .filterTextContextMenuComponents { component ->
                        component.key !== TextContextMenuKeys.CopyKey &&
                            component.key !== TextContextMenuKeys.CutKey
                    },
                enabled = !locked,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        focusManager.clearFocus()
                        onDone()
                    },
                ),
                focusRequester = focus,
                onFocusChanged = { isFocused ->
                    focused = isFocused
                    onFocusChanged(isFocused)
                },
                trailing = {
                    PasteClearActions(
                        pasteLabel = "Paste API key",
                        clearLabel = "Clear API key",
                        clearTitle = clearTitle,
                        clearMessage = clearMessage,
                        clearEnabled = value.isNotBlank(),
                        onPaste = { pasted ->
                            onValueChange(pasted)
                            focused = true
                        },
                        onClear = onClear,
                    )
                },
            )
            if (locked) {
                // A disabled field still runs its own selection gestures, and a
                // long press there reached the toolbar before it was ready (a
                // crash). This transparent strip takes every touch over the
                // text area: a tap does nothing, a long press pastes. It stops
                // short of the trailing pair so paste and X stay tappable.
                Box(
                    Modifier
                        .matchParentSize()
                        .padding(end = 72.dp)
                        .pointerInput(locked) {
                            detectTapGestures(
                                onTap = {},
                                onLongPress = { pasteKey() },
                            )
                        },
                )
            }
        }
    }
}

/**
 * The platform selection menu with Copy and Cut removed. The API key field can
 * be pasted into and typed, but its contents cannot be copied out, even while
 * it is focused; Select all and Paste stay because they do not reveal the key.
 * The field's own paste button is the explicit route when the menu is awkward.
 */
internal class NoCopyToolbar(private val delegate: TextToolbar) : TextToolbar {
    override val status: TextToolbarStatus get() = delegate.status

    override fun showMenu(
        rect: androidx.compose.ui.geometry.Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) {
        delegate.showMenu(
            rect = rect,
            onCopyRequested = null,
            onPasteRequested = onPasteRequested,
            onCutRequested = null,
            onSelectAllRequested = onSelectAllRequested,
        )
    }

    override fun hide() = delegate.hide()
}
