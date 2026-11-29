package lemon.mtl.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class CredentialTest {

    @Test
    fun `a key pasted with a line break is joined`() {
        // What a console copy does when the key wrapped: the CR survives the
        // single-line field and HttpURLConnection rejects the header.
        assertEquals("oc_sk_abc", "oc_sk_\r\nabc".cleanCredential())
    }

    @Test
    fun `outer spaces and tabs go`() {
        assertEquals("oc_sk_abc", " \t oc_sk_abc \n".cleanCredential())
    }

    @Test
    fun `a clean key is unchanged`() {
        assertEquals("oc_sk_example_123", "oc_sk_example_123".cleanCredential())
    }

    @Test
    fun `a key is never silently emptied`() {
        // Sanitising must not turn an ordinary key into an empty string.
        assertEquals("sk-proj-1234_abcd", "sk-proj-1234_abcd".cleanCredential())
    }
}
