package lemon.mtl.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class OcrTextTest {

    private val vocabulary = listOf("何", "や", "る", "気", "EOS", "PAD")
    private val eos = 4
    private val pad = 5

    @Test
    fun thePrefillTokenComesFirst() {
        // The prefill predicts 何; the decode loop then produced や, る.
        val pieces = OcrText.pieces(vocabulary, first = 0, decoded = listOf(1, 2), eos = eos, pad = pad)
        assertEquals(listOf("何", "や", "る"), pieces)
    }

    @Test
    fun theFirstTokenIsInTheLine() {
        val pieces = OcrText.pieces(vocabulary, first = 0, decoded = listOf(1, 2), eos = eos, pad = pad)
        assertEquals("何やる", pieces.joinToString(""))
    }

    @Test
    fun anEosFirstTokenReadsNothing() {
        assertEquals(emptyList<String>(), OcrText.pieces(vocabulary, eos, listOf(1), eos, pad))
        assertEquals(emptyList<String>(), OcrText.pieces(vocabulary, pad, listOf(1), eos, pad))
    }

    @Test
    fun aTrailingSpecialTokenIsDropped() {
        val pieces = OcrText.pieces(vocabulary, first = 0, decoded = listOf(1, eos, 2), eos = eos, pad = pad)
        assertEquals(listOf("何", "や"), pieces)
    }

    @Test
    fun anUnknownIdContributesNothing() {
        val pieces = OcrText.pieces(vocabulary, first = 0, decoded = listOf(99), eos = eos, pad = pad)
        assertEquals(listOf("何", ""), pieces)
    }
}
