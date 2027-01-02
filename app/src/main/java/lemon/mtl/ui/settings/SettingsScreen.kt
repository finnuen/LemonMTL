package lemon.mtl.ui.settings

import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import lemon.mtl.ui.components.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import lemon.mtl.BuildConfig
import lemon.mtl.data.LogFiles
import lemon.mtl.data.UpdateState
import lemon.mtl.domain.BubbleFit
import lemon.mtl.domain.MAX_UNION_COVERAGE
import lemon.mtl.domain.MIN_UNION_COVERAGE
import lemon.mtl.domain.Untitled
import lemon.mtl.domain.formatDuration
import lemon.mtl.domain.formatHms
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.model.RunSummary
import lemon.mtl.export.MAX_EXPORT_DIGITS
import lemon.mtl.export.MIN_EXPORT_DIGITS
import lemon.mtl.model.Fonts
import lemon.mtl.model.FontCatalog
import lemon.mtl.ai.ThreadMode
import lemon.mtl.ai.Provider
import lemon.mtl.ai.ProviderFallback
import lemon.mtl.ai.Providers
import lemon.mtl.ai.ModelChoice
import lemon.mtl.ai.ModelKind
import lemon.mtl.ai.Reasoning
import lemon.mtl.ai.StageModels
import lemon.mtl.ai.Threading
import lemon.mtl.ai.cleanCredential
import lemon.mtl.model.Languages
import lemon.mtl.model.ModelLibrary
import lemon.mtl.render.TextFit
import lemon.mtl.service.BackgroundPerformance
import lemon.mtl.service.CompletionSound
import lemon.mtl.ui.components.ColorRow
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.components.boldMarked
import lemon.mtl.ui.components.DropdownField
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.FontPicker
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.ModelPicker
import lemon.mtl.ui.components.NumberField
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.StageModelPicker
import lemon.mtl.ui.components.StepButton
import lemon.mtl.ui.components.ToggleRow
import lemon.mtl.ui.theme.LemonThemes
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.LemonViewModel
import lemon.mtl.vm.SettingsState

