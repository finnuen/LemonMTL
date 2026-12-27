package lemon.mtl.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The translation guidance: the profile button, then the field. No Save.
 *
 * The text saves itself: a second after typing stops, so a sentence lands as one
 * write rather than one per keystroke, and immediately when the editor leaves the
 * screen - a tab switch, the sheet closing, Back. The profile button flushes
 * first, because the window behind it switches the file this field is editing.
 *
 * One component for both places it appears - Settings → Translation and the run
 * sheet. Two copies had already drifted: the sheet's was a single-line field.
 *
 * **A chapter's card carries a second slot** (1.329): both buttons, then one
 * field per profile, each saving into its own file. The two files are never
 * merged here; the run, the `.csv` export and the project zip join them when
 * they need one string. Settings keeps the single card, because the app default
 * is one profile.
 */
@Composable
internal fun InstructionsEditor(
    profile: String,
    instructions: String,
    onSave: (String) -> Unit,
    onOpenProfiles: () -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Int = 70,
    /**
     * Reports the draft as it stands, so a host with a Run button can write it
     * before the work starts. The editor saves itself, but a run pressed in the
     * same second would otherwise read the previous text.
     */
    onDraftChange: (String) -> Unit = {},
    /** Guidance files the first-grant copy could not move (1.232). */
    pendingImports: List<String> = emptyList(),
    onRetryImports: () -> Unit = {},
    /**
     * Re-reads the profile files when the editor appears, so a guidance file
     * edited in a text editor is what the field shows rather than the text
     * loaded when the app started (1.235).
     */
    onAppear: () -> Unit = {},
    /**
     * The chapter's second slot (1.329); null keeps the card single, which is
     * what Settings uses. An empty string is a chapter with one profile: the
     * button offers the second slot and no second field is shown.
     */
    secondProfile: String? = null,
    secondInstructions: String = "",
    onSaveSecond: (String) -> Unit = {},
    onOpenSecondProfiles: () -> Unit = {},
    onSecondDraftChange: (String) -> Unit = {},
) {
    LaunchedEffect(Unit) { onAppear() }
    Column(modifier) {
        GuidanceField(
            label = if (secondProfile == null) {
                if (profile.isBlank()) {
                    "Instructions profile: None"
                } else {
                    "Instructions profile: ${literalText(profile)}"
                }
            } else {
                if (profile.isBlank()) {
                    "Primary instructions profile: None"
                } else {
                    "Primary instructions profile: ${literalText(profile)}"
                }
            },
            text = instructions,
            key = profile,
            onSave = onSave,
            onOpenProfiles = onOpenProfiles,
            minHeight = minHeight,
            onDraftChange = onDraftChange,
            showField = profile.isNotBlank(),
            hint = if (profile.isBlank()) "No instructions profile selected." else null,
        )
        if (secondProfile != null) {
            Spacer(Modifier.height(6.dp))
            GuidanceField(
                label = if (secondProfile.isBlank()) {
                    "Secondary instructions profile: None"
                } else {
                    "Secondary instructions profile: ${literalText(secondProfile)}"
                },
                text = secondInstructions,
                key = secondProfile,
                onSave = onSaveSecond,
                onOpenProfiles = onOpenSecondProfiles,
                minHeight = minHeight,
                onDraftChange = onSecondDraftChange,
                // One button, one text box: an unused slot has nothing to edit.
                showField = secondProfile.isNotBlank(),
                // The way back to one profile is not obvious: naming the primary
                // again is what clears this slot (1.329).
                hint = if (secondProfile.isNotBlank()) {
                    "Re-select **Primary instructions profile** to return to a single profile."
                } else {
                    null
                },
            )
        }
        if (pendingImports.isNotEmpty()) {
            // A guidance file the first-grant copy could not move out of
            // private storage. The profiles window has the same notice; this
            // one is where the guidance is edited, so it is reachable without
            // opening that window (1.232).
            val colors = LocalLemon.current
            Spacer(Modifier.height(6.dp))
            Text(
                "Could not copy ${pluralize(pendingImports.size, "guidance file")} from private " +
                    "storage: ${pendingImports.joinToString(", ") { literalText(it) }}",
                style = LemonType.small,
                color = colors.destructive,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = onRetryImports) {
                Text("Retry", color = colors.primary)
            }
        }
    }
}

/**
 * One profile's button and field, and the save that belongs to it. The draft is
 * keyed on [key] (the profile's name), so a switch to another file replaces the
 * editor's state without disturbing the other slot's.
 */
@Composable
private fun GuidanceField(
    label: String,
    text: String,
    key: String,
    onSave: (String) -> Unit,
    onOpenProfiles: () -> Unit,
    minHeight: Int,
    onDraftChange: (String) -> Unit,
    showField: Boolean = true,
    /** A line between the button and the field, for a rule the field cannot say (1.329). */
    hint: String? = null,
) {
    var draft by remember(key) { mutableStateOf(text) }
    var saved by remember(key) { mutableStateOf(text) }
    // The save coming back is not an outside change; a profile switch or an
    // imported .csv is, and has to replace what is on screen. A reload can also
    // arrive while the field is being typed into (the run sheet's open, the app
    // coming back from the background); it must never discard those keystrokes
    // (1.235).
    LaunchedEffect(text) {
        if (text != saved && draft == saved) {
            draft = text
            saved = text
            onDraftChange(text)
        }
    }
    LaunchedEffect(draft) {
        if (draft == saved) return@LaunchedEffect
        delay(1_000)
        if (draft != saved) {
            saved = draft
            onSave(draft)
        }
    }
    // Leaving with a pending edit writes it now; an untouched field writes
    // nothing, so a profile that failed to read is not handed back as blank.
    val latestDraft = rememberUpdatedState(draft)
    val latestSaved = rememberUpdatedState(saved)
    val latestSave = rememberUpdatedState(onSave)
    DisposableEffect(Unit) {
        onDispose {
            if (latestDraft.value != latestSaved.value) latestSave.value(latestDraft.value)
        }
    }

    OutlineButton(
        text = label,
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            // Flush first: the window switches the file under this field.
            if (draft != saved) {
                saved = draft
                onSave(draft)
            }
            onOpenProfiles()
        },
    )
    if (hint != null) {
        Spacer(Modifier.height(4.dp))
        Text(
            hint,
            style = LemonType.tiny,
            color = LocalLemon.current.mutedForeground,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (showField) {
        Spacer(Modifier.height(6.dp))
        LemonTextField(
            value = draft,
            onValueChange = {
                draft = it
                onDraftChange(it)
            },
            // Multi-line: the guidance is a few sentences, and a single-line
            // field hid everything past the first.
            singleLine = false,
            minHeight = minHeight,
            placeholder = "Optional guidance for tone, names and formatting.",
            startCaret = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
