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
    fun `a label is the name for a custom endpoint and the label for a preset`() {
        val custom = listOf(CustomEndpoint("custom-1", "Home Ollama"))
        assertEquals("Home Ollama", Providers.labelOf("custom-1", custom))
        assertEquals("Google Gemini", Providers.labelOf("gemini", custom))
        // An id that is no longer listed still answers with something.
        assertEquals("Google Gemini", Providers.labelOf("gone", custom))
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
        val fallbacks = listOf("openai", "deepseek", "openai")
        assertEquals(
            listOf("gemini"),
            Providers.effectiveOrder("gemini", fallbacks, fallbackEnabled = false),
        )
        assertEquals(
            listOf("gemini", "openai", "deepseek"),
            Providers.effectiveOrder("gemini", fallbacks, fallbackEnabled = true),
        )
        // The primary is never repeated in the fallback tail.
        assertEquals(
            listOf("openai", "gemini"),
            Providers.effectiveOrder("openai", listOf("openai", "gemini"), fallbackEnabled = true),
        )
        // A blank primary means the translator is not selected, even with fallbacks saved.
        assertEquals(emptyList<String>(), Providers.effectiveOrder("", fallbacks, fallbackEnabled = true))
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
