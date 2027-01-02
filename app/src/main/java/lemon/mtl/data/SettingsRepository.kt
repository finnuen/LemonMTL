package lemon.mtl.data

import android.content.Context
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import lemon.mtl.BuildConfig
import lemon.mtl.ai.CustomEndpoint
import lemon.mtl.ai.Provider
import lemon.mtl.ai.ProviderFallback
import lemon.mtl.ai.Providers
import lemon.mtl.ai.ThreadMode
import lemon.mtl.ai.cleanCredential
import lemon.mtl.domain.DEFAULT_UNION_COVERAGE
import lemon.mtl.domain.MAX_UNION_COVERAGE
import lemon.mtl.domain.MIN_UNION_COVERAGE
import lemon.mtl.model.Fonts
import lemon.mtl.model.FontSizePivot
import lemon.mtl.model.InstructionSort
import lemon.mtl.model.FontSort
import lemon.mtl.model.ProjectSort
import lemon.mtl.model.Scope
import lemon.mtl.model.Stage
import lemon.mtl.model.TextDefaults

/** The JSON list of user-made endpoints, and the counter behind their ids. */
private const val CUSTOM_ENDPOINTS = "custom_endpoints"
private const val CUSTOM_COUNTER = "custom_endpoint_counter"
private val endpointJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** The stable OpenCode Go session id, generated once per install. */
private const val OPENCODE_SESSION = "opencode_session"

/**
 * Preferences. The Gemini credential is seeded from keys.properties at build
 * time when one is supplied; otherwise Settings holds the only copy.
 *
 * Everything the app remembers between launches is read and written here, and
 * [SettingsMirror] keeps a copy of it at `Lemon MTL/settings.json` in phone
 * storage (minus the API keys) so an uninstall does not take it. Resetting the
 * app is still deleting one shared-preferences file; the copy returns on the
 * next launch.
 */
