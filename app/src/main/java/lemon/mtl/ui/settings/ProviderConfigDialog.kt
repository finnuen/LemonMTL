package lemon.mtl.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import lemon.mtl.ai.Provider
import lemon.mtl.ai.ProviderSetup
import lemon.mtl.ai.Providers
import lemon.mtl.ai.cleanCredential
import lemon.mtl.domain.literalText
import lemon.mtl.ui.components.AlertDialog
import lemon.mtl.ui.components.DialogContentMaxHeight
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.Text
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * API key and model selection for one provider, used both when adding a
 * fallback and when editing an existing fallback row. The models load live
 * from the provider once its key (and base URL for a custom endpoint) is set;
 * the search box filters them, favourites sort first with star toggles, and
 * models already used as main/another fallback for this provider are delisted.
 * Select saves key/model/base/models. In the Add provider flow Cancel closes
 * every provider window back to Settings and Back/swipe returns one window;
 * editing an existing fallback's Cancel/Back returns to the fallback window.
 */
@Composable
internal fun ProviderConfigDialog(
    providerId: String,
    providerLabel: String,
    setup: ProviderSetup,
    local: Boolean,
    favorites: Set<String>,
    /** Models already used by the main provider or another fallback for this provider. */
    takenModels: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onFetchModels: suspend (key: String, baseUrl: String) -> Result<List<String>>,
    onSave: (key: String, model: String, baseUrl: String, models: List<String>) -> Unit,
    /** Cancel closes the whole Add provider flow back to Settings. */
    onCancel: () -> Unit,
    /** System Back/swipe returns to the provider list (or fallback when editing). */
    onBack: () -> Unit,
) {
    val colors = LocalLemon.current
    val listState = rememberLazyListState()
    val needsModel = Providers.kindOf(providerId) != Provider.Kind.DEEPL
    val needsBase = Providers.needsBaseUrl(providerId)
    val keyHint = if (Providers.isCustom(providerId)) {
        "API key"
    } else {
        Provider.from(providerId).keyHint.ifBlank { "API key" }
    }
    var keyDraft by remember(providerId) { mutableStateOf(setup.key) }
    var baseDraft by remember(providerId) { mutableStateOf(setup.baseUrl) }
    var modelDraft by remember(providerId) {
        mutableStateOf(
            if (setup.model.isNotBlank() && takenModels.none { it.equals(setup.model, ignoreCase = true) }) {
                setup.model
            } else {
                ""
            },
        )
    }
    var modelsDraft by remember(providerId) { mutableStateOf(setup.models) }
    var query by remember(providerId) { mutableStateOf("") }
    var favoritesDraft by remember(providerId) { mutableStateOf(favorites) }
    var loading by remember(providerId) { mutableStateOf(false) }
    var error by remember(providerId) { mutableStateOf<String?>(null) }
    var refresh by remember(providerId) { mutableIntStateOf(0) }

    val keyReady = keyDraft.cleanCredential().isNotBlank()
    val baseReady = baseDraft.cleanCredential().isNotBlank()
    val readyToFetch = needsModel && if (needsBase) baseReady else keyReady

    LaunchedEffect(providerId, keyDraft, baseDraft, refresh) {
        if (!needsModel) return@LaunchedEffect
        if (!readyToFetch) {
            loading = false
            error = null
            return@LaunchedEffect
        }
        delay(700)
        loading = true
        error = null
        val result = onFetchModels(keyDraft.cleanCredential(), baseDraft.cleanCredential())
        loading = false
        result.onSuccess { list ->
            if (list.isNotEmpty()) modelsDraft = list
        }.onFailure { failure ->
            error = failure.message ?: "Could not load the model list."
        }
    }

    val choices = remember(modelsDraft, modelDraft) {
        if (modelDraft.isNotBlank() && modelDraft !in modelsDraft) {
            listOf(modelDraft) + modelsDraft
        } else {
            modelsDraft
        }
    }
    val takenNormalized = remember(takenModels) {
        takenModels.filter { it.isNotBlank() }.map { it.lowercase() }.toSet()
    }
    val availableChoices = remember(choices, takenNormalized) {
        choices.filterNot { it.lowercase() in takenNormalized }.distinct()
    }
    val orderedChoices = remember(availableChoices, favoritesDraft, query) {
        val needle = query.trim().lowercase()
        availableChoices
            .filter { needle.isEmpty() || it.lowercase().contains(needle) }
            .sortedWith(compareBy({ if (it in favoritesDraft) 0 else 1 }, { it.lowercase() }))
    }
    val canSelect = !needsModel ||
        (modelDraft.isNotBlank() && modelDraft.lowercase() !in takenNormalized)

    AlertDialog(
        onDismissRequest = onBack,
        title = { Text(literalText(providerLabel), style = LemonType.heading) },
        text = {
            Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                FieldLabel(if (local) "API key (optional)" else "API key")
                Spacer(Modifier.height(5.dp))
                ApiKeyField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    onClear = { keyDraft = "" },
                    placeholder = if (local) "Optional - leave empty for a local server" else keyHint,
                    clearTitle = "Clear API key?",
                    clearMessage = "The API key field will be cleared. " +
                        "The provider is not changed until you tap Select.",
                    modifier = Modifier.fillMaxWidth(),
                )
                if (needsBase) {
                    Spacer(Modifier.height(8.dp))
                    FieldLabel("Base URL")
                    Spacer(Modifier.height(5.dp))
                    LemonTextField(
                        value = baseDraft,
                        onValueChange = { baseDraft = it },
                        placeholder = "http://192.168.1.10:11434/v1",
                        modifier = Modifier.fillMaxWidth(),
                        trailing = {
                            PasteClearActions(
                                pasteLabel = "Paste base URL",
                                clearLabel = "Clear base URL",
                                clearTitle = "Clear base URL?",
                                clearMessage = "The base URL field will be cleared. " +
                                    "The endpoint is not changed until you tap Select.",
                                clearEnabled = baseDraft.isNotBlank(),
                                onPaste = { baseDraft = it },
                                onClear = { baseDraft = "" },
                            )
                        },
                    )
                }
                if (needsModel) {
                    Spacer(Modifier.height(8.dp))
                    LemonTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "Search models",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FieldLabel("Models")
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = { refresh++ },
                            enabled = readyToFetch && !loading,
                        ) {
                            Text(
                                "Refresh",
                                style = LemonType.tiny,
                                color = if (readyToFetch && !loading) {
                                    colors.primary
                                } else {
                                    colors.mutedForeground
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    if (!readyToFetch) {
                        Text(
                            "Enter the ${if (needsBase) "base URL" else "API key"} to load models.",
                            style = LemonType.tiny,
                            color = colors.mutedForeground,
                        )
                    } else if (loading && availableChoices.isEmpty()) {
                        Text(
                            "Loading models…",
                            style = LemonType.tiny,
                            color = colors.mutedForeground,
                        )
                    }
                    if (error != null) {
                        Text(
                            "Could not load models: ${literalText(error.orEmpty())}",
                            style = LemonType.tiny,
                            color = colors.destructive,
                        )
                    }
                    if (readyToFetch && availableChoices.isEmpty() && !loading && error == null) {
                        Text(
                            if (choices.isNotEmpty()) {
                                "All returned models are already selected."
                            } else {
                                "No models were returned. Tap **Refresh** to try again."
                            },
                            style = LemonType.tiny,
                            color = colors.mutedForeground,
                        )
                    }
                    val typed = query.trim()
                    val typedTaken = typed.isNotEmpty() && typed.lowercase() in takenNormalized
                    if (typedTaken) {
                        Text(
                            "This model is already selected.",
                            style = LemonType.tiny,
                            color = colors.mutedForeground,
                        )
                    } else if (typed.isNotEmpty() &&
                        availableChoices.none { it.equals(typed, ignoreCase = true) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    modelDraft = typed
                                    query = ""
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "Use **${literalText(typed)}**",
                                style = LemonType.body,
                                color = colors.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (orderedChoices.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        LazyColumn(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .scrollIndicator(listState),
                            state = listState,
                            contentPadding = PaddingValues(start = 14.dp),
                        ) {
                            items(orderedChoices, key = { it }) { model ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { modelDraft = model }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(16.dp)) {
                                        if (model == modelDraft) {
                                            Icon(
                                                Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = colors.primary,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        literalText(model),
                                        style = LemonType.body,
                                        color = if (model == modelDraft) {
                                            colors.primary
                                        } else {
                                            colors.foreground
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    val starred = model in favoritesDraft
                                    GhostIconButton(
                                        icon = if (starred) Icons.Filled.Star else Icons.Filled.StarBorder,
                                        contentDescription = if (starred) {
                                            "Remove $model from favourites"
                                        } else {
                                            "Add $model to favourites"
                                        },
                                        size = 30,
                                        tint = if (starred) colors.primary else colors.mutedForeground,
                                        onClick = {
                                            favoritesDraft = if (starred) {
                                                favoritesDraft - model
                                            } else {
                                                favoritesDraft + model
                                            }
                                            onToggleFavorite(model)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    onSave(keyDraft, modelDraft, baseDraft, modelsDraft)
                },
                enabled = canSelect,
            ) {
                Text(
                    "Select",
                    color = if (canSelect) colors.primary else colors.mutedForeground,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onCancel) { Text("Cancel") }
        },
        containerColor = colors.popover,
    )
}