@Composable
fun SettingsScreen(
    vm: LemonViewModel,
    settings: SettingsState,
    update: UpdateState,
    version: String,
    /** The open project's name, and how many textboxes it has; null when none is open. */
    projectName: String? = null,
    textCount: Int = 0,
    /** The selected models' missing files, so the Pipeline tab can offer the download. */
    missingModels: Int = 0,
    missingModelBytes: Long = 0,
    /** Every choice in every stage, for "Download all models". */
    missingAllModels: Int = 0,
    missingAllBytes: Long = 0,
    modelDownload: Float? = null,
    modelDownloadLabel: String = "",
    onDownloadModels: () -> Unit = {},
    onDownloadAllModels: () -> Unit = {},
    onCancelModelDownload: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLemon.current
    // Reopens on the last tab used; Pipeline is the default and what the
    // missing-model banner selects when it sends the user here (1.553).
    val tab = SettingsTab.values().firstOrNull { it.name == settings.settingsTab } ?: SettingsTab.PIPELINE
    val scope = rememberCoroutineScope()
    val fontPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> if (uris.isNotEmpty()) vm.importLocalFonts(uris) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var showInstructionProfiles by remember { mutableStateOf(false) }
    // The API key is edited in place as ordinary text: it is visible while the
    // field has focus and a short masked indicator when it does not. It
    // saves itself when it loses focus, when the provider or tab changes, and
    // when Settings is left, so there is no Save button and nothing is left
    // unsaved. The indicator is plain text, never the whole stored key; the
    // field itself asks for no password keyboard, because the secure keyboard
    // some phones show for one covers the screen.
    var keyDraft by remember(settings.provider, settings.geminiKey) {
        mutableStateOf(settings.geminiKey)
    }
    fun saveKey() {
        val typed = keyDraft.cleanCredential()
        if (typed != settings.geminiKey) vm.updateSettings { it.copy(geminiKey = typed) }
    }
    fun leave() {
        saveKey()
        onBack()
    }
    BackHandler { leave() }
    val models = settings.geminiModels

    fun refreshModels() {
        scope.launch {
            testResult = "Loading models…"
            vm.listModels { list, error ->
                testResult = error ?: if (list.isEmpty()) "The provider returned no models." else "${list.size} models available."
            }
        }
    }
    // Persisted, so this only fires the first time a key exists.
    LaunchedEffect(Unit) {
        if (models.isEmpty() && settings.geminiKey.isNotBlank()) refreshModels()
    }

    val focusManager = LocalFocusManager.current
    Column(
        modifier
            .fillMaxSize()
            .background(colors.titlebar)
            // A tap on the screen's own background (not on a control, which
            // consumes its press) ends editing, so the key field saves itself
            // and falls back to its indicator.
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GhostIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = { leave() })
            Text("Settings", style = LemonType.heading, color = colors.foreground)
            Spacer(Modifier.weight(1f))
            Text("Lemon MTL $version", style = LemonType.tiny, color = colors.mutedForeground)
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SettingsTab.values().forEach { item ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (tab == item) colors.accent else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable {
                            // The key saves itself when the provider tab is left.
                            saveKey()
                            if (item.name != settings.settingsTab) {
                                vm.updateSettings { it.copy(settingsTab = item.name) }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        item.label,
                        style = LemonType.tiny,
                        color = if (tab == item) colors.accentForeground else colors.mutedForeground,
                        maxLines = 1,
                    )
                }
            }
        }

        // The tab content's own scroll. A slide-select over the custom fonts
        // holds it still while the drag runs (1.283, 1.286).
        val contentScroll = rememberScrollState()
        var fontsSelecting by remember { mutableStateOf(false) }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(top = 12.dp)
                .verticalScroll(contentScroll, enabled = !fontsSelecting)
                .padding(bottom = 24.dp),
        ) {
            when (tab) {
                SettingsTab.APPEARANCE -> AppearanceSection(settings) { transform ->
                    vm.updateSettings(transform)
                }

                SettingsTab.PIPELINE -> PipelineSection(
                    settings = settings,
                    update = { transform -> vm.updateSettings(transform) },
                    missingModels = missingModels,
                    missingModelBytes = missingModelBytes,
                    missingAllModels = missingAllModels,
                    missingAllBytes = missingAllBytes,
                    modelDownload = modelDownload,
                    modelDownloadLabel = modelDownloadLabel,
                    onDownloadModels = onDownloadModels,
                    onDownloadAllModels = onDownloadAllModels,
                    onCancelModelDownload = onCancelModelDownload,
                    onDeleteModel = vm::deleteModel,
                    onClearHistory = vm::clearUndoHistoryFiles,
                )

                SettingsTab.PROVIDERS -> {
                    val provider = Provider.from(settings.provider)
                    val providerName = if (settings.provider.isBlank()) {
                        "Translator is not selected"
                    } else {
                        Providers.labelOf(settings.provider, settings.customEndpoints)
                    }
                    val isLocal = settings.customEndpoints
                        .firstOrNull { it.id == settings.provider }?.local == true
                    var showProviders by remember { mutableStateOf(false) }
                    var showFallback by remember { mutableStateOf(false) }
                    var showAddProvider by remember { mutableStateOf(false) }
                    var configProvider by remember { mutableStateOf<String?>(null) }
                    var configEntry by remember { mutableStateOf<ProviderFallback?>(null) }
                    var configAdding by remember { mutableStateOf(false) }
                    Card {
                        Text("Translation provider", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "The chosen provider translates; when fallback is on, the next providers " +
                                "take over if it fails. Each provider keeps its own API key, model and " +
                                "favourites on this device.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(10.dp))
                        FieldLabel("Provider")
                        Spacer(Modifier.height(5.dp))
                        // A field that opens the picker, the way a model or a
                        // font does: the list needs a star per row, and the
                        // custom endpoints need rename and delete.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.background)
                                .border(1.dp, colors.input, RoundedCornerShape(8.dp))
                                .clickable { showProviders = true }
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                literalText(providerName),
                                style = LemonType.body,
                                color = colors.foreground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text("▾", style = LemonType.small, color = colors.mutedForeground)
                        }
                        if (settings.fallbackEntries.isNotEmpty() || settings.fallbackEnabled) {
                            Spacer(Modifier.height(5.dp))
                            val names = settings.fallbackEntries
                                .joinToString(", ") { entry ->
                                    val label = Providers.labelOf(entry.providerId, settings.customEndpoints)
                                    if (entry.model.isNotBlank()) "$label (${entry.model})" else label
                                }
                            val stateLabel = if (settings.fallbackEnabled) "on" else "off"
                            val fallbackLine = if (names.isBlank()) {
                                "Fallback: $stateLabel"
                            } else {
                                "Fallback: $stateLabel · $names"
                            }
                            Text(
                                literalText(fallbackLine),
                                style = LemonType.tiny,
                                color = colors.mutedForeground,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        if (settings.provider.isBlank()) {
                            Text(
                                "Translator is not selected. Pick a provider above.",
                                style = LemonType.small,
                                color = colors.mutedForeground,
                            )
                        } else {
                        FieldLabel(if (isLocal) "API key (optional)" else "API key")
                        Spacer(Modifier.height(5.dp))
                        val keyHint = when {
                            isLocal -> "Optional — leave empty for a local server"
                            Providers.isCustom(settings.provider) -> "API key"
                            else -> provider.keyHint.ifBlank { "API key" }
                        }
                        // The key is a small vault, shared with the provider
                        // config window: visible while focused, locked to a
                        // masked indicator once it loses focus.
                        var keyFocused by remember(settings.provider) { mutableStateOf(false) }
                        ApiKeyField(
                            value = keyDraft,
                            onValueChange = { keyDraft = it },
                            onClear = {
                                keyDraft = ""
                                vm.updateSettings { it.copy(geminiKey = "") }
                            },
                            placeholder = keyHint,
                            clearTitle = "Clear API key?",
                            clearMessage = "The API key will be removed from this provider. " +
                                "Paste or type it again to use the provider.",
                            modifier = Modifier.fillMaxWidth(),
                            onFocusChanged = { focused ->
                                keyFocused = focused
                                if (!focused) saveKey()
                            },
                            onDone = { saveKey() },
                        )
                        // A safety net for the app being backgrounded mid-edit:
                        // save a pause in typing, while the field still saves on
                        // the way out.
                        LaunchedEffect(keyDraft) {
                            if (keyFocused) {
                                kotlinx.coroutines.delay(800)
                                saveKey()
                            }
                        }
                        if (Providers.needsBaseUrl(settings.provider)) {
                            Spacer(Modifier.height(8.dp))
                            FieldLabel("Base URL")
                            Spacer(Modifier.height(5.dp))
                            var base by remember(settings.providerBaseUrl) { mutableStateOf(settings.providerBaseUrl) }
                            LemonTextField(
                                value = base,
                                onValueChange = { text ->
                                    base = text
                                    vm.updateSettings { it.copy(providerBaseUrl = text.trim()) }
                                },
                                placeholder = "http://192.168.1.10:11434/v1",
                                modifier = Modifier.fillMaxWidth(),
                                trailing = {
                                    PasteClearActions(
                                        pasteLabel = "Paste base URL",
                                        clearLabel = "Clear base URL",
                                        clearTitle = "Clear base URL?",
                                        clearMessage = "The base URL will be removed from this endpoint. " +
                                            "Enter or paste a URL before using it.",
                                        clearEnabled = base.isNotBlank(),
                                        onPaste = { pasted ->
                                            base = pasted
                                            vm.updateSettings { it.copy(providerBaseUrl = pasted) }
                                        },
                                        onClear = {
                                            base = ""
                                            vm.updateSettings { it.copy(providerBaseUrl = "") }
                                        },
                                    )
                                },
                            )
                             if (base.startsWith("http://", ignoreCase = true)) {
                                 Spacer(Modifier.height(4.dp))
                                 Text(
                                     "Plain HTTP sends the prompt and this provider's API key unencrypted. " +
                                         "Use it only on a trusted local network.",
                                     style = LemonType.tiny,
                                     color = colors.destructive,
                                 )
                             }
                            // A local server often has a certificate Android does
                            // not trust; the toggle is offered only there, and
                            // only for an https address (1.251).
                            if (isLocal && base.startsWith("https://", ignoreCase = true)) {
                                Spacer(Modifier.height(2.dp))
                                ToggleRow(
                                    title = "Skip certificate verification",
                                    description = "Only for this local endpoint, when its HTTPS " +
                                        "certificate is not trusted by Android. Leave it off " +
                                        "unless the endpoint fails without it.",
                                    checked = settings.allowInsecureSsl,
                                    onCheckedChange = { checked ->
                                        vm.updateSettings { it.copy(allowInsecureSsl = checked) }
                                    },
                                )
                                if (settings.allowInsecureSsl) {
                                    Text(
                                        "Certificate verification is off for this endpoint: page text " +
                                            "and any API key can be read or changed by anything " +
                                            "between this phone and the server.",
                                        style = LemonType.tiny,
                                        color = colors.destructive,
                                    )
                                }
                            }
                        }
                        if (isLocal) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Local endpoint: the answer streams as the model writes it, so the " +
                                    "progress strip counts characters as they arrive. There is no total " +
                                    "timeout — ten minutes with no data is the only failure — timeouts " +
                                    "are not retried, and **Stop** cancels the request.",
                                style = LemonType.tiny,
                                color = colors.mutedForeground,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlineButton("Test") {
                                saveKey()
                                scope.launch {
                                    testResult = "Testing…"
                                    vm.testProvider { result -> testResult = result }
                                }
                            }
                        }
                        testResult?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                literalText(it),
                                style = LemonType.tiny,
                                color = colors.mutedForeground,
                            )
                        }
                        if (provider.needsModel) {
                            Spacer(Modifier.height(12.dp))
                            FieldLabel("Model")
                            Spacer(Modifier.height(5.dp))
                            ModelPicker(
                                value = settings.geminiModel,
                                models = settings.geminiModels,
                                favorites = settings.favoriteModels,
                                modifier = Modifier.fillMaxWidth(),
                                onSelect = { model -> vm.updateSettings { it.copy(geminiModel = model) } },
                                onToggleFavorite = vm::toggleFavoriteModel,
                                onRefresh = { refreshModels() },
                            )
                            if (settings.geminiModels.isEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Tap **Refresh** to fetch this provider's model list, or type a model name in the model window.",
                                    style = LemonType.tiny,
                                    color = colors.mutedForeground,
                                )
                            }
                        }
                        }
                    }

                    if (showProviders) {
                        ProviderPickerDialog(
                            providerId = settings.provider,
                            customEndpoints = settings.customEndpoints,
                            favoriteProviders = settings.favoriteProviders,
                            baseUrlOf = vm::providerBaseUrl,
                            onSelect = { id ->
                                saveKey()
                                vm.selectProvider(id)
                            },
                            onOpenFallback = {
                                showProviders = false
                                showFallback = true
                            },
                            onCreate = {
                                saveKey()
                                vm.createCustomEndpoint()
                            },
                            onCreateLocal = {
                                saveKey()
                                vm.createCustomEndpoint(local = true)
                            },
                            onRename = vm::renameCustomEndpoint,
                            onDelete = vm::deleteCustomEndpoint,
                            onToggleFavorite = vm::toggleFavoriteProvider,
                            onDismiss = { showProviders = false },
                        )
                    }

                    if (showFallback) {
                        ProviderFallbackDialog(
                            fallbackEntries = settings.fallbackEntries,
                            fallbackEnabled = settings.fallbackEnabled,
                            customEndpoints = settings.customEndpoints,
                            onEdit = { entry ->
                                showFallback = false
                                configAdding = false
                                configEntry = entry
                                configProvider = entry.providerId
                            },
                            onRemove = vm::removeFallbackProvider,
                            onReorder = vm::reorderFallbackProviders,
                            onAddProvider = {
                                showFallback = false
                                showAddProvider = true
                            },
                            onToggleEnabled = { enabled ->
                                saveKey()
                                vm.setFallbackEnabled(enabled)
                            },
                            onDismiss = { showFallback = false },
                        )
                    }

                    if (showAddProvider) {
                        ProviderAddDialog(
                            customEndpoints = settings.customEndpoints,
                            favoriteProviders = settings.favoriteProviders,
                            baseUrlOf = vm::providerBaseUrl,
                            onPick = { id ->
                                showAddProvider = false
                                configAdding = true
                                configEntry = null
                                configProvider = id
                            },
                            onCancel = {
                                showAddProvider = false
                                showFallback = false
                                configProvider = null
                                configEntry = null
                                configAdding = false
                            },
                            onBack = {
                                showAddProvider = false
                                showFallback = true
                            },
                        )
                    }

                    configProvider?.let { id ->
                        val setup = remember(id, configEntry) {
                            val stored = vm.providerSetup(id)
                            configEntry?.let { stored.copy(model = it.model) } ?: stored
                        }
                        val label = Providers.labelOf(id, settings.customEndpoints)
                        val local = settings.customEndpoints.firstOrNull { it.id == id }?.local == true
                        val currentModel = configEntry?.model.orEmpty()
                        // Already selected main/fallback models are delisted; the
                        // row being edited keeps its own model selectable.
                        val takenModels = buildSet {
                            if (settings.provider == id &&
                                settings.geminiModel.isNotBlank() &&
                                !settings.geminiModel.equals(currentModel, ignoreCase = true)
                            ) {
                                add(settings.geminiModel)
                            }
                            settings.fallbackEntries.forEach { entry ->
                                if (entry.providerId == id &&
                                    entry != configEntry &&
                                    entry.model.isNotBlank() &&
                                    !entry.model.equals(currentModel, ignoreCase = true)
                                ) {
                                    add(entry.model)
                                }
                            }
                        }
                        ProviderConfigDialog(
                            providerId = id,
                            providerLabel = label,
                            setup = setup,
                            local = local,
                            favorites = remember(id) { vm.providerFavorites(id) },
                            takenModels = takenModels,
                            onToggleFavorite = { model -> vm.toggleFavoriteModelFor(id, model) },
                            onFetchModels = { key, baseUrl ->
                                vm.fetchProviderModels(id, key, baseUrl)
                            },
                            onSave = { key, model, baseUrl, models ->
                                vm.saveProviderConfiguration(
                                    id = id,
                                    key = key,
                                    model = model,
                                    baseUrl = baseUrl,
                                    models = models,
                                    // Adding/editing a fallback for the main provider
                                    // must not overwrite the main provider's model.
                                    updateProviderModel = settings.provider != id,
                                )
                                if (configAdding) {
                                    vm.addFallbackProvider(id, model)
                                } else {
                                    configEntry?.let { vm.updateFallbackProvider(it, model) }
                                }
                                configProvider = null
                                configEntry = null
                                showFallback = true
                            },
                            onCancel = {
                                val adding = configAdding
                                configProvider = null
                                configEntry = null
                                configAdding = false
                                if (adding) {
                                    // Cancel from Add provider exits every provider modal.
                                    showAddProvider = false
                                    showFallback = false
                                } else {
                                    showFallback = true
                                }
                            },
                            onBack = {
                                val adding = configAdding
                                configProvider = null
                                configEntry = null
                                configAdding = false
                                if (adding) {
                                    showAddProvider = true
                                } else {
                                    showFallback = true
                                }
                            },
                        )
                    }
                }

                SettingsTab.TRANSLATION -> {
                    Card {
                        FieldLabel("Source language")
                        Spacer(Modifier.height(5.dp))
                        DropdownField(
                            value = settings.sourceLanguage,
                            options = Languages.SOURCES.map { it to it },
                            modifier = Modifier.fillMaxWidth(),
                            onSelect = { language -> vm.updateSettings { it.copy(sourceLanguage = language) } },
                        )
                        Spacer(Modifier.height(10.dp))
                        FieldLabel("Target language")
                        Spacer(Modifier.height(5.dp))
                        DropdownField(
                            value = settings.targetLanguage,
                            options = Languages.TARGETS.map { it to it },
                            modifier = Modifier.fillMaxWidth(),
                            onSelect = { language -> vm.updateSettings { it.copy(targetLanguage = language) } },
                        )
                        Spacer(Modifier.height(10.dp))
                        ToggleRow(
                            title = "Show source if translation is empty",
                            description = "A text box with no translation yet shows its OCR text " +
                                "on the page. This affects the canvas and exports only; the stored " +
                                "translation stays empty.",
                            checked = settings.showSourceIfEmpty,
                            onCheckedChange = { checked ->
                                vm.updateSettings { it.copy(showSourceIfEmpty = checked) }
                            },
                        )
                        Spacer(Modifier.height(10.dp))
                        // Always shown (1.344): a hidden row made the setting
                        // look missing as soon as the provider was not Gemini.
                        // Where the client does not send the image the row is
                        // dimmed and reads off, and the description says why.
                        val imageCapable = settings.providerOrder.any { Providers.canSendImage(it) }
                        ToggleRow(
                            title = "Send the page image",
                            description = if (imageCapable) {
                                "Gemini sees the page artwork to help tell speakers and balloons apart."
                            } else {
                                "Only Gemini can send the page image; this provider does not support it."
                            },
                            checked = imageCapable && settings.sendPageImage,
                            enabled = imageCapable,
                            onCheckedChange = { checked ->
                                if (imageCapable) vm.updateSettings { it.copy(sendPageImage = checked) }
                            },
                        )
                        if (settings.provider.isNotBlank() &&
                            Providers.kindOf(settings.provider) != Provider.Kind.DEEPL
                        ) {
                            Spacer(Modifier.height(10.dp))
                            FieldLabel("Reasoning")
                            Spacer(Modifier.height(5.dp))
                            DropdownField(
                                value = Reasoning.label(settings.reasoning),
                                options = Reasoning.LEVELS.map { it to Reasoning.label(it) },
                                modifier = Modifier.fillMaxWidth(),
                                onSelect = { level -> vm.updateSettings { it.copy(reasoning = level) } },
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Off sends no reasoning setting and uses the model default. " +
                                    "Some models do not support reasoning and will reject the request. " +
                                    "Applies to the next translation.",
                                style = LemonType.tiny,
                                color = colors.mutedForeground,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Divider()
                        Spacer(Modifier.height(8.dp))
                        FieldLabel("Instructions")
                        Spacer(Modifier.height(6.dp))
                        ToggleRow(
                            title = "Auto-select secondary profile from project name",
                            description = "When a project's name starts with an existing profile's name, " +
                                "use that profile as its secondary instructions profile if the slot is empty. " +
                                "For example, profile **sekai** for project **sekai 44 english**.",
                            checked = settings.autoSecondaryProfile,
                            onCheckedChange = { checked ->
                                vm.updateSettings { it.copy(autoSecondaryProfile = checked) }
                            },
                        )
                        Spacer(Modifier.height(8.dp))
                        // The files live in phone storage, which is worth saying
                        // above the profiles button rather than after the field
                        // (1.244).
                        Text(
                            "One file per profile in **Lemon MTL/Instructions/**; edit any profile in a text editor.",
                            style = LemonType.tiny,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(6.dp))
                        // One editor for both places: the profile button, then a
                        // field that saves itself a second after typing stops and
                        // immediately on the way out.
                        InstructionsEditor(
                            profile = settings.instructionProfile,
                            instructions = settings.instructions,
                            onSave = { text -> vm.updateSettings { it.copy(instructions = text) } },
                            onOpenProfiles = {
                                // A cold start may not have read the folder yet:
                                // an empty list is not an empty folder.
                                vm.refreshInstructionProfiles()
                                showInstructionProfiles = true
                            },
                            pendingImports = settings.instructionImportPending,
                            onRetryImports = vm::retryInstructionImports,
                            onAppear = vm::reloadInstructions,
                        )
                    }
                }

                SettingsTab.TYPESETTING -> {
                    Card {
                        Text("Default text style", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "New text, including text boxes created by detection, starts with this " +
                                "font, colour, border colour and width. Each text box can still change " +
                                "them in **Properties**.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(4.dp))
                        ToggleRow(
                            title = "Apply to new text",
                            checked = settings.forceTextStyle,
                            onCheckedChange = { checked -> vm.updateSettings { it.copy(forceTextStyle = checked) } },
                        )
                        if (settings.forceTextStyle) {
                            Spacer(Modifier.height(6.dp))
                            FieldLabel("Font")
                            Spacer(Modifier.height(3.dp))
                            FontPicker(
                                value = settings.defaultFont,
                                fonts = FontCatalog.ids(),
                                favorites = settings.favoriteFonts,
                                modifier = Modifier.fillMaxWidth(),
                                onSelect = { family ->
                                    vm.updateSettings { it.copy(defaultFont = family) }
                                    vm.ensureFont(family)
                                },
                                onToggleFavorite = vm::toggleFavoriteFont,
                            )
                            Spacer(Modifier.height(10.dp))
                            FieldLabel("Text colour")
                            Spacer(Modifier.height(5.dp))
                            ColorRow(settings.defaultTextColor) { color ->
                                vm.updateSettings { it.copy(defaultTextColor = color) }
                            }
                            Spacer(Modifier.height(10.dp))
                            FieldLabel("Border colour")
                            Spacer(Modifier.height(5.dp))
                            ColorRow(settings.defaultBorderColor) { color ->
                                vm.updateSettings { it.copy(defaultBorderColor = color) }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FieldLabel("Border width")
                                Spacer(Modifier.weight(1f))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    // One point a tap, like the selection bar's
                                    // outline width (1.249).
                                    StepButton(
                                        "<",
                                        Modifier.width(30.dp).height(34.dp),
                                        onRepeat = {
                                            vm.updateSettings {
                                                it.copy(
                                                    defaultBorderWidth =
                                                        (it.defaultBorderWidth - 1f).coerceIn(0f, 32f),
                                                )
                                            }
                                        },
                                    ) {
                                        vm.updateSettings {
                                            it.copy(
                                                defaultBorderWidth = (it.defaultBorderWidth - 1f)
                                                    .coerceIn(0f, 32f),
                                            )
                                        }
                                    }
                                    Box(Modifier.width(84.dp)) {
                                        NumberField(
                                            value = settings.defaultBorderWidth,
                                            min = 0f,
                                            max = 32f,
                                            decimals = 1,
                                            modifier = Modifier.fillMaxWidth(),
                                            onCommit = { width ->
                                                vm.updateSettings { it.copy(defaultBorderWidth = width) }
                                            },
                                        )
                                    }
                                    StepButton(
                                        ">",
                                        Modifier.width(30.dp).height(34.dp),
                                        onRepeat = {
                                            vm.updateSettings {
                                                it.copy(
                                                    defaultBorderWidth =
                                                        (it.defaultBorderWidth + 1f).coerceIn(0f, 32f),
                                                )
                                            }
                                        },
                                    ) {
                                        vm.updateSettings {
                                            it.copy(
                                                defaultBorderWidth = (it.defaultBorderWidth + 1f)
                                                    .coerceIn(0f, 32f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Divider()
                        Spacer(Modifier.height(10.dp))
                        FieldLabel("Minimum font size")
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "New OCR and translated text smaller than this gets a larger frame once, " +
                                "and **Apply minimum font size** does the same for the whole project. " +
                                "Nothing is pinned, so a box can still be reduced afterwards. 0 " +
                                "uses the built-in 9 px minimum.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            DropdownField(
                                value = if (settings.minFontSize <= 0f) "Auto" else settings.minFontSize.toInt().toString(),
                                options = listOf(0f to "Auto") + MIN_FONT_PRESETS.map { it to it.toInt().toString() },
                                modifier = Modifier.weight(1f),
                                onSelect = { size -> vm.updateSettings { it.copy(minFontSize = size) } },
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                // One point a tap and per repeat, the font-size
                                // step (1.307); four made a tap jump and the
                                // hold crawl.
                                StepButton(
                                    "<",
                                    Modifier.width(30.dp).height(34.dp),
                                    onRepeat = {
                                        vm.updateSettings {
                                            it.copy(minFontSize = (it.minFontSize - 1f).coerceIn(0f, 96f))
                                        }
                                    },
                                ) {
                                    vm.updateSettings {
                                        it.copy(minFontSize = (it.minFontSize - 1f).coerceIn(0f, 96f))
                                    }
                                }
                                Box(Modifier.width(84.dp)) {
                                    NumberField(
                                        value = settings.minFontSize,
                                        min = 0f,
                                        max = 96f,
                                        modifier = Modifier.fillMaxWidth(),
                                        onCommit = { size -> vm.updateSettings { it.copy(minFontSize = size) } },
                                    )
                                }
                                StepButton(
                                    ">",
                                    Modifier.width(30.dp).height(34.dp),
                                    onRepeat = {
                                        vm.updateSettings {
                                            it.copy(minFontSize = (it.minFontSize + 1f).coerceIn(0f, 96f))
                                        }
                                    },
                                ) {
                                    vm.updateSettings {
                                        it.copy(minFontSize = (it.minFontSize + 1f).coerceIn(0f, 96f))
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    ApplyDefaultFontCard(
                        settings = settings,
                        projectName = projectName,
                        textCount = textCount,
                        onApplyDefaultFont = vm::applyDefaultFontToProject,
                        onApplyMinSize = vm::applyMinSizeToProject,
                        onApplyDefaultBorder = vm::applyDefaultBorderToProject,
                    )
                    Spacer(Modifier.height(12.dp))
                    AutoFitBubbleCard(
                        settings = settings,
                        projectName = projectName,
                        textCount = textCount,
                        onUpdate = { change -> vm.updateSettings(change) },
                        onApply = vm::applyBubbleFitToProject,
                    )
                    Spacer(Modifier.height(12.dp))
                    // Custom fonts are managed at the bottom; the Hugging Face
                    // library is browsed from the font picker's search.
                    FontsTab(
                        settings = settings,
                        onAddLocal = {
                            fontPicker.launch(arrayOf("font/*", "application/octet-stream", "*/*"))
                        },
                        onRemoveLocal = vm::removeLocalFont,
                        onRemoveLocalMany = vm::removeLocalFonts,
                        onToggleFavorite = vm::toggleFavoriteFont,
                        onSetFavorite = vm::setFavoriteFonts,
                        onSort = { sort -> vm.updateSettings { it.copy(fontSort = sort) } },
                        onArrowStep = { step -> vm.updateSettings { it.copy(arrowStep = step) } },
                        onRotateStep = { step -> vm.updateSettings { it.copy(rotateStep = step) } },
                        onFontSizeStep = { step -> vm.updateSettings { it.copy(fontSizeStep = step) } },
                        onFontSizePivot = { pivot -> vm.updateSettings { it.copy(fontSizePivot = pivot) } },
                        onBorderWidthStep = { step -> vm.updateSettings { it.copy(borderWidthStep = step) } },
                        onSelectingChange = { fontsSelecting = it },
                    )
                }

                SettingsTab.ABOUT -> {
                    Card {
                        Text("Lemon MTL for Android", style = LemonType.heading, color = colors.foreground)
                        Spacer(Modifier.height(4.dp))
                        Text("Manga translation tools.", style = LemonType.small, color = colors.mutedForeground)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "**Lemon MTL** is a fully local manga translator for Android, based on Koharu " +
                                "(koharu.rs), with Koharu project (**.khr**) import and export.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "**On-device:** Detection, bubble detection, OCR and inpainting run on this device.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "**Models:** None are built into the app. The first time a stage runs, Lemon MTL " +
                                "downloads only the model selected for it — about 37 MB for the defaults " +
                                "(10 MB detection, 11 MB bubble detection, 7 MB OCR, 9 MB inpainting). " +
                                "Translation uses the provider chosen in **Settings → Provider**.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Licensed under the Apache License 2.0. Models, runtimes and fonts keep " +
                                "their own licences, and comic fonts are not redistributed with this app; " +
                                "see **THIRD_PARTY_LICENSES.md** in the source tree.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Card {
                        Text("This install", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.height(2.dp))
                        val translatingWith = if (settings.providerOrder.isEmpty()) {
                            "Translator is not selected"
                        } else {
                            settings.providerOrder
                                .joinToString(" \u2192 ") {
                                    Providers.labelOf(it, settings.customEndpoints)
                                }
                        }
                        val free = runCatching { vm.freeSpaceBytes() }.getOrDefault(0L)
                        AboutLine("Version", "$version · build ${BuildConfig.VERSION_CODE} (${BuildConfig.BUILD_TYPE})")
                        AboutLine(
                            "Device",
                            "${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT} · " +
                                "${Build.MANUFACTURER} ${Build.MODEL}",
                        )
                        AboutLine(
                            "Pipeline",
                            "Detection: ${StageModels.detector(settings.detectorModel).name} · " +
                                "Bubble detection: ${StageModels.bubble(settings.bubbleModel).name} · " +
                                "Masking: ${StageModels.masker(settings.maskModel).name} · " +
                                "Inpainting: ${StageModels.inpaint(settings.inpaintModel).name} · " +
                                "OCR: ${StageModels.ocr(settings.ocrModel).name}",
                        )
                        AboutLine(
                            "Translating with",
                            translatingWith,
                        )
                        val storagePath = runCatching { vm.storagePath() }.getOrDefault("")
                        if (storagePath.isNotBlank()) {
                            AboutLine(
                                "Storage",
                                "$storagePath · ${ModelLibrary.sizeLabel(free)} free",
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Card {
                        Text("Updates", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Lemon MTL checks GitHub for a newer release each time it starts. " +
                                "This build is version $version.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlineButton(
                            text = if (update.checking) "Checking…" else "Check for update",
                            enabled = !update.checking,
                        ) { vm.checkForUpdate(manual = true) }
                        update.status?.let {
                            Spacer(Modifier.height(6.dp))
                            Text(it, style = LemonType.tiny, color = colors.mutedForeground)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Card {
                        Text("Processing", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "A fresh install uses the smallest models and one core: it downloads " +
                                "least and starts fastest, but is the least accurate. Bigger models " +
                                "are slower and more accurate; **Threading** sets how much CPU a run may use.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "If results are poor, try a larger detection, OCR or masking model. " +
                                "For more speed, raise **Threading**. Both are in **Settings → Pipeline**.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Try a page or two to see what works for your manga; no single setting " +
                                "suits every chapter.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Android gives background apps less CPU, so a run left in the background " +
                                "can be slower than the same run with Lemon MTL on screen. A floating " +
                                "window or split screen avoids this because the app stays visible.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Swiping Lemon MTL out of Recents does not cancel a run: it keeps going, " +
                                "and the app reopens with that project read-only and a **Stop run** button. " +
                                "Only **Stop** ends it; **Close Lemon MTL** leaves it paused for the next launch.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(10.dp))
                        BackgroundPerformanceRow()
                    }
                    Spacer(Modifier.height(12.dp))
                    Card {
                        Text("Recommended workflow", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Run stages 1-4 (**Detection**, **Masking**, **Inpainting** and **OCR**) on the " +
                                "whole project, or tick several projects and run the same stages from the project " +
                                "list. The run continues in the background while you use the phone as usual; when " +
                                "it finishes, choose one of the three translation methods under **Translation service** " +
                                "below.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Card {
                        Text("Translation service", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.height(4.dp))
                        Text("**Free chatbot via CSV — best quality**", style = LemonType.small, color = colors.foreground)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Export **OCR texts** as **.csv**, give the file to a free chatbot to translate, " +
                                "then import the returned **.csv** back.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("**Provider API key — most convenient**", style = LemonType.small, color = colors.foreground)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Use a free Gemini API key, or set up another provider you have access to in " +
                                "**Settings → Provider**.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("**Local translation — private**", style = LemonType.small, color = colors.foreground)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Run **Translate Server** on this phone or your network and add it as a **Local endpoint** " +
                                "in **Settings → Provider**. Lowest quality, but good privacy.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "After translating, always proofread the result and improve the instruction profile along the way.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(8.dp))
                        val context = LocalContext.current
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlineButton(
                                text = "Download Translate Server",
                                modifier = Modifier.weight(1f),
                                compact = true,
                            ) {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://github.com/finnuen/TranslateServer"),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Card {
                        Text("Gestures", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.height(4.dp))
                        val gestures = listOf(
                            "Double tap a selected text box with the **Select** or **Text** tool" to
                                "edit its text in place",
                            "Tap and hold a text box" to "open its menu: Select/Deselect, Process, Copy, Hide and Delete (500 ms while an inline editor is open, 200 ms otherwise)",
                            "Tap and hold a list row, then slide" to
                                "tick every row between the start and the finger",
                            "Tap and hold **Deselect all** in a **Select…** window" to
                                "hold 500 ms to clear every tick, including ones kept in another group; a tap clears only the rows on this level",
                            "Tap and hold the page bar's eye" to
                                "show the cleanup and mask opacity sliders",
                            "Tap and hold the zoom percentage" to
                                "fit the page on tap; hold 400 ms to lock the zoom ratio across pages, and hold again to unlock",
                            "Hold « or » for one second" to "jump to the first or last page",
                            "Hold ‹ or › for 400 ms" to
                                "mark the current page **Reviewed** and turn to the next or previous page",
                            "Tap and hold a move or rotate key" to
                                "repeat the move or rotation; one undo per hold",
                            "With no text box selected, tap the **broom**" to
                                "enter **Broom mode**: tap a box to delete it, or hold 200 ms to clear its cleanup and mask",
                            "Tap and hold Run's trash" to
                                "delete the selected boxes; after 400 ms also clear their cleanup and mask",
                            "Double tap canvas" to "zoom around the finger",
                            "Drag a selected box or a corner grip" to
                                "move or resize the box; drag the round grip to rotate it",
                            "Pinch with two fingers" to "zoom; drag to pan",
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            gestures.forEach { (gesture, action) ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Text(
                                        "\u2022",
                                        style = LemonType.small,
                                        color = colors.primary,
                                        modifier = Modifier.width(12.dp),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            boldMarked(gesture),
                                            style = LemonType.small,
                                            color = colors.foreground,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Text(
                                            boldMarked(action),
                                            style = LemonType.small,
                                            color = colors.mutedForeground,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Card {
                        Text("Project storage", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Each project is a folder in phone storage: **Lemon MTL/Projects/<project name>**, " +
                                "holding **project.json**, page images, cleanup overlays and masks. These are " +
                                "ordinary files you can copy or back up, and uninstalling the app does not " +
                                "remove them.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Deleting a project moves its folder to **Trash/Projects** (the **Recycle bin**), " +
                                "and archiving moves it to **Archived/**. Downloaded models and fonts sit in " +
                                "**Models** and **Fonts**, exports in **Exports**, and a kept undo history in each " +
                                "project's **history** folder.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        if (!vm.hasStorageAccess()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "File access has not been granted yet, so projects are in the app's private " +
                                    "storage for now. You can grant it from the project list.",
                                style = LemonType.small,
                                color = colors.destructive,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Translation instructions are the files in **Lemon MTL/Instructions/** beside those " +
                                "folders: edit any profile in a text editor and the app reloads it when you return.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Card {
                        Text("Privacy", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Pages and projects never leave the device. Translation sends the extracted " +
                                "text — and the page image only if you turn it on — to the provider you " +
                                "choose. After install, the app fetches the models the pipeline needs " +
                                "(about 37 MB for the defaults) and font previews and files from Hugging " +
                                "Face, and checks GitHub for releases. None of those requests carries an " +
                                "identifier. Exports go to the folder chosen in the export sheet, or " +
                                "**Lemon MTL/Exports**.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Card {
                        Text("Logs", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Every run writes to **Lemon MTL/logs**, one file per launch with the ten " +
                                "newest kept. If a batch stops, the log records which stage failed " +
                                "and why, even after the banner is gone.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(8.dp))
                        LogActions(hasStorageAccess = vm.hasStorageAccess())
                    }
                    Spacer(Modifier.height(12.dp))
                    RunTimingSummaryCard(
                        summaries = settings.runSummaries,
                        onClear = vm::clearRunSummaries,
                    )
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }

    if (showInstructionProfiles) {
        InstructionProfilesDialog(
            profiles = settings.instructionProfiles,
            profilesLoaded = settings.instructionProfilesLoaded,
            active = settings.instructionProfile,
            wordCounts = settings.instructionWords,
            created = settings.instructionCreated,
            sort = settings.instructionSort,
            onSort = { sort -> vm.updateSettings { it.copy(instructionSort = sort) } },
            onSelect = vm::selectInstructionProfile,
            onNone = { vm.selectInstructionProfile("") },
            onRename = vm::renameInstructionProfile,
            onDelete = vm::deleteInstructionProfiles,
            onNew = { name -> vm.newInstructionProfile(name) },
            newProfileName = Untitled.profileName(
                settings.untitledProfileCounter,
                settings.instructionProfiles,
            ),
            pendingImports = settings.instructionImportPending,
            importsDismissed = settings.instructionImportDismissed,
            onRetryImports = vm::retryInstructionImports,
            onDismissImports = vm::dismissInstructionImports,
            trash = settings.instructionTrash,
            trashSort = settings.instructionTrashSort,
            onSortTrash = { sort -> vm.updateSettings { it.copy(instructionTrashSort = sort) } },
            onRefreshTrash = vm::refreshInstructionTrash,
            onRestoreTrash = vm::restoreInstructionProfiles,
            onForgetTrash = vm::forgetInstructionProfiles,
            onEmptyTrash = vm::emptyInstructionTrash,
            onDismiss = { showInstructionProfiles = false },
        )
    }
}

internal enum class SettingsTab(val label: String) {
    APPEARANCE("Theme"),
    PIPELINE("Pipeline"),
    PROVIDERS("Provider"),
    TRANSLATION("Translation"),
    TYPESETTING("Fonts"),
    ABOUT("About"),
}

/** Readable floors offered for auto-fit, in page pixels. */
internal val MIN_FONT_PRESETS = listOf(10f, 12f, 14f, 16f, 18f, 20f, 24f, 28f, 32f)
