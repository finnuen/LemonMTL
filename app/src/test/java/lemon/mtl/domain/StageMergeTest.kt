package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Test

class StageMergeTest {

    private fun layer(id: String, source: String = "", translation: String = ""): TextLayer =
        TextLayer(
            id = id,
            source = source,
            translation = translation,
            box = Box(0f, 0f, 10f, 10f),
        )

    @Test
    fun `a translation typed while the provider worked is kept`() {
        val before = listOf(layer("a", "こんにちは", ""))
        val typed = listOf(layer("a", "こんにちは", "Hello, my fix"))
        val answer = listOf(layer("a", "こんにちは", "Hello"))
        val merged = StageMerge.text(typed, answer, before, source = false)
        assertEquals("Hello, my fix", merged.single().translation)
    }

    @Test
    fun `an untouched line takes the provider's answer`() {
        val before = listOf(layer("a", "こんにちは", ""))
        val stored = listOf(layer("a", "こんにちは", ""))
        val answer = listOf(layer("a", "こんにちは", "Hello"))
        val merged = StageMerge.text(stored, answer, before, source = false)
        assertEquals("Hello", merged.single().translation)
    }

    @Test
    fun `OCR replaces the transcript but not a translation typed meanwhile`() {
        val before = listOf(layer("a", "", ""))
        val stored = listOf(layer("a", "", "my own words"))
        val read = listOf(layer("a", "こんにちは", ""))
        val merged = StageMerge.text(stored, read, before, source = true)
        assertEquals("こんにちは", merged.single().source)
        assertEquals("my own words", merged.single().translation)
    }

    @Test
    fun `a source typed while OCR ran wins`() {
        val before = listOf(layer("a", "", ""))
        val typed = listOf(layer("a", "corrected source", ""))
        val read = listOf(layer("a", "machine transcript", ""))
        val merged = StageMerge.text(typed, read, before, source = true)
        assertEquals("corrected source", merged.single().source)
    }

    @Test
    fun `a layer the run never saw is left alone`() {
        val before = listOf(layer("a", "あ", ""))
        val stored = listOf(layer("a", "あ", ""), layer("b", "い", "added by hand"))
        val answer = listOf(layer("a", "あ", "A"))
        val merged = StageMerge.text(stored, answer, before, source = false)
        assertEquals("A", merged[0].translation)
        assertEquals("added by hand", merged[1].translation)
    }

    @Test
    fun `without a snapshot the stage's answer is applied`() {
        val stored = listOf(layer("a", "あ", "old"))
        val answer = listOf(layer("a", "あ", "new"))
        assertEquals("new", StageMerge.text(stored, answer, null, source = false).single().translation)
    }
}
