package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class GroupSummaryTest {
    @Test
    fun oneLanguageKeepsItsName() {
        assertEquals("English", groupLanguageSummary(listOf("English", "English")))
    }

    @Test
    fun severalLanguagesUseSortedIdTags() {
        assertEquals("EN, ES", groupLanguageSummary(listOf("Spanish", "English")))
        assertEquals("ES, PT-BR, ZH-HANS", groupLanguageSummary(
            listOf("Portuguese (Brazil)", "Simplified Chinese", "Spanish"),
        ))
    }

    @Test
    fun emptyGroupHasNoLanguage() {
        assertEquals("", groupLanguageSummary(emptyList()))
    }
}
