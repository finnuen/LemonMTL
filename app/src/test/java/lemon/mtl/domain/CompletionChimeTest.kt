package lemon.mtl.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompletionChimeTest {

    @Test
    fun `short visible success stays quiet`() {
        assertFalse(CompletionChime.shouldPlay(visible = true, elapsedMs = 2_000L))
        assertFalse(CompletionChime.shouldPlay(visible = true, elapsedMs = CompletionChime.SHORT_JOB_MS))
    }

    @Test
    fun `longer visible success chimes`() {
        assertTrue(CompletionChime.shouldPlay(visible = true, elapsedMs = CompletionChime.SHORT_JOB_MS + 1))
    }

    @Test
    fun `background success chimes at any duration`() {
        assertTrue(CompletionChime.shouldPlay(visible = false, elapsedMs = 1_000L))
        assertTrue(CompletionChime.shouldPlay(visible = false, elapsedMs = 60_000L))
    }

    @Test
    fun `failure always chimes`() {
        assertTrue(CompletionChime.shouldPlay(visible = true, elapsedMs = 1_000L, failed = true))
        assertTrue(CompletionChime.shouldPlay(visible = false, elapsedMs = 1_000L, failed = true))
    }
}
