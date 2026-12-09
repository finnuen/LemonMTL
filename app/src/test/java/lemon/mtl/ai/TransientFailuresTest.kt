package lemon.mtl.ai

import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransientFailuresTest {

    @Test
    fun `a broken connection is worth another try`() {
        assertTrue(isTransientTranslationFailure(IOException("Software caused connection abort")))
        assertTrue(isTransientTranslationFailure(SocketTimeoutException("Read timed out")))
        assertTrue(isTransientTranslationFailure(IOException("Connection reset")))
    }

    @Test
    fun `a provider asking for a moment is worth another try`() {
        assertTrue(isTransientTranslationFailure(IllegalStateException("429 rate limited")))
        assertTrue(isTransientTranslationFailure(IllegalStateException("503 simulated outage")))
        assertTrue(isTransientTranslationFailure(IllegalStateException("500 internal")))
        assertTrue(isTransientTranslationFailure(IllegalStateException("408 Request Timeout")))
    }

    @Test
    fun `a request the provider rejected is not`() {
        assertFalse(isTransientTranslationFailure(IllegalStateException("400 bad request")))
        assertFalse(isTransientTranslationFailure(IllegalStateException("401 invalid key")))
        assertFalse(isTransientTranslationFailure(IllegalStateException("404 model not found")))
        assertFalse(isTransientTranslationFailure(IllegalStateException("no code in here")))
        assertFalse(isTransientTranslationFailure(IllegalStateException()))
    }

    @Test
    fun `a provider-wide failure is not skipped per page`() {
        assertTrue(isProviderWideTranslationFailure(IllegalStateException("401 invalid key")))
        assertTrue(isProviderWideTranslationFailure(IllegalStateException("403 forbidden")))
        assertTrue(isProviderWideTranslationFailure(IllegalStateException("404 model not found")))
        assertFalse(isProviderWideTranslationFailure(IllegalStateException("400 bad request")))
        assertFalse(isProviderWideTranslationFailure(IOException("connection reset")))
    }
}
