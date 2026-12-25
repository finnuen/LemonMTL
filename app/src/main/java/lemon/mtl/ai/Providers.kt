package lemon.mtl.ai

import kotlinx.serialization.Serializable

/**
 * A user-made OpenAI-compatible endpoint: a provider the app did not ship.
 *
 * Its key, model, model list, base URL, favourites and reasoning level live
 * where every shipped provider's do, under its id (`key_<id>`, `base_<id>`, ...).
 * The only thing a custom endpoint has that a preset does not is a name, and the
 * only thing it lacks is an enum entry - which is exactly what makes it
 * renameable and deletable.
 */
@Serializable
data class CustomEndpoint(
    val id: String,
    val name: String,
    /** Streams, has no total timeout and is not retried; made by *Local endpoint*. */
    val local: Boolean = false,
)

/**
 * One fallback step: a provider plus the model it should try. The provider id
 * may repeat the main provider (or another fallback) when the model differs,
 * e.g. Gemini 3.5 main then Gemini 3.1 fallback.
 */
@Serializable
data class ProviderFallback(
    val providerId: String,
    val model: String = "",
)

/** One step in a run's provider chain; a null model uses the provider's main model. */
data class ProviderCandidate(
    val providerId: String,
    val model: String? = null,
)

/** One provider's editable configuration, loaded when its config window opens. */
data class ProviderSetup(
    val key: String = "",
    val model: String = "",
    val baseUrl: String = "",
    val models: List<String> = emptyList(),
)

/** One row of the provider picker, resolved to what the UI has to show. */
data class ProviderChoice(
    val id: String,
    val label: String,
    /** The shipped service, or null for a custom endpoint. */
    val preset: Provider? = null,
    val custom: Boolean = false,
)

/** The picker's groups, in the order they are listed. */
data class ProviderGroups(
    val favorites: List<ProviderChoice> = emptyList(),
    val presets: List<ProviderChoice> = emptyList(),
    val customs: List<ProviderChoice> = emptyList(),
    val locals: List<ProviderChoice> = emptyList(),
) {
    val isEmpty: Boolean
        get() = favorites.isEmpty() && presets.isEmpty() && customs.isEmpty() && locals.isEmpty()
}

/**
 * Provider ids beyond the shipped enum.
 *
 * A custom endpoint is a provider in every way that matters - its own key,
 * model, list, base URL and favourites - but it is created by the user, so it is
 * an id (`custom-1`) with a name rather than a constant. Everything that used to
 * ask `Provider.from(id)` should ask here instead, because `from` answers the
 * default provider (DeepSeek) for an id it does not know.
 */
object Providers {

    const val CUSTOM_PREFIX = "custom-"

    /** A user-made endpoint: `custom-<n>`, never one of the shipped ids. */
    fun isCustom(id: String): Boolean = id.startsWith(CUSTOM_PREFIX)

    /**
     * The highest `custom-<n>` in [ids], or 0.
     *
     * The stored counter is what normally moves the sequence forward, but a
     * settings file restored without it (or edited by hand) must not hand out
     * an id that is already in the list.
     */
    fun highestCustomIndex(ids: Collection<String>): Int = ids.maxOfOrNull { id ->
        if (!isCustom(id)) 0 else id.removePrefix(CUSTOM_PREFIX).toIntOrNull() ?: 0
    } ?: 0

    /** The wire format an id speaks. A custom endpoint is OpenAI-compatible. */
    fun kindOf(id: String): Provider.Kind =
        if (isCustom(id)) Provider.Kind.OPENAI else Provider.from(id).kind

    /**
     * Whether the client that serves [id] attaches the page image (1.344).
     *
     * The image is not a property of the provider's API but of this app's
     * client: Gemini's native client sends it, the OpenAI-compatible client
     * deliberately does not, and DeepL ignores prompts and images alike. A
     * vision model behind an OpenAI-compatible endpoint therefore still
     * receives no page, which is why the toggle is dimmed there rather than
     * promising something the client does not do.
     */
    fun canSendImage(id: String): Boolean = kindOf(id) == Provider.Kind.GEMINI

