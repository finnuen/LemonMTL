package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RenameRulesTest {

    private val target = RenameTarget("Chapter 1")

    @Test
    fun `the original name is kept unless cleared`() {
        assertEquals("Chapter 1", RenameRules().apply(0, target))
        assertEquals("001", RenameRules(keepOriginal = false, numbering = true).apply(0, target))
    }

    @Test
    fun `find and replace honours the case toggle`() {
        val rules = RenameRules(find = "chapter", replace = "Volume")
        // Case-sensitive by default, so the lowercase find misses "Chapter".
        assertEquals("Chapter 1", rules.apply(0, target))
        assertEquals("Volume 1", rules.copy(caseSensitive = false).apply(0, target))
    }

    @Test
    fun `words are removed wherever they appear`() {
        val rules = RenameRules(removeWords = "chapter, extra")
        assertEquals("1", rules.apply(0, RenameTarget("Chapter 1 extra")))
    }

    @Test
    fun `prefix, suffix and numbering compose in order`() {
        val rules = RenameRules(prefix = "[", suffix = "]", numbering = true, numberStart = 5, numberStep = 2)
        assertEquals("[Chapter 1] 005", rules.apply(0, target))
        assertEquals("[Chapter 1] 007", rules.apply(1, target))
        assertEquals("005 [Chapter 1]", rules.copy(numberBefore = true).apply(0, target))
        assertEquals("[Chapter 1] 5", rules.copy(numberPadding = 1).apply(0, target))
    }

    @Test
    fun `a CSV override wins and a blank one skips`() {
        val rules = RenameRules(
            prefix = "X ",
            overrides = mapOf("Chapter 1" to "Prologue", "Chapter 2" to " "),
        )
        assertEquals("Prologue", rules.apply(0, target))
        assertNull(rules.apply(1, RenameTarget("Chapter 2")))
    }

    @Test
    fun `a name that would vanish is reported as null`() {
        assertNull(RenameRules(keepOriginal = false).apply(0, target))
        assertNull(RenameRules(find = "Chapter 1", replace = "").apply(0, target))
    }

    @Test
    fun `the plan numbers in list order`() {
        val plan = RenameRules(numbering = true, keepOriginal = false)
            .plan(listOf(RenameTarget("b"), RenameTarget("a")))
        assertEquals(listOf("001", "002"), plan.map { it.second })
    }
}
