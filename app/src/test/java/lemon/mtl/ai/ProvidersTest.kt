package lemon.mtl.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProvidersTest {

    @Test
    fun `a custom endpoint is an OpenAI-compatible provider`() {
        assertTrue(Providers.isCustom("custom-1"))
        assertFalse(Providers.isCustom("gemini"))
        assertEquals(Provider.Kind.OPENAI, Providers.kindOf("custom-1"))
        assertEquals(Provider.Kind.GEMINI, Providers.kindOf("gemini"))
        assertEquals(Provider.Kind.DEEPL, Providers.kindOf("deepl"))
        // A custom endpoint always asks for its base URL; the shipped ones never do.
        assertTrue(Providers.needsBaseUrl("custom-2"))
        assertFalse(Providers.needsBaseUrl("gemini"))
    }

    @Test
    fun `the picker lists favourites, then presets, then custom endpoints`() {
        val custom = listOf(
            CustomEndpoint("custom-1", "Home Ollama"),
            CustomEndpoint("custom-2", "Work box"),
        )
        val groups = Providers.groups(Provider.entries.toList(), custom, setOf("custom-2", "openai"))
        assertEquals(listOf("openai", "custom-2"), groups.favorites.map { it.id })
        assertEquals(Provider.entries.count { it != Provider.CUSTOM } - 1, groups.presets.size)
        assertEquals(listOf("custom-1"), groups.customs.map { it.id })
        // The old single endpoint is a legal id for a pre-1.68 install, not a row.
        val listed = groups.favorites + groups.presets + groups.customs
        assertTrue(listed.none { it.id == "custom" })
    }

    @Test
    fun aLocalEndpointIsListedOnItsOwn() {
        val custom = listOf(
            CustomEndpoint("custom-1", "Home Ollama", local = true),
            CustomEndpoint("custom-2", "Work box"),
        )
        val groups = Providers.groups(Provider.entries.toList(), custom, emptySet())
        assertEquals(listOf("custom-2"), groups.customs.map { it.id })
        assertEquals(listOf("custom-1"), groups.locals.map { it.id })
        assertEquals(emptyList<String>(), groups.favorites.map { it.id })
    }

    @Test
    fun `provider lists sort A to Z by label`() {
        val custom = listOf(
            CustomEndpoint("custom-1", "Zed gateway"),
            CustomEndpoint("custom-2", "alpha gateway"),
        )
        val groups = Providers.groups(Provider.entries.toList(), custom, emptySet())
        val labels = groups.presets.map { it.label }
        assertEquals(labels.sortedBy { it.lowercase() }, labels)
        assertEquals(listOf("alpha gateway", "Zed gateway"), groups.customs.map { it.label })
    }

    @Test
    fun `a label is the name for a custom endpoint and the label for a preset`() {
        val custom = listOf(CustomEndpoint("custom-1", "Home Ollama"))
        assertEquals("Home Ollama", Providers.labelOf("custom-1", custom))
        assertEquals("Google Gemini", Providers.labelOf("gemini", custom))
        // An id that is no longer listed still answers with the default provider.
        assertEquals(Provider.DEFAULT.label, Providers.labelOf("gone", custom))
    }

    @Test
    fun `the app default provider and the shipped defaults are current`() {
        assertEquals(Provider.DEEPSEEK, Provider.DEFAULT)
        assertEquals(Provider.DEEPSEEK, Provider.from("gone"))
        assertEquals("deepseek-flash", Provider.DEEPSEEK.defaultModel)
        assertEquals("gpt-6-luna", Provider.OPENAI.defaultModel)
        assertEquals("mistral-5-nano", Provider.MISTRAL.defaultModel)
        assertEquals("grok-4.7", Provider.XAI.defaultModel)
        val openkodo = Provider.entries.firstOrNull { it.id == "openkodo" }
        assertEquals("https://api.openkodo.ai/v1", openkodo?.baseUrl)
        assertEquals("deepseek-v4.1-flash-1214", openkodo?.defaultModel)
        assertEquals("ok_live_…", openkodo?.keyHint)
        val vercel = Provider.entries.firstOrNull { it.id == "vercel" }
        assertEquals("https://ai-gateway.vercel.sh/v1", vercel?.baseUrl)
        assertEquals("deepseek/deepseek-v4.1-flash-1214", vercel?.defaultModel)
        assertEquals("vck_…", vercel?.keyHint)
    }

    @Test
    fun `only the Gemini client sends the page image`() {
        assertTrue(Providers.canSendImage("gemini"))
        assertFalse(Providers.canSendImage("openai"))
        assertFalse(Providers.canSendImage("deepl"))
        assertFalse(Providers.canSendImage("custom-1"))
    }

    @Test
    fun `the active provider chain keeps fallbacks only while enabled`() {
        val fallbacks = listOf(
            ProviderFallback("openai", "gpt-x"),
            ProviderFallback("gemini", "gemini-3.1-flash-lite"),
            ProviderFallback("openai", "gpt-x"),
        )
        assertEquals(
            listOf(ProviderCandidate("gemini")),
            Providers.effectiveChain("gemini", fallbacks, fallbackEnabled = false),
        )
        // The same provider may appear again with another model; exact repeats collapse.
        assertEquals(
            listOf(
                ProviderCandidate("gemini"),
                ProviderCandidate("openai", "gpt-x"),
                ProviderCandidate("gemini", "gemini-3.1-flash-lite"),
            ),
            Providers.effectiveChain("gemini", fallbacks, fallbackEnabled = true),
        )
        // A blank primary means the translator is not selected, even with fallbacks saved.
        assertEquals(emptyList<ProviderCandidate>(), Providers.effectiveChain("", fallbacks, fallbackEnabled = true))
    }

    @Test
    fun `switching the primary to a fallback candidate swaps their places`() {
        val oldPrimary = ProviderFallback("gemini", "gemini-3.1-flash-lite")
        val fallbacks = listOf(
            ProviderFallback("openai", "gpt-x"),
            ProviderFallback("gemini", "gemini-3.5-flash-lite"),
            ProviderFallback("deepl", ""),
        )
        // Primary 3.1 + fallback 3.5 -> primary 3.5 + fallback 3.1 in that slot.
        assertEquals(
            listOf(
                ProviderFallback("openai", "gpt-x"),
                ProviderFallback("gemini", "gemini-3.1-flash-lite"),
                ProviderFallback("deepl", ""),
            ),
            Providers.swapPrimaryWithFallback(
                oldPrimary,
                ProviderFallback("gemini", "gemini-3.5-flash-lite"),
                fallbacks,
            ),
        )
    }

    @Test
    fun `a primary not in the fallback list leaves it alone`() {
        val oldPrimary = ProviderFallback("gemini", "gemini-3.1-flash-lite")
        val fallbacks = listOf(ProviderFallback("openai", "gpt-x"))
        assertEquals(
            fallbacks,
            Providers.swapPrimaryWithFallback(
                oldPrimary,
                ProviderFallback("gemini", "gemini-3.5-flash-lite"),
                fallbacks,
            ),
        )
        // Same candidate is a no-op too.
        assertEquals(
            fallbacks,
            Providers.swapPrimaryWithFallback(oldPrimary, oldPrimary, fallbacks),
        )
    }

    @Test
    fun `switching to another provider swaps the matching fallback entry`() {
        val oldPrimary = ProviderFallback("gemini", "gemini-3.1-flash-lite")
        val fallbacks = listOf(
            ProviderFallback("openai", "gpt-x"),
            ProviderFallback("gemini", "gemini-3.5-flash-lite"),
        )
        assertEquals(
            listOf(
                ProviderFallback("gemini", "gemini-3.1-flash-lite"),
                ProviderFallback("gemini", "gemini-3.5-flash-lite"),
            ),
            Providers.swapPrimaryWithFallback(
                oldPrimary,
                ProviderFallback("openai", "gpt-x"),
                fallbacks,
            ),
        )
    }

    @Test
    fun `the id counter cannot hand out one a restored list already holds`() {
        assertEquals(
            7,
            Providers.highestCustomIndex(
                listOf("custom-1", "custom-7", "gemini", "custom-3", "custom", "custom-x"),
            ),
        )
        assertEquals(0, Providers.highestCustomIndex(emptyList()))
    }
}
