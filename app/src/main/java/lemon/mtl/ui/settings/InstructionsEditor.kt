package lemon.mtl.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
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
) {
    LaunchedEffect(Unit) { onAppear() }
    // Keyed on the profile: switching one replaces the whole editor's state.
    var draft by remember(profile) { mutableStateOf(instructions) }
    var saved by remember(profile) { mutableStateOf(instructions) }
    // The save coming back is not an outside change; a profile switch or an
    // imported .csv is, and has to replace what is on screen. A reload can also
    // arrive while the field is being typed into (the run sheet's open, the app
    // coming back from the background); it must never discard those keystrokes
    // (1.235).
    LaunchedEffect(instructions) {
        if (instructions != saved && draft == saved) {
            draft = instructions
            saved = instructions
            onDraftChange(instructions)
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
    // Leaving with a pending edit writes it now; the view model drops a write
    // that changes nothing.
    val latestDraft = rememberUpdatedState(draft)
    val latestSave = rememberUpdatedState(onSave)
    DisposableEffect(Unit) {
        onDispose { latestSave.value(latestDraft.value) }
    }

    Column(modifier) {
        OutlineButton(
            text = "Instructions profile: $profile",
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
            placeholder = "Optional guidance for tone, names, and formatting.",
            startCaret = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (pendingImports.isNotEmpty()) {
            // A guidance file the first-grant copy could not move out of
            // private storage. The profiles window has the same notice; this
            // one is where the guidance is edited, so it is reachable without
            // opening that window (1.232).
            val colors = LocalLemon.current
            Spacer(Modifier.height(6.dp))
            Text(
                "Could not copy ${pluralize(pendingImports.size, "guidance file")}: " +
                    pendingImports.joinToString(", "),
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
