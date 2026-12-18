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
    // Opens on Pipeline: the models are what a first run is missing, and the
    // banner that says so sends the user here.
    var tab by remember { mutableStateOf(SettingsTab.PIPELINE) }
    val scope = rememberCoroutineScope()
    val fontPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> if (uris.isNotEmpty()) vm.importLocalFonts(uris) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var showInstructionProfiles by remember { mutableStateOf(false) }
    // The API key is edited in place as ordinary text: it is visible while the
    // field has focus and a short first/last indicator when it does not. It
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
                            tab = item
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
                        if (settings.fallbackProviders.isNotEmpty() || settings.fallbackEnabled) {
                            Spacer(Modifier.height(5.dp))
                            val names = settings.fallbackProviders
                                .map { Providers.labelOf(it, settings.customEndpoints) }
                                .joinToString(", ")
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
                        // The key is a small vault, shaped exactly like the
                        // Base URL field: paste and X sit inside its right edge.
                        // While focused the whole key is visible and editable;
                        // once it loses focus it locks to a first/last indicator,
                        // dimmed and untappable. A new key comes in through the
                        // paste button or a long press; X clears it.
                        var keyFocused by remember(settings.provider) { mutableStateOf(false) }
                        val keyFocus = remember { FocusRequester() }
                        val keyContext = LocalContext.current
                        val keyLocked = !keyFocused && keyDraft.isNotBlank()

                        fun pastedKey(): String? = keyContext
                            .getSystemService(ClipboardManager::class.java)
                            ?.primaryClip
                            ?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)
                            ?.coerceToText(keyContext)
                            ?.toString()
                            ?.cleanCredential()

                        fun pasteKey() {
                            val pasted = pastedKey() ?: return
                            keyDraft = pasted
                            keyFocused = true
                        }

                        CompositionLocalProvider(
                            LocalTextToolbar provides NoCopyToolbar(LocalTextToolbar.current),
                        ) {
                            Box(Modifier.fillMaxWidth()) {
                                LemonTextField(
                                    // A locked field shows the indicator instead of
                                    // the key; making it the field's value keeps the
                                    // same box and trailing buttons as every other
                                    // text field, and the draft itself is untouched.
                                    value = if (keyLocked) keyIndicator(keyDraft) else keyDraft,
                                    onValueChange = { keyDraft = it },
                                    placeholder = keyHint,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        // The new context menu is what Compose
                                        // 1.9 actually shows; LocalTextToolbar
                                        // (NoCopyToolbar) no longer reaches it.
                                        // Filter out Copy and Cut so the key
                                        // cannot leave the field; Paste and
                                        // Select all stay.
                                        .filterTextContextMenuComponents { component ->
                                            component.key !== TextContextMenuKeys.CopyKey &&
                                                component.key !== TextContextMenuKeys.CutKey
                                        },
                                    enabled = !keyLocked,
                                    keyboardOptions = KeyboardOptions(
                                        imeAction = ImeAction.Done,
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            saveKey()
                                            focusManager.clearFocus()
                                        },
                                    ),
                                    focusRequester = keyFocus,
                                    onFocusChanged = { focused ->
                                        keyFocused = focused
                                        if (!focused) saveKey()
                                    },
                                    trailing = {
                                        PasteClearActions(
                                            pasteLabel = "Paste API key",
                                            clearLabel = "Clear API key",
                                            clearEnabled = keyDraft.isNotBlank(),
                                            onPaste = { pasted ->
                                                keyDraft = pasted
                                                keyFocused = true
                                            },
                                            onClear = {
                                                keyDraft = ""
                                                vm.updateSettings { it.copy(geminiKey = "") }
                                            },
                                        )
                                    },
                                )
                                if (keyLocked) {
                                    // A disabled field still runs its own selection
                                    // gestures, and a long press there reached the
                                    // toolbar before it was ready (a crash). This
                                    // transparent strip takes every touch over the
                                    // text area: a tap does nothing, a long press
                                    // pastes. It stops short of the trailing pair so
                                    // paste and X stay tappable.
                                    Box(
                                        Modifier
                                            .matchParentSize()
                                            .padding(end = 72.dp)
                                            .pointerInput(keyLocked) {
                                                detectTapGestures(
                                                    onTap = {},
                                                    onLongPress = { pasteKey() },
                                                )
                                            },
                                    )
                                }
                            }
                        }
                        LaunchedEffect(keyFocused) {
                            if (keyFocused) keyFocus.requestFocus()
                        }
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
                            fallbackIds = settings.fallbackProviders,
                            fallbackEnabled = settings.fallbackEnabled,
                            customEndpoints = settings.customEndpoints,
                            onEdit = { id ->
                                showFallback = false
                                configAdding = false
                                configProvider = id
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
                            primaryId = settings.provider,
                            fallbackIds = settings.fallbackProviders,
                            customEndpoints = settings.customEndpoints,
                            favoriteProviders = settings.favoriteProviders,
                            baseUrlOf = vm::providerBaseUrl,
                            onPick = { id ->
                                showAddProvider = false
                                configAdding = true
                                configProvider = id
                            },
                            onDismiss = {
                                showAddProvider = false
                                showFallback = true
                            },
                        )
                    }

                    configProvider?.let { id ->
                        val setup = remember(id) { vm.providerSetup(id) }
                        val label = Providers.labelOf(id, settings.customEndpoints)
                        val local = settings.customEndpoints.firstOrNull { it.id == id }?.local == true
                        ProviderConfigDialog(
                            providerId = id,
                            providerLabel = label,
                            setup = setup,
                            local = local,
                            onFetchModels = { key, baseUrl ->
                                vm.fetchProviderModels(id, key, baseUrl)
                            },
                            onSave = { key, model, baseUrl, models ->
                                vm.saveProviderConfiguration(id, key, model, baseUrl, models)
                                if (configAdding) vm.addFallbackProvider(id)
                                configProvider = null
                                showFallback = true
                            },
                            onDismiss = {
                                configProvider = null
                                if (configAdding) {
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
                        Spacer(Modifier.height(5.dp))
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
                        onSelectingChange = { fontsSelecting = it },
                    )
                }

                SettingsTab.ABOUT -> {
                    Card {
                        Text("Lemon MTL for Android", style = LemonType.heading, color = colors.foreground)
                        Spacer(Modifier.height(4.dp))
                        Text("Manga translation tools. Version $version.", style = LemonType.small, color = colors.mutedForeground)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Detection, bubble detection, OCR and inpainting run on this device. " +
                                "**Lemon MTL** does not include model files: the first time a stage " +
                                "runs, it downloads only the model you selected for that stage from " +
                                "Hugging Face. The missing-model count covers just those selected " +
                                "files. The defaults total about 37 MB: 10 MB for detection, 11 MB " +
                                "for bubble detection, 7 MB for OCR and 9 MB for inpainting. " +
                                "Translation uses the provider chosen in **Settings → Provider**.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Lemon MTL is a fork of Koharu (koharu.rs): its layout model is the " +
                                "high-quality option under **Detection**, and exported **.khr** files open " +
                                "in Koharu desktop.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Licensed under the Apache License 2.0. Models, runtimes and fonts keep " +
                                "their own licences, and comic fonts are not redistributed in this app; " +
                                "see **THIRD_PARTY_LICENSES.md** in the source tree.",
                            style = LemonType.tiny,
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
                        Text("Translation service", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "API keys come from the provider chosen in **Settings → Provider**. Gemini " +
                                "offers a free key at Google AI Studio (aistudio.google.com); " +
                                "**gemini-3.1-flash-lite** and **gemini-3.5-flash-lite** both work well for manga.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "You can also run a local translator using **finnuen/TranslateServer**. " +
                                "Start a model there, then add its address (http://127.0.0.1:8080/v1 " +
                                "on the same phone) as a **Local endpoint** in **Settings → Provider** " +
                                "and leave the API key empty.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(8.dp))
                        val context = LocalContext.current
                        OutlineButton(text = "Download Translate Server") {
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
                    Spacer(Modifier.height(12.dp))
                    Card {
                        Text("Recommended workflow", style = LemonType.label, color = colors.foreground)
                        Spacer(Modifier.height(6.dp))
                        Text("A · On-device, then translate", style = LemonType.small, color = colors.foreground)
                        Text(
                            "Select **Detection**, **OCR** and **Inpainting**, then press **Run selected stages**. " +
                                "The job keeps going in the background while you use the phone. When it " +
                                "finishes, translate each page with your chosen provider and check the result.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("B · Hand translation to a chatbot", style = LemonType.small, color = colors.foreground)
                        Text(
                            "Do step A, then export **OCR texts** as **.csv**, give the file to any chatbot to " +
                                "translate, import the translated **.csv**, and check the result.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                        )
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

private enum class SettingsTab(val label: String) {
    APPEARANCE("Theme"),
    PIPELINE("Pipeline"),
    PROVIDERS("Provider"),
    TRANSLATION("Translation"),
    TYPESETTING("Fonts"),
    ABOUT("About"),
}

/**
 * What the API key field shows when it does not have focus: a few characters
 * from each end, never the whole key. A short value is all bullets, because
 * showing both ends of it would be showing it.
 */
private fun keyIndicator(key: String): String {
    val clean = key.cleanCredential()
    if (clean.length <= 10) return "•".repeat(clean.length.coerceAtMost(10))
    return clean.take(4) + "…" + clean.takeLast(4)
}

/**
 * Paste and clear inside a field's right edge, the arrangement the editor's
 * source and translation fields use for paste and copy. Both the API key and
 * the base URL carry it; the key cannot be copied out, so the second action is
 * Clear rather than Copy.
 *
 * The clipboard is sanitised with [cleanCredential] before it is applied: a key
 * or URL pasted with a line break is rejected by the HTTP client as an invalid
 * header, and the field would then look filled but never work.
 */
@Composable
internal fun PasteClearActions(
    pasteLabel: String,
    clearLabel: String,
    clearEnabled: Boolean = true,
    onPaste: (String) -> Unit,
    onClear: () -> Unit,
) {
    val colors = LocalLemon.current
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        GhostIconButton(Icons.Filled.ContentPaste, pasteLabel, size = 30) {
            val pasted = context.getSystemService(ClipboardManager::class.java)
                ?.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(context)
                ?.toString()
                ?.cleanCredential()
            if (!pasted.isNullOrEmpty()) onPaste(pasted)
        }
        Box(
            Modifier
                .width(1.dp)
                .height(16.dp)
                .background(colors.border),
        )
        GhostIconButton(Icons.Filled.Close, clearLabel, size = 30, enabled = clearEnabled) {
            onClear()
        }
    }
}

/**
 * The platform selection menu with Copy and Cut removed. The API key field can
 * be pasted into and typed, but its contents cannot be copied out, even while
 * it is focused; Select all and Paste stay because they do not reveal the key.
 * The field's own paste button is the explicit route when the menu is awkward.
 */
private class NoCopyToolbar(private val delegate: TextToolbar) : TextToolbar {
    override val status: TextToolbarStatus get() = delegate.status

    override fun showMenu(
        rect: Rect,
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

/**
 * The two actions under About → Logs. Android has no folder intent that every
 * device answers, so a folder no file manager opens says so in place rather
 * than doing nothing. Before file access is granted the logs are in the app's
 * private storage, which no file manager can browse, so the folder button is
 * left out and the card says why.
 */
@Composable
private fun LogActions(hasStorageAccess: Boolean) {
    val colors = LocalLemon.current
    val context = LocalContext.current
    var notice by remember { mutableStateOf<String?>(null) }
    val logFolder = remember { LogFiles.folder() }
    val browsable = remember { LogFiles.browsableFolder() }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlineButton(text = "Open current log", compact = true) {
            notice = if (LogFiles.openCurrent(context)) null else "No text viewer could open the log."
        }
        if (browsable != null) {
            OutlineButton(text = "Open log folder", compact = true) {
                notice = if (LogFiles.openFolder(context)) null else "No file manager could open the folder."
            }
        }
    }
    val note = when {
        browsable != null -> null
        logFolder == null -> "The log folder is not available for this launch."
        hasStorageAccess ->
            "This launch is still logging to the app's private folder; the public folder starts " +
                "with the next launch."
        else ->
            "Logs stay in the app's private storage until file access is granted, so no file " +
                "manager can open the folder."
    }
    note?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, style = LemonType.tiny, color = colors.mutedForeground)
    }
    notice?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, style = LemonType.tiny, color = colors.destructive)
    }
}

/**
 * The battery-optimisation switch, in the Processing card.
 *
 * A foreground service is not a blank cheque: Doze and an OEM freezer can still
 * park its threads or stop its network. The allow-list is the only switch a
 * user can give, so its state is read again whenever the screen resumes from
 * the system dialog.
 */
@Composable
private fun BackgroundPerformanceRow() {
    val colors = LocalLemon.current
    val context = LocalContext.current
    var unrestricted by remember { mutableStateOf(BackgroundPerformance.isUnrestricted(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                unrestricted = BackgroundPerformance.isUnrestricted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (unrestricted) {
        Text(
            "Unrestricted background use is allowed: Android will not stop this app's " +
                "network or pause its threads while a run continues with the screen off.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
    } else {
        Text(
            "Android may slow or stop a background run when the screen is off. Allow " +
                "unrestricted background use so a chapter keeps going after you leave the app.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(8.dp))
        OutlineButton(text = "Allow background use") {
            BackgroundPerformance.requestUnrestricted(context)
        }
    }
}

/**
 * About → Run timing summary: one collapsible row per finished run, newest first.
 * Closed by default so twenty runs do not turn the About tab into a wall of
 * timings.
 */
@Composable
private fun RunTimingSummaryCard(summaries: List<RunSummary>, onClear: () -> Unit) {
    val colors = LocalLemon.current
    val stamp = remember {
        java.text.SimpleDateFormat("dd-MM-yyyy, HH:mm", java.util.Locale.getDefault())
    }
    Card {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Run timing summary",
                style = LemonType.label,
                color = colors.foreground,
                modifier = Modifier.weight(1f),
            )
            OutlineButton(
                text = "Clear",
                compact = true,
                enabled = summaries.isNotEmpty(),
                onClick = onClear,
            )
        }
        Spacer(Modifier.height(4.dp))
        if (summaries.isEmpty()) {
            Text(
                "No finished runs yet. A completed run records its stage times here.",
                style = LemonType.small,
                color = colors.mutedForeground,
            )
            return@Card
        }
        Text(
            "Tap a run to see its project, text box count and stage times.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(6.dp))
        summaries.forEachIndexed { index, summary ->
            var expanded by remember(summary.at, summary.durationMs) {
                mutableStateOf(false)
            }
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { expanded = !expanded }
                        .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (expanded) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = if (expanded) "Collapse run" else "Expand run",
                        tint = colors.mutedForeground,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "run ${stamp.format(java.util.Date(summary.at))}",
                        style = LemonType.small,
                        color = colors.foreground,
                    )
                }
                if (expanded) {
                    Column(Modifier.padding(start = 22.dp, bottom = 8.dp)) {
                        val lines = buildList {
                            add("Finished in ${formatDuration(summary.durationMs, comma = true)}")
                            addAll(summary.projects)
                            add(pluralize(summary.textBoxes, "text box", "text boxes"))
                            add("detector: ${summary.detectorCount}, ${formatHms(summary.detectorMs)}")
                            add("bubble: ${summary.bubbleCount}, ${formatHms(summary.bubbleMs)}")
                            add("masking: ${summary.maskingCount}, ${formatHms(summary.maskingMs)}")
                            add("inpaint: ${summary.inpaintCount}, ${formatHms(summary.inpaintMs)}")
                            add("OCR: ${summary.ocrCount}, ${formatHms(summary.ocrMs)}")
                            add("translator: ${summary.translatorCount}, ${formatHms(summary.translatorMs)}")
                        }
                        lines.forEach { line ->
                            Text(
                                literalText(line),
                                style = LemonType.tiny,
                                color = if (line.startsWith("Finished")) {
                                    colors.foreground
                                } else {
                                    colors.mutedForeground
                                },
                            )
                        }
                    }
                }
                if (index != summaries.lastIndex) Divider()
            }
        }
    }
}

/**
 * One label/value line in the About tab: the label in the muted colour and the
 * value allowed to wrap, so a long pipeline list or path reads in place.
 */
@Composable
private fun AboutLine(label: String, value: String) {
    val colors = LocalLemon.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            style = LemonType.small,
            color = colors.mutedForeground,
            modifier = Modifier.width(108.dp),
        )
        Text(
            literalText(value),
            style = LemonType.small,
            color = colors.foreground,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Readable floors offered for auto-fit, in page pixels. */
private val MIN_FONT_PRESETS = listOf(10f, 12f, 14f, 16f, 18f, 20f, 24f, 28f, 32f)


@Composable
internal fun Card(content: @Composable () -> Unit) {
    val colors = LocalLemon.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.panel)
            .border(1.dp, colors.border.copy(alpha = 0.8f), RoundedCornerShape(14.dp))
            .padding(14.dp),
    ) {
        content()
    }
}

@Composable
private fun AppearanceSection(settings: SettingsState, update: ((SettingsState) -> SettingsState) -> Unit) {
    val colors = LocalLemon.current
    val context = LocalContext.current
    Card {
        FieldLabel("Theme")
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("light" to "Light", "dark" to "Dark", "system" to "System").forEach { (value, label) ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (settings.theme == value) colors.primary else colors.muted)
                        .clickable { update { it.copy(theme = value) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = LemonType.small,
                        color = if (settings.theme == value) colors.primaryForeground else colors.foreground,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Divider()
        Spacer(Modifier.height(10.dp))
        FieldLabel("Palette")
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LemonThemes.labels.forEach { (id, label) ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (settings.palette == id) colors.primary else colors.muted)
                        .clickable { update { it.copy(palette = id) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = LemonType.tiny,
                        color = if (settings.palette == id) colors.primaryForeground else colors.foreground,
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Card {
        FieldLabel("Completion sound")
        Spacer(Modifier.height(2.dp))
        Text(
            "Plays when a run, a single-page inpaint or an export finishes. " +
                "Finishes of 5 seconds or less stay quiet while the app is open; " +
                "background finishes and failures always play it. Imports stay silent.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(8.dp))
        val sounds = remember { CompletionSound.choices(context) }
        DropdownField(
            value = sounds.firstOrNull { it.first == settings.notificationSound }?.second
                ?: "Default notification",
            options = sounds.map { it.second to it.second },
            modifier = Modifier.fillMaxWidth(),
            onSelect = { label ->
                val uri = sounds.firstOrNull { it.second == label }?.first ?: "default"
                update { it.copy(notificationSound = uri) }
                CompletionSound.play(context, uri, settings.notificationVolume)
            },
        )
        Spacer(Modifier.height(10.dp))
        FieldLabel("Volume")
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                0f to "Mute", 0.25f to "25%", 0.5f to "50%", 0.75f to "75%", 1f to "100%",
            ).forEach { (level, label) ->
                val selected = kotlin.math.abs(settings.notificationVolume - level) < 0.02f
                Box(
                    Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) colors.primary else colors.muted)
                        .clickable { update { it.copy(notificationVolume = level) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = LemonType.tiny,
                        color = if (selected) colors.primaryForeground else colors.foreground,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlineButton("Preview") {
            CompletionSound.play(context, settings.notificationSound, settings.notificationVolume)
        }
    }
}

@Composable
private fun PipelineSection(
    settings: SettingsState,
    update: ((SettingsState) -> SettingsState) -> Unit,
    missingModels: Int,
    missingModelBytes: Long,
    missingAllModels: Int,
    missingAllBytes: Long,
    modelDownload: Float?,
    modelDownloadLabel: String,
    onDownloadModels: () -> Unit,
    onDownloadAllModels: () -> Unit,
    onCancelModelDownload: () -> Unit,
    onDeleteModel: (ModelChoice) -> Unit,
    onClearHistory: () -> Unit,
) {
    val colors = LocalLemon.current
    var confirmClearHistory by remember { mutableStateOf(false) }
    val modelRevision by ModelLibrary.revision.collectAsState()
    val downloadedModelBytes = remember(modelRevision) { ModelLibrary.downloadedBytes() }
    Card {
        ToggleRow(
            title = "Keep undo history",
            description = "Undo and redo still work after you close and reopen Lemon MTL. Up to " +
                "20 steps per project are kept in its folder; this can add a few megabytes to a " +
                "project, and some file managers may list those undo files.",
            checked = settings.persistHistory,
            onCheckedChange = { checked -> update { it.copy(persistHistory = checked) } },
        )
        Spacer(Modifier.height(4.dp))
        OutlineButton(
            text = "Clear all undo history files",
            modifier = Modifier.fillMaxWidth(),
            onClick = { confirmClearHistory = true },
        )
        if (confirmClearHistory) {
            AlertDialog(
                onDismissRequest = { confirmClearHistory = false },
                title = { Text("Clear all undo history files?", style = LemonType.heading) },
                text = {
                    Text(
                        "Saved undo history is deleted for every project, including archived and " +
                            "trashed ones, and the open project's undo stack is cleared. " +
                            "New edits start a fresh history while **Keep undo history** is on.",
                        style = LemonType.body,
                        color = colors.foreground,
                    )
                },
                dismissButton = {
                    TextButton(onClick = {
                        confirmClearHistory = false
                        onClearHistory()
                    }) { Text("Clear", color = colors.destructive) }
                },
                confirmButton = {
                    TextButton(onClick = { confirmClearHistory = false }) { Text("Cancel") }
                },
                containerColor = colors.popover,
            )
        }
        Spacer(Modifier.height(4.dp))

        Divider()
        Spacer(Modifier.height(10.dp))
        Text("Threading", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        Text(
            "How much CPU processing may use. More is faster; fewer run cooler and " +
                "leave the rest of the phone alone. Takes effect on the next run.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(8.dp))
        DropdownField(
            value = Threading.label(settings.threadMode),
            options = ThreadMode.values().map { it to Threading.label(it) },
            modifier = Modifier.fillMaxWidth(),
            onSelect = { mode -> update { it.copy(threadMode = mode) } },
        )

        Divider()
        Spacer(Modifier.height(10.dp))
        ToggleRow(
            title = "Keep screen on while processing",
            description = "Turn this on for long jobs, such as a bulk project run or a chapter " +
                "with many pages. The display stays awake only while a run or export is working, " +
                "then sleeps as usual.",
            checked = settings.keepScreenOn,
            onCheckedChange = { checked -> update { it.copy(keepScreenOn = checked) } },
        )

        Divider()
        Spacer(Modifier.height(10.dp))
        ToggleRow(
            title = "Skip failed pages",
            description = "If a stage fails on a page, mark that page as failed and continue with " +
                "the next one. The page stays unfinished, so resuming or a later run retries it; " +
                "turn this off to stop the whole run at the first failure.",
            checked = settings.skipFailedPages,
            onCheckedChange = { checked -> update { it.copy(skipFailedPages = checked) } },
        )

        Divider()
        Spacer(Modifier.height(10.dp))
        Text("Models", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        Text(
            "The models each pipeline stage uses. A model downloads the first time a stage needs it; " +
                "the project list shows how much is still missing.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "As a rule, a bigger model is slower and more accurate. On a slow phone, choose a " +
                "smaller model for the next chapter instead.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(10.dp))
        Text("Detection", style = LemonType.small, color = colors.foreground)
        Spacer(Modifier.height(4.dp))
        val detector = StageModels.detector(settings.detectorModel)
        StageModelPicker(
            choice = detector,
            choices = StageModels.DETECTORS,
            modifier = Modifier.fillMaxWidth(),
            onSelect = { picked -> update { it.copy(detectorModel = picked.id) } },
            onDelete = onDeleteModel,
        )
        Spacer(Modifier.height(4.dp))
        ModelNote(detector)
        Spacer(Modifier.height(10.dp))
        // The layout model's thresholds. AnimeText carries its own inside each
        // model size, so the whole block is hidden for a detector without them.
        val tuned = detector.kind == ModelKind.LAYOUT
        if (tuned) {
            Text("Detection thresholds", style = LemonType.small, color = colors.foreground)
            Spacer(Modifier.height(2.dp))
            Text(
                "Lower values detect more regions; higher values are stricter.",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
            Spacer(Modifier.height(4.dp))
            ThresholdRow("Text", settings.textThreshold) {
                update { s -> s.copy(textThreshold = it) }
            }
            ThresholdRow("Bubble", settings.bubbleThreshold) {
                update { s -> s.copy(bubbleThreshold = it) }
            }
            ThresholdRow("Panel", settings.panelThreshold) {
                update { s -> s.copy(panelThreshold = it) }
            }
            Spacer(Modifier.height(6.dp))
            OutlineButton("Reset to default") {
                update {
                    it.copy(
                        textThreshold = 0.25f,
                        bubbleThreshold = 0.5f,
                        panelThreshold = 0.4f,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        // A detector's own post-filter, so it sits with detection rather than
        // with the masking stage below.
        ToggleRow(
            title = "Remove combined text boxes",
            checked = settings.removeCombinedBoxes,
            onCheckedChange = { checked -> update { it.copy(removeCombinedBoxes = checked) } },
        )
        Text(
            "Sometimes the detector draws one box around two neighbouring lines as well as the " +
                "two separate boxes. This removes the combined box and keeps the two, so each line " +
                "gets its own translation.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
        CombinedBoxCoverageRow(
            value = settings.combinedBoxCoverage,
            enabled = settings.removeCombinedBoxes,
            onChange = { coverage -> update { it.copy(combinedBoxCoverage = coverage) } },
        )
        Spacer(Modifier.height(10.dp))
        Text("Bubble detection", style = LemonType.small, color = colors.foreground)
        Spacer(Modifier.height(4.dp))
        val bubble = StageModels.bubble(settings.bubbleModel)
        StageModelPicker(
            choice = bubble,
            choices = StageModels.BUBBLE_DETECTORS,
            modifier = Modifier.fillMaxWidth(),
            onSelect = { picked -> update { it.copy(bubbleModel = picked.id) } },
            onDelete = onDeleteModel,
        )
        Spacer(Modifier.height(4.dp))
        ModelNote(bubble)
        Spacer(Modifier.height(2.dp))
        Text(
            "Runs after detection, only while **Auto-fit to bubble** is on in **Settings → Fonts**. " +
                "It finds the balloons; the slider then sizes each dialogue text box to its balloon " +
                "during Detection.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(10.dp))
        Text("Masking", style = LemonType.small, color = colors.foreground)
        Spacer(Modifier.height(4.dp))
        val masker = StageModels.masker(settings.maskModel)
        StageModelPicker(
            choice = masker,
            choices = StageModels.MASKERS,
            modifier = Modifier.fillMaxWidth(),
            onSelect = { picked -> update { it.copy(maskModel = picked.id) } },
            onDelete = onDeleteModel,
        )
        Spacer(Modifier.height(4.dp))
        ModelNote(masker)
        Spacer(Modifier.height(4.dp))
        MaskDilationRow(settings.maskDilation) { px ->
            update { it.copy(maskDilation = px) }
        }
        Spacer(Modifier.height(10.dp))
        Text("Inpainting", style = LemonType.small, color = colors.foreground)
        Spacer(Modifier.height(4.dp))
        val inpainter = StageModels.inpaint(settings.inpaintModel)
        StageModelPicker(
            choice = inpainter,
            choices = StageModels.INPAINTERS,
            modifier = Modifier.fillMaxWidth(),
            onSelect = { picked -> update { it.copy(inpaintModel = picked.id) } },
            onDelete = onDeleteModel,
        )
        Spacer(Modifier.height(4.dp))
        ModelNote(inpainter)
        Spacer(Modifier.height(10.dp))
        Text("OCR", style = LemonType.small, color = colors.foreground)
        Spacer(Modifier.height(4.dp))
        val reader = StageModels.ocr(settings.ocrModel)
        StageModelPicker(
            choice = reader,
            choices = StageModels.OCRS,
            modifier = Modifier.fillMaxWidth(),
            onSelect = { picked -> update { it.copy(ocrModel = picked.id) } },
            onDelete = onDeleteModel,
        )
        Spacer(Modifier.height(4.dp))
        ModelNote(reader)
        Spacer(Modifier.height(12.dp))
        Divider()
        Spacer(Modifier.height(10.dp))
        // The banner on the project list sends the user here, so the download
        // has to be here: it fetches exactly the selected models' files, and a
        // run would otherwise start the same transfer on its own.
        Text("Downloads", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        if (modelDownload != null) {
            Text(
                "Downloading ${modelDownloadLabel.ifBlank { "models" }} · " +
                    "${(modelDownload * 100).toInt()}%",
                style = LemonType.small,
                color = colors.mutedForeground,
            )
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { modelDownload.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = colors.primary,
                trackColor = colors.muted,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Cancel",
                style = LemonType.small,
                color = colors.accentForeground,
                modifier = Modifier.clickable { onCancelModelDownload() }.padding(vertical = 4.dp),
            )
        } else {
            if (missingModels > 0) {
                Text(
                    if (missingModels == 1) {
                        "1 file is not downloaded yet — a run will fetch it too."
                    } else {
                        "$missingModels files are not downloaded yet — a run will fetch them too."
                    },
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
                Spacer(Modifier.height(8.dp))
            }
            // Two buttons in one row: what the selected models need, and
            // the rest of the catalogue. The buttons stay when there is
            // nothing to fetch, dimmed, so the state is readable rather
            // than a control that vanished.
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlineButton(
                    text = if (missingModels > 0) {
                        "Download · " + ModelLibrary.sizeLabel(missingModelBytes)
                    } else {
                        "Selected model is downloaded"
                    },
                    modifier = Modifier.weight(1f),
                    enabled = missingModels > 0,
                    compact = true,
                    onClick = onDownloadModels,
                )
                OutlineButton(
                    text = if (missingAllModels > 0) {
                        "Download all models · " + ModelLibrary.sizeLabel(missingAllBytes)
                    } else {
                        "All models are downloaded"
                    },
                    modifier = Modifier.weight(1f),
                    enabled = missingAllModels > 0,
                    compact = true,
                    onClick = onDownloadAllModels,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "**Download all models** fetches every detection, bubble, masking, OCR and " +
                    "inpainting model in the catalogue.",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Total downloaded model: ${ModelLibrary.sizeLabel(downloadedModelBytes)}",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
            // Breathing room before the rule that starts Exports: the caption
            // otherwise sat on the divider (1.266).
            Spacer(Modifier.height(10.dp))
        }

        Divider()
        Spacer(Modifier.height(10.dp))
        Text("Exports", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        val digits = settings.exportNameDigits.coerceIn(MIN_EXPORT_DIGITS, MAX_EXPORT_DIGITS)
        val numbered = digits > 0
        // The examples follow the width in use. At zero digits there is no
        // number, and the page name is the only name left.
        val example1 = "1".padStart(digits, '0')
        val example2 = "2".padStart(digits, '0')
        val later = "10".padStart(digits, '0')
        val setDigits: (Int) -> Unit = { next ->
            update {
                val width = next.coerceIn(MIN_EXPORT_DIGITS, MAX_EXPORT_DIGITS)
                it.copy(
                    exportNameDigits = width,
                    // Without a page number the page name is the only name left,
                    // so the option that removes it has nothing to remove.
                    removeOriginalName = if (width == 0) false else it.removeOriginalName,
                )
            }
        }
        ToggleRow(
            title = "Export archive as ZIP",
            description = "Write a **Comic archive** as **.zip** instead of **.cbz**. The pages and " +
                "their order are unchanged; use this when other software only opens **.zip** files.",
            checked = settings.exportArchiveAsZip,
            onCheckedChange = { checked -> update { it.copy(exportArchiveAsZip = checked) } },
        )
        ToggleRow(
            title = "Remove original name",
            description = if (numbered) {
                "Name exported images and archive entries by page order " +
                    "(**${literalText(example1)}**, **${literalText(example2)}**) instead of **${literalText(example1)}_<original name>**."
            } else {
                "Requires at least one page number digit; at zero digits the page name is the only name left."
            },
            checked = settings.removeOriginalName,
            enabled = numbered,
            onCheckedChange = { checked -> update { it.copy(removeOriginalName = checked) } },
        )
        Spacer(Modifier.height(2.dp))
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Page number digits", style = LemonType.small, color = colors.foreground)
                Text(
                    if (numbered) {
                        "Zero-padded, so **${literalText(example1)}** sorts before **${literalText(later)}**. At 0 there is no number, " +
                            "and the file uses the page's original name."
                    } else {
                        "At 0 there is no number, and the exported file uses the page's " +
                            "original name."
                    },
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                )
            }
            // Steps one at a time like the Properties border width. Zero is a
            // real value: no number, the page name alone.
            Row(
                Modifier.width(148.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepButton("<", Modifier.width(30.dp).height(34.dp)) {
                    setDigits(digits - 1)
                }
                NumberField(
                    value = digits.toFloat(),
                    min = MIN_EXPORT_DIGITS.toFloat(),
                    max = MAX_EXPORT_DIGITS.toFloat(),
                    decimals = 0,
                    modifier = Modifier.weight(1f),
                    onCommit = { value -> setDigits(value.toInt()) },
                )
                StepButton(">", Modifier.width(30.dp).height(34.dp)) {
                    setDigits(digits + 1)
                }
            }
        }
    }
}

/** What the selected model is good at, and the licence its weights carry. */
@Composable
private fun ModelNote(choice: ModelChoice) {
    val colors = LocalLemon.current
    Text(choice.note, style = LemonType.tiny, color = colors.mutedForeground)
    if (choice.licence.isNotBlank()) {
        Spacer(Modifier.height(2.dp))
        Text(
            "Source: ${choice.licence}",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
    }
}

@Composable
private fun MaskDilationRow(value: Int, onChange: (Int) -> Unit) {
    val colors = LocalLemon.current
    // The thumb follows the finger; the setting is written when it lifts, like
    // the thresholds above.
    var draft by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Mask dilation", style = LemonType.small, color = colors.foreground)
            Spacer(Modifier.weight(1f))
            Text(
                if (draft <= 0f) "off" else "${draft.toInt()} px",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
        }
        androidx.compose.material3.Slider(
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = { onChange(draft.toInt()) },
            valueRange = 0f..12f,
            // One mask cell is two page pixels, so the steps are two pixels.
            steps = 5,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Expands every mask by this many page pixels on all sides. At 0 the mask stays tight " +
                "to the lettering; larger values may reach balloon outlines and panel rules.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
    }
}

/**
 * How much of a combined box the smaller pieces must fill before the combined
 * box is removed. Dimmed while the toggle above is off, like the model
 * thresholds, so the control never disappears.
 */
@Composable
private fun CombinedBoxCoverageRow(
    value: Float,
    enabled: Boolean,
    onChange: (Float) -> Unit,
) {
    val colors = LocalLemon.current
    // The thumb follows the finger; the setting is written when it lifts, like
    // the other thresholds.
    var draft by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Coverage needed",
                style = LemonType.small,
                color = if (enabled) colors.foreground else colors.mutedForeground,
            )
            Spacer(Modifier.weight(1f))
            Text(
                "${(draft * 100f).roundToInt()}%",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
        }
        androidx.compose.material3.Slider(
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = { onChange(draft) },
            valueRange = MIN_UNION_COVERAGE..MAX_UNION_COVERAGE,
            // 5-point steps from 50% to 95%, including the 75% default.
            steps = 8,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "How much of a combined box the smaller boxes together must fill for it to be " +
                "removed. Lower values remove more borderline boxes; 75% is the default.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
    }
}

@Composable
private fun ThresholdRow(
    label: String,
    value: Float,
    enabled: Boolean = true,
    onChange: (Float) -> Unit,
) {
    val colors = LocalLemon.current
    // The thumb follows the finger, but the setting is written when it lifts:
    // a touch that slides off the slider leaves the threshold alone.
    var draft by remember(value) { mutableFloatStateOf(value) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        // Dimmed, not hidden: a hidden knob reads as a removed feature, and
        // the detector can be switched back in two taps.
        Text(
            label,
            style = LemonType.small,
            color = if (enabled) colors.foreground else colors.mutedForeground,
            modifier = Modifier.width(64.dp),
        )
        androidx.compose.material3.Slider(
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = { onChange(draft) },
            valueRange = 0.05f..0.95f,
            enabled = enabled,
            modifier = Modifier.weight(1f),
        )
        Text(
            String.format(java.util.Locale.US, "%.2f", draft),
            style = LemonType.tiny,
            color = colors.mutedForeground,
            modifier = Modifier.width(38.dp),
        )
    }
}

/**
 * The bubble box sizing: the switch, the percentage and the project action.
 *
 * The slider is applied right after the bubble detector during Detection; the
 * project action re-fits existing boxes without re-running Detection. It lives
 * in Fonts, next to the minimum size, because both decide how large a
 * translation is drawn. The balloon model itself is chosen in Pipeline →
 * Bubble detection; this card only says what to do with the balloons.
 */
@Composable
private fun AutoFitBubbleCard(
    settings: SettingsState,
    projectName: String?,
    textCount: Int,
    onUpdate: ((SettingsState) -> SettingsState) -> Unit,
    onApply: () -> Unit,
) {
    val colors = LocalLemon.current
    // The thumb follows the finger and the setting is written on release; a
    // touch that slides off leaves the percentage alone.
    var draft by remember(settings.bubbleFitPercent) { mutableFloatStateOf(settings.bubbleFitPercent) }
    var confirming by remember { mutableStateOf(false) }
    Card {
        Text("Auto-fit to bubble", style = LemonType.label, color = colors.foreground)
        Spacer(Modifier.height(2.dp))
        Text(
            "During Detection, the bubble detector sizes each text box inside a balloon to the " +
                "percentage below and saves that bubble frame hidden, so translated text auto-fits " +
                "inside it. A box trims to its text when it leaves focus; the hidden frame stays for " +
                "**Apply to this project**. The tight detector box stays hidden for masking, " +
                "inpainting and OCR. This does not fit every balloon perfectly — a curved outline, " +
                "a long word or two merged balloons can still leave gaps — but it works for most.",
            style = LemonType.small,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(6.dp))
        ToggleRow(
            title = "Auto-fit to bubble",
            description = "After the bubble detector runs in Detection, size each lone dialogue " +
                "box to the percentage below. A box trims to its text when it leaves focus; " +
                "**Apply to this project** re-fits the open project from the saved bubble frame " +
                "to the current size and trims each box back to its text.",
            checked = settings.autoFitToBubble,
            onCheckedChange = { checked -> onUpdate { it.copy(autoFitToBubble = checked) } },
        )
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Text box size",
                style = LemonType.small,
                color = if (settings.autoFitToBubble) colors.foreground else colors.mutedForeground,
                modifier = Modifier.width(104.dp),
            )
            androidx.compose.material3.Slider(
                value = draft,
                onValueChange = { draft = it },
                onValueChangeFinished = {
                    onUpdate { state -> state.copy(bubbleFitPercent = draft) }
                },
                valueRange = BubbleFit.MIN_PERCENT..BubbleFit.MAX_PERCENT,
                enabled = settings.autoFitToBubble,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${draft.toInt()}%",
                style = LemonType.small,
                color = colors.mutedForeground,
                textAlign = TextAlign.End,
                modifier = Modifier.width(44.dp),
            )
        }
        Text(
            "100% is the balloon's inner frame, 50% is half of that, and 150% reaches past the " +
                "outline. Text stays at least **Minimum font size** when that is larger than the fit, " +
                "and **Auto** leaves the fit unchanged. The hidden detector box is what masking, " +
                "inpainting and OCR use.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(8.dp))
        OutlineButton(
            text = "Apply to this project",
            enabled = settings.autoFitToBubble && projectName != null && textCount > 0,
            onClick = { confirming = true },
        )
        Spacer(Modifier.height(2.dp))
        Text(
            when {
                !settings.autoFitToBubble ->
                    "Turn on **Auto-fit to bubble** to change the percentage and apply it to a project."
                projectName == null ->
                    "Open a project to apply the fit to every balloon in it."
                else ->
                    "Re-sizes every text box inside a balloon in **${literalText(projectName)}** from its " +
                        "saved hidden bubble frame to the current percentage, then trims each box back to " +
                        "its text without re-running Detection; this is one undo step."
            },
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
    }
    if (confirming && settings.autoFitToBubble && projectName != null) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Apply bubble size?", style = LemonType.heading) },
            text = {
                Text(
                    "Every bubble text box in **${literalText(projectName)}** will be re-sized from " +
                        "its saved bubble frame to ${settings.bubbleFitPercent.toInt()}% of its balloon, " +
                        "then trimmed back to its text. Masking, OCR and inpainting keep using the " +
                        "hidden detector box. One undo restores the previous boxes.",
                    style = LemonType.body,
                )
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        onApply()
                    },
                ) { Text("Apply", color = colors.primary) }
            },
            confirmButton = {
                TextButton(onClick = { confirming = false }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }
}