    /** A custom endpoint always asks for its base URL; a shipped one never does. */
    fun needsBaseUrl(id: String): Boolean =
        isCustom(id) || Provider.from(id).needsBaseUrl

    /** What the user calls it: the custom name, or the shipped label. */
    fun labelOf(id: String, custom: List<CustomEndpoint>): String =
        custom.firstOrNull { it.id == id }?.name ?: Provider.from(id).label

    /**
     * The run's provider chain: the main provider (whose model comes from the
     * provider's stored main model), then the saved fallback entries only while
     * fallback is enabled. Fallback entries keep their own model, so the same
     * provider can appear again with a different model. Empty means no provider
     * is selected.
     */
    fun effectiveChain(
        primary: String,
        fallbacks: List<ProviderFallback>,
        fallbackEnabled: Boolean,
    ): List<ProviderCandidate> {
        val cleanPrimary = primary.trim()
        if (cleanPrimary.isEmpty()) return emptyList()
        val cleanFallbacks = fallbacks
            .map { ProviderFallback(it.providerId.trim(), it.model.trim()) }
            .filter { it.providerId.isNotEmpty() }
            .distinct()
        return buildList {
            add(ProviderCandidate(cleanPrimary))
            if (fallbackEnabled) {
                cleanFallbacks.forEach { entry ->
                    add(ProviderCandidate(entry.providerId, entry.model.ifBlank { null }))
                }
            }
        }
    }

    /**
     * Swaps the old primary into the fallback slot that holds the new primary
     * (1.540), so changing the main provider/model to a candidate that is
     * already in the fallback list moves it up instead of duplicating it.
     *
     * Example: primary Gemini 3.1, fallback Gemini 3.5 -> switching the main
     * model to 3.5 gives primary 3.5 and fallback 3.1, in the same slot. A new
     * primary that is not in [fallbacks] leaves the list alone.
     */
    fun swapPrimaryWithFallback(
        oldPrimary: ProviderFallback,
        newPrimary: ProviderFallback,
        fallbacks: List<ProviderFallback>,
    ): List<ProviderFallback> {
        val old = ProviderFallback(oldPrimary.providerId.trim(), oldPrimary.model.trim())
        val new = ProviderFallback(newPrimary.providerId.trim(), newPrimary.model.trim())
        if (old == new) return fallbacks
        val index = fallbacks.indexOfFirst {
            it.providerId.trim() == new.providerId && it.model.trim() == new.model
        }
        if (index < 0) return fallbacks
        return fallbacks.mapIndexed { i, entry -> if (i == index) old else entry }.distinct()
    }

    /**
     * The picker's rows: what is starred first, then the shipped services, then
     * the custom endpoints, each group sorted A to Z by label (1.556).
     * `Provider.CUSTOM` is the old single endpoint, kept only so a pre-1.68
     * selection still resolves; it is not listed.
     */
    fun groups(
        presets: List<Provider>,
        custom: List<CustomEndpoint>,
        favorites: Set<String>,
    ): ProviderGroups {
        val rows = choices(presets, custom)
        val customRows = rows.filter { it.custom && it.id !in favorites }
        val localIds = custom.filter { it.local }.map { it.id }.toSet()
        return ProviderGroups(
            favorites = rows.filter { it.id in favorites },
            presets = rows.filter { !it.custom && it.id !in favorites },
            customs = customRows.filter { it.id !in localIds },
            locals = customRows.filter { it.id in localIds },
        )
    }

    /** Shipped and custom provider rows sorted A to Z by label (1.556). */
    fun choices(presets: List<Provider>, custom: List<CustomEndpoint>): List<ProviderChoice> =
        (presets.filter { it != Provider.CUSTOM }.map {
            ProviderChoice(id = it.id, label = it.label, preset = it)
        } + custom.map {
            ProviderChoice(id = it.id, label = it.name, custom = true)
        }).sortedWith(compareBy({ it.label.lowercase() }, { it.id }))
}