class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences("lemon_settings", Context.MODE_PRIVATE)
    private val mirror = SettingsMirror(context.applicationContext, prefs)

    init {
        migrateCustomEndpoint()
        migrateProviderSelection()
        seedBrushSizes()
    }

    /**
     * The three paint tools shared one `brush_size` before 1.343. Write the
     * value it holds into the two new keys once, so the eraser and the remove
     * brush stop following the brush from the next change on. A phone-storage
     * copy that already carries the new keys is left as it is.
     */
    private fun seedBrushSizes() {
        if (prefs.contains("eraser_size") && prefs.contains("remove_size")) return
        val brush = brushSize
        prefs.edit()
            .putFloat("eraser_size", prefs.getFloat("eraser_size", brush))
            .putFloat("remove_size", prefs.getFloat("remove_size", brush))
            .apply()
    }

    /** Fills in settings a previous install left in phone storage. */
    fun restoreFromPhoneStorage() = mirror.restoreMissing()

    /** Writes the current settings to phone storage immediately. */
    fun mirrorToPhoneStorage() = mirror.mirrorNow()

    /** Releases the mirror's listener and writer when the view model goes. */
    fun close() = mirror.close()

    var theme: String
        get() = prefs.getString("theme", "system") ?: "system"
        set(value) = prefs.edit().putString("theme", value).apply()

    /** Colour palette: rose, lemon, ocean, slate or forest. */
    var palette: String
        get() = prefs.getString("palette", "ocean") ?: "ocean"
        set(value) = prefs.edit().putString("palette", value).apply()

    /** Last Settings tab opened; an unknown name is shown as Pipeline by Settings (1.553). */
    var settingsTab: String
        get() = prefs.getString("settings_tab", "PIPELINE") ?: "PIPELINE"
        set(value) = prefs.edit().putString("settings_tab", value).apply()

    /**
     * How the project list is ordered. A stored name that no longer matches an
     * entry falls back to newest first instead of failing to open the list.
     */
    var projectSortName: String
        get() = prefs.getString("project_sort", ProjectSort.NEWEST.name)
            ?: ProjectSort.NEWEST.name
        set(value) = prefs.edit().putString("project_sort", value).apply()

    fun projectSort(): ProjectSort {
        val stored = projectSortName
        // "Last used first" became "Last open" in 1.179, and 1.169-1.178 called
        // it "Last modified" for a while; both stored names are read as the
        // open order so an install keeps the choice it made.
        val name = when (stored) {
            "LAST_USED", "LAST_MODIFIED" -> ProjectSort.LAST_OPEN.name
            else -> stored
        }
        return runCatching { ProjectSort.valueOf(name) }.getOrDefault(ProjectSort.NEWEST)
    }

    /** How the Archived window is ordered; falls back to last archived. */
    var archiveSortName: String
        get() = prefs.getString("archive_sort", ArchiveSort.LAST_ARCHIVED.name)
            ?: ArchiveSort.LAST_ARCHIVED.name
        set(value) = prefs.edit().putString("archive_sort", value).apply()

    fun archiveSort(): ArchiveSort =
        runCatching { ArchiveSort.valueOf(archiveSortName) }.getOrDefault(ArchiveSort.LAST_ARCHIVED)

    /** How the Adopt window is ordered; falls back to A → Z. */
    var adoptSortName: String
        get() = prefs.getString("adopt_sort", AdoptSort.NAME_ASC.name) ?: AdoptSort.NAME_ASC.name
        set(value) = prefs.edit().putString("adopt_sort", value).apply()

    fun adoptSort(): AdoptSort =
        runCatching { AdoptSort.valueOf(adoptSortName) }.getOrDefault(AdoptSort.NAME_ASC)

    /** How the project Recycle bin is ordered; falls back to newest deleted. */
    var trashSortName: String
        get() = prefs.getString("trash_sort", TrashSort.NEWEST_DELETED.name)
            ?: TrashSort.NEWEST_DELETED.name
        set(value) = prefs.edit().putString("trash_sort", value).apply()

    fun trashSort(): TrashSort =
        runCatching { TrashSort.valueOf(trashSortName) }.getOrDefault(TrashSort.NEWEST_DELETED)

    /** How the instruction-profile Recycle bin is ordered. */
    var instructionTrashSortName: String
        get() = prefs.getString(
            "instruction_trash_sort",
            InstructionTrashSort.NEWEST_DELETED.name,
        ) ?: InstructionTrashSort.NEWEST_DELETED.name
        set(value) = prefs.edit().putString("instruction_trash_sort", value).apply()

    fun instructionTrashSort(): InstructionTrashSort =
        runCatching { InstructionTrashSort.valueOf(instructionTrashSortName) }
            .getOrDefault(InstructionTrashSort.NEWEST_DELETED)

    /** How the instructions-profile window is ordered. */
    var instructionSortName: String
        get() = prefs.getString("instruction_sort", InstructionSort.NAME_ASC.name)
            ?: InstructionSort.NAME_ASC.name
        set(value) = prefs.edit().putString("instruction_sort", value).apply()

    fun instructionSort(): InstructionSort =
        runCatching { InstructionSort.valueOf(instructionSortName) }
            .getOrDefault(InstructionSort.NAME_ASC)

    /**
     * Creation timestamps of the guidance profiles, persisted as
     * `name|millis` lines (1.415). File metadata on Android can change when a
     * profile is edited or renamed, so the first observed time is kept here.
     */
    var instructionCreatedRaw: String
        get() = prefs.getString("instruction_created", "") ?: ""
        set(value) = prefs.edit().putString("instruction_created", value).apply()

    fun instructionCreatedMap(): Map<String, Long> =
        instructionCreatedRaw.split('\n').mapNotNull { line ->
            val cut = line.lastIndexOf('|')
            if (cut <= 0) return@mapNotNull null
            val time = line.substring(cut + 1).toLongOrNull() ?: return@mapNotNull null
            line.substring(0, cut) to time
        }.toMap()

    fun saveInstructionCreated(times: Map<String, Long>) {
        instructionCreatedRaw = times.entries.sortedBy { it.key.lowercase() }
            .joinToString("\n") { "${it.key}|${it.value}" }
    }

    /** How the custom-font list is ordered. */
    var fontSortName: String
        get() = prefs.getString("font_sort", FontSort.FAVOURITES.name)
            ?: FontSort.FAVOURITES.name
        set(value) = prefs.edit().putString("font_sort", value).apply()

    fun fontSort(): FontSort =
        runCatching { FontSort.valueOf(fontSortName) }.getOrDefault(FontSort.FAVOURITES)

    private fun parseProviderIds(raw: String): List<String> =
        raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    /** The old single failover list, read for installs that predate fallback settings. */
    private fun legacyProviderIds(): List<String> {
        val raw = prefs.getString("provider_order", null)
        if (raw != null) {
            val ids = parseProviderIds(raw)
            if (ids.isNotEmpty()) return ids
            if (prefs.getBoolean("provider_order_chosen", false)) return emptyList()
            return listOf(Provider.DEFAULT.id)
        }
        val legacy = prefs.getString("provider", Provider.DEFAULT.id) ?: Provider.DEFAULT.id
        return listOf(legacy.ifBlank { Provider.DEFAULT.id })
    }

    /**
     * 1.454 split the single failover order into one main provider and a
     * separate fallback list with its own enable switch; 1.457 moved each
     * fallback's model into its own entry so the same provider can be used
     * again with another model. Existing ids take the provider's stored model.
     */
    private fun migrateProviderSelection() {
        if (!prefs.contains("provider_primary")) {
            val ids = legacyProviderIds()
            val primary = ids.firstOrNull().orEmpty()
            val entries = ids.drop(1).map { ProviderFallback(it, model(it)) }
            setProviderSelection(primary, entries, entries.isNotEmpty())
        }
        if (!prefs.contains("provider_fallback_entries")) {
            val ids = if (prefs.contains("provider_fallbacks")) {
                parseProviderIds(prefs.getString("provider_fallbacks", "") ?: "")
            } else {
                legacyProviderIds().drop(1)
            }
            val entries = ids.map { ProviderFallback(it, model(it)) }
            setProviderSelection(primaryProvider(), entries, fallbackEnabled)
        }
    }

    /** The selected primary provider, or empty when translator selection was cleared. */
    fun primaryProvider(): String =
        if (prefs.contains("provider_primary")) {
            prefs.getString("provider_primary", "") ?: ""
        } else {
            legacyProviderIds().firstOrNull().orEmpty()
        }

    /** Fallback steps tried after the primary, in order; saved even while fallback is off. */
    fun fallbackEntries(): List<ProviderFallback> {
        if (prefs.contains("provider_fallback_entries")) {
            val raw = prefs.getString("provider_fallback_entries", "[]") ?: "[]"
            return runCatching {
                endpointJson.decodeFromString(ListSerializer(ProviderFallback.serializer()), raw)
            }.getOrDefault(emptyList())
        }
        val ids = if (prefs.contains("provider_fallbacks")) {
            parseProviderIds(prefs.getString("provider_fallbacks", "") ?: "")
        } else {
            legacyProviderIds().drop(1)
        }
        return ids.map { ProviderFallback(it, model(it)) }
    }

    /** Whether the saved fallback chain is part of the active provider chain. */
    var fallbackEnabled: Boolean
        get() = if (prefs.contains("provider_fallback_enabled")) {
            prefs.getBoolean("provider_fallback_enabled", false)
        } else {
            legacyProviderIds().size > 1
        }
        set(value) = prefs.edit().putBoolean("provider_fallback_enabled", value).apply()

    /**
     * The provider chain a run uses: the main provider, then the saved fallback
     * entries only while fallback is enabled, each with its own model. Empty
     * means no provider is selected.
     */
    fun providerChain(): List<lemon.mtl.ai.ProviderCandidate> =
        Providers.effectiveChain(primaryProvider(), fallbackEntries(), fallbackEnabled)

    /** The provider ids of [providerChain], kept for display and legacy callers. */
    fun providerOrder(): List<String> = providerChain().map { it.providerId }

    fun setProviderSelection(primary: String, fallbacks: List<ProviderFallback>, enabled: Boolean) {
        val cleanPrimary = primary.trim()
        val cleanFallbacks = fallbacks
            .map { ProviderFallback(it.providerId.trim(), it.model.trim()) }
            .filter { it.providerId.isNotEmpty() }
            .distinct()
        val effective = Providers.effectiveChain(cleanPrimary, cleanFallbacks, enabled)
        prefs.edit()
            .putString("provider_primary", cleanPrimary)
            .putString(
                "provider_fallback_entries",
                endpointJson.encodeToString(ListSerializer(ProviderFallback.serializer()), cleanFallbacks),
            )
            // Kept for older builds reading the old id list; repeats collapse.
            .putString("provider_fallbacks", cleanFallbacks.map { it.providerId }.distinct().joinToString(","))
            .putBoolean("provider_fallback_enabled", enabled)
            .putString("provider", cleanPrimary)
            .putString("provider_order", effective.map { it.providerId }.distinct().joinToString(","))
            .putBoolean("provider_order_chosen", true)
            .apply()
    }

    /** The primary provider, kept for callers that just mean "the selected service". */
    var providerId: String
        get() = primaryProvider()
        set(value) = setProviderSelection(value, fallbackEntries(), fallbackEnabled)

    /** Completed runs, newest first, for About → Run timing summary. */
    fun runSummaries(): List<lemon.mtl.model.RunSummary> {
        val raw = prefs.getString("run_summaries", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return runCatching {
            endpointJson.decodeFromString(
                ListSerializer(lemon.mtl.model.RunSummary.serializer()),
                raw,
            )
        }.getOrDefault(emptyList())
    }

    fun addRunSummary(summary: lemon.mtl.model.RunSummary) {
        val next = (listOf(summary) + runSummaries()).take(MAX_RUN_SUMMARIES)
        prefs.edit()
            .putString(
                "run_summaries",
                endpointJson.encodeToString(ListSerializer(lemon.mtl.model.RunSummary.serializer()), next),
            )
            .apply()
    }

    fun clearRunSummaries() {
        prefs.edit().remove("run_summaries").apply()
    }

    /**
     * Per-provider credentials and choices. Gemini keeps the original prefs
     * names, so a key entered before other providers existed is still found;
     * every other provider gets its own `key_<id>` / `model_<id>` pair.
     */
    private fun keyName(provider: String) = if (provider == "gemini") "gemini_key" else "key_$provider"
    private fun modelName(provider: String) = if (provider == "gemini") "gemini_model" else "model_$provider"
    private fun modelsName(provider: String) = if (provider == "gemini") "gemini_models" else "models_$provider"
    private fun baseName(provider: String) = "base_$provider"
    private fun favoritesName(provider: String) = "fav_models_$provider"
    /** Per endpoint, like the base URL; only a local endpoint is offered it (1.251). */
    private fun insecureName(provider: String) = "insecure_ssl_$provider"

    fun key(provider: String): String =
        (prefs.getString(keyName(provider), if (provider == "gemini") BuildConfig.GEMINI_API_KEY else "") ?: "")
            .cleanCredential()

    fun setKey(provider: String, value: String) {
        prefs.edit().putString(keyName(provider), value.cleanCredential()).apply()
    }

    fun model(provider: String): String {
        val fallback = when {
            provider == "gemini" -> BuildConfig.GEMINI_MODEL
            // A custom endpoint has no default model: an empty box asks the
            // user for one rather than sending Gemini's.
            Providers.isCustom(provider) -> ""
            else -> Provider.from(provider).defaultModel
        }
        return prefs.getString(modelName(provider), fallback) ?: fallback
    }

    fun setModel(provider: String, value: String) {
        prefs.edit().putString(modelName(provider), value).apply()
    }

    fun models(provider: String): List<String> =
        (prefs.getString(modelsName(provider), "") ?: "")
            .split('\n').map { it.trim() }.filter { it.isNotEmpty() }

    fun setModels(provider: String, value: List<String>) {
        prefs.edit().putString(modelsName(provider), value.joinToString("\n")).apply()
    }

    fun base(provider: String): String = prefs.getString(baseName(provider), "") ?: ""

    fun setBase(provider: String, value: String) {
        prefs.edit().putString(baseName(provider), value).apply()
    }

    /**
     * True when this endpoint's HTTPS certificate is not checked (1.251).
     *
     * It is a deliberate exception for a local server whose certificate Android
     * does not trust; the UI offers it only for a local endpoint, and the
     * translators apply it only over `https://`.
     */
    fun insecureSsl(provider: String): Boolean = prefs.getBoolean(insecureName(provider), false)

    fun setInsecureSsl(provider: String, value: Boolean) {
        prefs.edit().putBoolean(insecureName(provider), value).apply()
    }

    /**
     * OpenCode Go wants a stable session id on every request
     * (`x-opencode-session`) so its gateway can route and cache the
     * conversation. One id per install, generated the first time it is asked
     * for and kept with the other preferences.
     */
    fun opencodeSession(): String {
        prefs.getString(OPENCODE_SESSION, null)?.let { return it }
        val id = java.util.UUID.randomUUID().toString()
        prefs.edit().putString(OPENCODE_SESSION, id).apply()
        return id
    }

    fun favoriteModels(provider: String): Set<String> =
        (prefs.getString(favoritesName(provider), "") ?: "")
            .split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun setFavoriteModels(provider: String, value: Set<String>) {
        prefs.edit().putString(favoritesName(provider), value.joinToString(",")).apply()
    }

    fun reasoning(provider: String): String = prefs.getString("reasoning_$provider", "off") ?: "off"

    /** The user's custom endpoints, in creation order. */
    fun customEndpoints(): List<CustomEndpoint> {
        val raw = prefs.getString(CUSTOM_ENDPOINTS, null) ?: return emptyList()
        return runCatching {
            endpointJson.decodeFromString(ListSerializer(CustomEndpoint.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    fun setCustomEndpoints(list: List<CustomEndpoint>) {
        prefs.edit()
            .putString(CUSTOM_ENDPOINTS, endpointJson.encodeToString(ListSerializer(CustomEndpoint.serializer()), list))
            .apply()
    }

    /**
     * The next custom endpoint id, never reused: `custom-1`, `custom-2`, ...
     * Deleting the second must not name the next one "2" as well, so a stored
     * counter moves forward and the list is never asked for a free number.
     */
    fun newCustomEndpointId(): String {
        // A list restored without its counter (or edited by hand) may already
        // hold the number the counter would hand out next.
        val known = Providers.highestCustomIndex(customEndpoints().map { it.id })
        val next = maxOf(prefs.getInt(CUSTOM_COUNTER, 0), known) + 1
        prefs.edit().putInt(CUSTOM_COUNTER, next).apply()
        return Providers.CUSTOM_PREFIX + next
    }

    /** Everything stored under a provider id, dropped with a deleted endpoint. */
    fun forgetProvider(id: String) {
        prefs.edit()
            .remove(keyName(id))
            .remove(modelName(id))
            .remove(modelsName(id))
            .remove(baseName(id))
            .remove(favoritesName(id))
            .remove("reasoning_$id")
            .remove(insecureName(id))
            .apply()
    }

    /** Starred providers, custom ones included; the picker lists them first. */
    var favoriteProviders: String
        get() = prefs.getString("fav_providers", "") ?: ""
        set(value) = prefs.edit().putString("fav_providers", value).apply()

    /**
     * 1.68 replaced the single "Custom endpoint" with a list of them. An
     * install that had one keeps it: its base URL, key, model, list, favourites
     * and reasoning move to `custom-1`, and the selection follows. The old
     * `custom` fields stay where they are - the preset id still resolves, so a
     * build that has not migrated yet cannot lose the setup.
     */
    private fun migrateCustomEndpoint() {
        if (prefs.contains(CUSTOM_ENDPOINTS)) return
        val legacy = prefs.contains("base_custom") || prefs.contains("key_custom") ||
            prefs.contains("model_custom")
        if (!legacy) {
            prefs.edit().putString(CUSTOM_ENDPOINTS, "[]").apply()
            return
        }
        val id = newCustomEndpointId()
        setBase(id, base("custom"))
        setKey(id, key("custom"))
        setModel(id, model("custom"))
        setModels(id, models("custom"))
        setFavoriteModels(id, favoriteModels("custom"))
        setReasoning(id, reasoning("custom"))
        setCustomEndpoints(
            listOf(CustomEndpoint(id, "Custom endpoint ${id.substringAfterLast('-')}")),
        )
        if (providerId == "custom") providerId = id
    }

    fun setReasoning(provider: String, value: String) {
        prefs.edit().putString("reasoning_$provider", value).apply()
    }

    /** Completion chime: a system sound URI (or `default`) and 0..1 volume. */
    var notificationSound: String
        get() = prefs.getString("notification_sound", "default") ?: "default"
        set(value) = prefs.edit().putString("notification_sound", value).apply()

    var notificationVolume: Float
        get() = prefs.getFloat("notification_volume", 0.8f)
        set(value) = prefs.edit().putFloat("notification_volume", value).apply()

    var sourceLanguage: String
        get() = prefs.getString("source_language", "Japanese") ?: "Japanese"
        set(value) = prefs.edit().putString("source_language", value).apply()

    var targetLanguage: String
        get() = prefs.getString("target_language", "English") ?: "English"
        set(value) = prefs.edit().putString("target_language", value).apply()

    var instructions: String
        get() = prefs.getString("instructions", "") ?: ""
        set(value) = prefs.edit().putString("instructions", value).apply()

    /**
     * Which instructions profile is active. The text itself lives in
     * `Lemon MTL/Instructions/<profile>.txt`; this is only the pointer, so an
     * uninstall keeps the profiles and the next install resumes the same one.
     */
    var instructionProfile: String
        get() = prefs.getString("instruction_profile", "Default") ?: "Default"
        set(value) = prefs.edit().putString("instruction_profile", value).apply()

    var sendPageImage: Boolean
        get() = prefs.getBoolean("send_page_image", false)
        set(value) = prefs.edit().putBoolean("send_page_image", value).apply()

    /** The release the user told the app to stop offering; empty by default. */
    var ignoredUpdate: String
        get() = prefs.getString("ignored_update", "") ?: ""
        set(value) = prefs.edit().putString("ignored_update", value).apply()

    /** Draw an untranslated box's source text on the canvas and in exports. */
    var showSourceIfEmpty: Boolean
        get() = prefs.getBoolean("show_source_if_empty", false)
        set(value) = prefs.edit().putBoolean("show_source_if_empty", value).apply()

    /**
     * Recently used custom colours, per role ("fill" or "stroke"), newest
     * first. The two fixed defaults (black, white) are not stored here.
     */
    fun recentColors(role: String): List<Long> =
        (prefs.getString("recent_colors_$role", "") ?: "")
            .split(',').mapNotNull { it.trim().toLongOrNull() }

    fun setRecentColors(role: String, colors: List<Long>) {
        prefs.edit().putString("recent_colors_$role", colors.joinToString(",")).apply()
    }

    var textThreshold: Float
        get() = prefs.getFloat("threshold_text", 0.25f)
        set(value) = prefs.edit().putFloat("threshold_text", value).apply()

    /**
     * The selected detection and OCR models, by their [lemon.mtl.ai.StageModels]
     * id. An empty value means "the default", so a build can change which model
     * that is without an install pinning the old one.
     */
    var detectorModel: String
        get() = prefs.getString("detector_model", "") ?: ""
        set(value) = prefs.edit().putString("detector_model", value).apply()

    var ocrModel: String
        get() = prefs.getString("ocr_model", "") ?: ""
        set(value) = prefs.edit().putString("ocr_model", value).apply()

    var inpaintModel: String
        get() = prefs.getString("inpaint_model", "") ?: ""
        set(value) = prefs.edit().putString("inpaint_model", value).apply()

    /**
     * The number the last image import used, or 0 before the first one.
     *
     * A batch of images becomes one project named `untitled N`, and N only
     * moves forward: a counter is the only way to keep the names progressing
     * after the project is renamed, deleted, or the picker is used twice.
     */
    var untitledCounter: Int
        get() = prefs.getInt("untitled_counter", 0)
        set(value) = prefs.edit().putInt("untitled_counter", value).apply()

    /** The next `untitled N`, never a number already used. */
    fun nextUntitled(highestExisting: Int = 0): Int = synchronized(this) {
        val next = maxOf(getIntNow(), highestExisting) + 1
        prefs.edit().putInt("untitled_counter", next).apply()
        next
    }

    private fun getIntNow(): Int = prefs.getInt("untitled_counter", 0)

    /**
     * The counter behind a new guidance profile's `untitled N` (1.335).
     *
     * The same rule as the project counter: it only moves forward, so a
     * profile that is renamed or deleted never hands its number to the next
     * one. It moves when a profile is created, not when the name is merely
     * shown, so opening the dialog and cancelling costs nothing.
     */
    var untitledProfileCounter: Int
        get() = prefs.getInt("untitled_profile_counter", 0)
        set(value) = prefs.edit().putInt("untitled_profile_counter", value).apply()

    /** Who draws the mask: "" (the detector's own) or a layout model id. */
    var maskModel: String
        get() = prefs.getString("mask_model", "") ?: ""
        set(value) = prefs.edit().putString("mask_model", value).apply()

    /** Extra mask growth in page pixels; 0 keeps the lettering-tight mask. */
    var maskDilation: Int
        get() = prefs.getInt("mask_dilation", 0).coerceIn(0, 12)
        set(value) = prefs.edit().putInt("mask_dilation", value.coerceIn(0, 12)).apply()

    /** The run sheet's "one run" checkbox; checked until a fill consumes it. */
    var maskDilationOneRun: Boolean
        get() = prefs.getBoolean("mask_dilation_one_run", true)
        set(value) = prefs.edit().putBoolean("mask_dilation_one_run", value).apply()

    /** The armed one-run dilation; -1 is none, 0 is a real off. */
    var maskDilationPending: Int
        get() = prefs.getInt("mask_dilation_pending", -1).coerceIn(-1, 12)
        set(value) = prefs.edit().putInt("mask_dilation_pending", value.coerceIn(-1, 12)).apply()

    /** How far one arrow moves the selected text boxes, in page pixels. */
    var arrowStep: Int
        get() = prefs.getInt("arrow_step", 5).coerceIn(1, 50)
        set(value) = prefs.edit().putInt("arrow_step", value.coerceIn(1, 50)).apply()

    /** How far one rotate press turns the selected text boxes, in degrees. */
    var rotateStep: Int
        get() = prefs.getInt("rotate_step", 5).coerceIn(1, 90)
        set(value) = prefs.edit().putInt("rotate_step", value.coerceIn(1, 90)).apply()

    /** Points one font size press moves (1.526); 1 is the smallest step, 24 the ceiling. */
    var fontSizeStep: Int
        get() = prefs.getInt("font_size_step", 1).coerceIn(1, 24)
        set(value) = prefs.edit().putInt("font_size_step", value.coerceIn(1, 24)).apply()

    /** Points one outline width press moves (1.526); 1 is the smallest step, 16 the ceiling. */
    var borderWidthStep: Int
        get() = prefs.getInt("border_width_step", 1).coerceIn(1, 16)
        set(value) = prefs.edit().putInt("border_width_step", value.coerceIn(1, 16)).apply()

    /** The point a font-size change keeps fixed: Center, Top, Bottom, Left or Right. */
    var fontSizePivot: FontSizePivot
        get() = runCatching {
            FontSizePivot.valueOf(prefs.getString("font_size_pivot", FontSizePivot.CENTER.name) ?: FontSizePivot.CENTER.name)
        }.getOrDefault(FontSizePivot.CENTER)
        set(value) = prefs.edit().putString("font_size_pivot", value.name).apply()

    /** Use a profile whose name starts the project name as its secondary profile. */
    var autoSecondaryProfile: Boolean
        get() = prefs.getBoolean("auto_secondary_profile", false)
        set(value) = prefs.edit().putBoolean("auto_secondary_profile", value).apply()

    /**
     * The stages ticked on the batch sheet; null until one is chosen, so a fresh
     * install's batch sheet starts with every stage. An empty set is a real
     * choice - the sheet lets the user clear them all - and is kept as one. This
     * is the batch sheet's set only: a project keeps its own ticks locally
     * (1.212), and an untouched project starts with every stage (1.217).
     */
    var runStages: Set<Stage>?
        get() = prefs.getString("run_stages", null)?.let { raw ->
            raw.split(',').mapNotNullTo(HashSet()) { name ->
                Stage.entries.firstOrNull { it.name == name }
            }
        }
        set(value) {
            val editor = prefs.edit()
            if (value == null) {
                editor.remove("run_stages")
            } else {
                editor.putString("run_stages", value.joinToString(",") { it.name })
            }
            editor.apply()
        }

    /** The page a project was last showing, so opening it comes back there. */
    fun lastPage(projectId: String): String? = prefs.getString("last_page_$projectId", null)

    fun setLastPage(projectId: String, pageId: String) {
        if (prefs.getString("last_page_$projectId", null) == pageId) return
        prefs.edit().putString("last_page_$projectId", pageId).apply()
    }

    /** Which balloon model runs after detection; "" is "From the detector". */
    var bubbleModel: String
        get() = prefs.getString("bubble_model", "") ?: ""
        set(value) = prefs.edit().putString("bubble_model", value).apply()

    /** One-time auto-fit of translated text to the balloon it sits in. */
    var autoFitToBubble: Boolean
        get() = prefs.getBoolean("auto_fit_to_bubble", true)
        set(value) = prefs.edit().putBoolean("auto_fit_to_bubble", value).apply()

    /** The text box's size as a percentage of the balloon, 50..150. */
    var bubbleFitPercent: Float
        get() = prefs.getFloat("bubble_fit_percent", 90f)
        set(value) = prefs.edit().putFloat("bubble_fit_percent", value).apply()

    var bubbleThreshold: Float
        get() = prefs.getFloat("threshold_bubble", 0.5f)
        set(value) = prefs.edit().putFloat("threshold_bubble", value).apply()

    var panelThreshold: Float
        get() = prefs.getFloat("threshold_panel", 0.4f)
        set(value) = prefs.edit().putFloat("threshold_panel", value).apply()

    /**
     * Stored by enum name. The default is OFF - one core - so a fresh install is
     * the coolest and quietest it can be; the About tab tells the user to raise
     * it when a run takes too long.
     */
    var threadModeName: String
        get() = prefs.getString("thread_mode", ThreadMode.OFF.name) ?: ThreadMode.OFF.name
        set(value) = prefs.edit().putString("thread_mode", value).apply()

    fun threadMode(): ThreadMode =
        runCatching { ThreadMode.valueOf(threadModeName) }.getOrDefault(ThreadMode.OFF)

    /**
     * Keep the undo stack in the project folder, so undo and redo survive
     * closing the app. Off by default: it is the project's disk that grows.
     */
    var persistHistory: Boolean
        get() = prefs.getBoolean("persist_history", false)
        set(value) = prefs.edit().putBoolean("persist_history", value).apply()

    /** Hold the display awake while a run or export is working; off by default. */
    var keepScreenOn: Boolean
        get() = prefs.getBoolean("keep_screen_on", false)
        set(value) = prefs.edit().putBoolean("keep_screen_on", value).apply()

    /**
     * Keep going when a stage fails on one page; on by default. The page is
     * marked and left unfinished, and the rest of the run continues.
     */
    var skipFailedPages: Boolean
        get() = prefs.getBoolean("skip_failed_pages", true)
        set(value) = prefs.edit().putBoolean("skip_failed_pages", value).apply()

    /** The project archive's "include undo history", so the sheet reopens as it was left. */
    var exportHistory: Boolean
        get() = prefs.getBoolean("export_history", false)
        set(value) = prefs.edit().putBoolean("export_history", value).apply()

    var fontStack: String
        get() = prefs.getString("font_stack", Fonts.STACK.joinToString(",")) ?: Fonts.STACK.joinToString(",")
        set(value) = prefs.edit().putString("font_stack", value).apply()

    var brushSize: Float
        get() = prefs.getFloat("brush_size", 48f)
        set(value) = prefs.edit().putFloat("brush_size", value).apply()

    /**
     * The eraser and the remove brush keep their own size (1.343). They are
     * seeded from the shared `brush_size` the first time this build starts, so
     * an install keeps the size it had, and changing one afterwards leaves the
     * other two alone.
     */
    var eraserSize: Float
        get() = prefs.getFloat("eraser_size", brushSize)
        set(value) = prefs.edit().putFloat("eraser_size", value).apply()

    var removeSize: Float
        get() = prefs.getFloat("remove_size", brushSize)
        set(value) = prefs.edit().putFloat("remove_size", value).apply()

    var brushColor: Long
        get() = prefs.getLong("brush_color", 0xFFFFFFFFL)
        set(value) = prefs.edit().putLong("brush_color", value).apply()

    /** Persisted SAF tree for exports; blank means `Lemon MTL/Exports/`. */
    var exportTreeUri: String
        get() = prefs.getString("export_tree_uri", "") ?: ""
        set(value) = prefs.edit().putString("export_tree_uri", value).apply()

    /**
     * How the export sheet reopens: the format, the pixels and the quality of
     * the last export, so a chapter of JPEGs does not start at PNG again.
     */
    var exportFormat: String
        get() = prefs.getString("export_format", lemon.mtl.export.ExportFormat.IMAGES.name)
            ?: lemon.mtl.export.ExportFormat.IMAGES.name
        set(value) = prefs.edit().putString("export_format", value).apply()

    var exportImageFormat: String
        get() = prefs.getString("export_image_format", lemon.mtl.export.ExportImageFormat.PNG.name)
            ?: lemon.mtl.export.ExportImageFormat.PNG.name
        set(value) = prefs.edit().putString("export_image_format", value).apply()

    var exportQuality: Int
        get() = prefs.getInt("export_quality", 90)
            .coerceIn(lemon.mtl.export.MIN_EXPORT_QUALITY, 100)
        set(value) = prefs.edit()
            .putInt("export_quality", value.coerceIn(lemon.mtl.export.MIN_EXPORT_QUALITY, 100))
            .apply()

    /** Write a Comic archive as .zip instead of .cbz; same bytes, different name. */
    var exportArchiveAsZip: Boolean
        get() = prefs.getBoolean("export_archive_as_zip", false)
        set(value) = prefs.edit().putBoolean("export_archive_as_zip", value).apply()

    /** Drop the original page name from an exported image, keeping the number. */
    var removeOriginalName: Boolean
        get() = prefs.getBoolean("remove_original_name", false)
        set(value) = prefs.edit().putBoolean("remove_original_name", value).apply()

    /** Digits in the page number of an export: 0-4, three by default; 0 drops it. */
    var exportNameDigits: Int
        get() = prefs.getInt("export_name_digits", lemon.mtl.export.DEFAULT_EXPORT_DIGITS)
            .coerceIn(lemon.mtl.export.MIN_EXPORT_DIGITS, lemon.mtl.export.MAX_EXPORT_DIGITS)
        set(value) = prefs.edit()
            .putInt(
                "export_name_digits",
                value.coerceIn(lemon.mtl.export.MIN_EXPORT_DIGITS, lemon.mtl.export.MAX_EXPORT_DIGITS),
            )
            .apply()

    var forceTextStyle: Boolean
        get() = prefs.getBoolean("force_text_style", true)
        set(value) = prefs.edit().putBoolean("force_text_style", value).apply()

    /** The face new text starts in; the library's default until changed. */
    var defaultFont: String
        get() = prefs.getString("default_font", Fonts.CCWILDWORDS_LOWER) ?: Fonts.CCWILDWORDS_LOWER
        set(value) = prefs.edit().putString("default_font", value).apply()

    var defaultTextColor: Long
        get() = prefs.getLong("default_text_color", 0xFF000000L)
        set(value) = prefs.edit().putLong("default_text_color", value).apply()

    var defaultBorderColor: Long
        get() = prefs.getLong("default_border_color", 0xFFFFFFFFL)
        set(value) = prefs.edit().putLong("default_border_color", value).apply()

    var defaultBorderWidth: Float
        get() = prefs.getFloat("default_border_width", 4f)
        set(value) = prefs.edit().putFloat("default_border_width", value).apply()

    /** 0 means Auto: the engine's built-in 9 px floor. The default is 20. */
    var minFontSize: Float
        get() = prefs.getFloat("min_font_size", 20f)
        set(value) = prefs.edit().putFloat("min_font_size", value).apply()

    /** Outline every textbox on the canvas, without selecting it first. */
    var showTextBorders: Boolean
        get() = prefs.getBoolean("show_text_borders", false)
        set(value) = prefs.edit().putBoolean("show_text_borders", value).apply()

    /** Drop a detected box that is the union of two smaller ones. */
    var removeCombinedBoxes: Boolean
        get() = prefs.getBoolean("remove_combined_boxes", true)
        set(value) = prefs.edit().putBoolean("remove_combined_boxes", value).apply()

    /**
     * How much of a combined box the smaller boxes must together fill for it to
     * be removed. Lower values remove more borderline boxes; 0.75 is the
     * default and keeps the old fixed rule's behaviour.
     */
    var combinedBoxCoverage: Float
        get() = prefs.getFloat("combined_box_coverage", DEFAULT_UNION_COVERAGE)
            .coerceIn(MIN_UNION_COVERAGE, MAX_UNION_COVERAGE)
        set(value) = prefs.edit()
            .putFloat("combined_box_coverage", value.coerceIn(MIN_UNION_COVERAGE, MAX_UNION_COVERAGE))
            .apply()

    /**
     * The page bar's eye: the same overlay as the rest of the page sees it.
     * A second value, because judging a fill and inspecting the page sit at
     * different strengths and neither should move the other (1.173). Until the
     * view's own slider is touched it reads the legacy `cleanup_opacity` an
     * earlier build stored, so an install that only ever had one number does
     * not jump when the second one arrives.
     */
    var cleanupOpacityView: Float
        get() = prefs.getFloat("cleanup_opacity_view", prefs.getFloat("cleanup_opacity", 0.8f))
        set(value) = prefs.edit().putFloat("cleanup_opacity_view", value).apply()

    /**
     * The eye card's own mask level while it is open (1.349), so inspecting the
     * page does not move the eraser's or the remove brush's level. Falls back
     * to the legacy `mask_opacity` an earlier build stored.
     */
    var maskOpacityView: Float
        get() = prefs.getFloat("mask_opacity_view", prefs.getFloat("mask_opacity", 0.5f))
        set(value) = prefs.edit().putFloat("mask_opacity_view", value).apply()

    /**
     * The cleanup layer's level for each filling tool (1.347). Both fall back
     * to the single `cleanup_opacity` an earlier build stored, so an install
     * keeps the level it had; the two tools are independent once one is moved.
     */
    var cleanupOpacityEraser: Float
        get() = prefs.getFloat("cleanup_opacity_eraser", legacyCleanupOpacity)
        set(value) = prefs.edit().putFloat("cleanup_opacity_eraser", value).apply()

    var cleanupOpacityRemove: Float
        get() = prefs.getFloat("cleanup_opacity_remove", legacyCleanupOpacity)
        set(value) = prefs.edit().putFloat("cleanup_opacity_remove", value).apply()

    private val legacyCleanupOpacity: Float
        get() = prefs.getFloat("cleanup_opacity", 0.8f)

    /**
     * Opacity of the red mask layer on screen, one level per filling tool
     * (1.324). Both fall back to the single `mask_opacity` an earlier build
     * stored, so an install keeps the level it had before the split.
     */
    var maskOpacityEraser: Float
        get() = prefs.getFloat("mask_opacity_eraser", legacyMaskOpacity)
            .coerceIn(0f, 1f)
        set(value) = prefs.edit()
            .putFloat("mask_opacity_eraser", value.coerceIn(0f, 1f))
            .apply()

    var maskOpacityRemove: Float
        get() = prefs.getFloat("mask_opacity_remove", legacyMaskOpacity)
            .coerceIn(0f, 1f)
        set(value) = prefs.edit()
            .putFloat("mask_opacity_remove", value.coerceIn(0f, 1f))
            .apply()

    /** The one level both tools used to share; its value seeds each of them. */
    private val legacyMaskOpacity: Float
        get() = prefs.getFloat("mask_opacity", 0.5f).coerceIn(0f, 1f)

    /** Fill solid balloons and flat boxes from their background before LaMa. */

    /** Font ids the user starred; stored comma separated. */
    var favoriteFonts: String
        get() = prefs.getString("favorite_fonts", "") ?: ""
        set(value) = prefs.edit().putString("favorite_fonts", value).apply()

    fun favoriteFontList(): Set<String> =
        favoriteFonts.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    /** Imported fonts as `id|label|file` lines. */
    var localFonts: String
        get() = prefs.getString("local_fonts", "") ?: ""
        set(value) = prefs.edit().putString("local_fonts", value).apply()

    fun localFontList(): List<lemon.mtl.model.LocalFont> =
        localFonts.split('\n').mapNotNull { line ->
            val parts = line.split('|')
            if (parts.size != 3 || parts[0].isBlank() || parts[2].isBlank()) {
                null
            } else {
                lemon.mtl.model.LocalFont(parts[0], parts[1], parts[2])
            }
        }

    /**
     * The fallback chain for characters the layer's own face lacks: the
     * favourites (that is what the star in the library is for), then the
     * built-in tail, then the system face. Never the whole library — every entry
     * is a face to try per glyph.
     */
    fun fonts(): List<String> {
        val favourites = favoriteFontList().toList()
        val stack = fontStack.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        return (favourites + stack).distinct().filter { it != lemon.mtl.model.Fonts.SYSTEM } +
            lemon.mtl.model.Fonts.SYSTEM
    }

    /** The forced style, as the renderer and exporter read it. */
    fun textDefaults(): TextDefaults = TextDefaults(
        enabled = forceTextStyle,
        font = defaultFont,
        color = defaultTextColor,
        borderColor = defaultBorderColor,
        borderWidth = defaultBorderWidth,
        minFontSize = minFontSize,
    )

    private companion object {
        /** How many finished runs About → Run timing summary keeps. */
        const val MAX_RUN_SUMMARIES = 20
    }
}
