package lemon.mtl.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun `newer numeric version wins`() {
        assertTrue(UpdateChecker.isNewer("1.10", "1.9"))
        assertTrue(UpdateChecker.isNewer("v1.1", "1.0"))
        assertTrue(UpdateChecker.isNewer("1.0.1", "1.0"))
        assertTrue(UpdateChecker.isNewer("2.0", "1.99"))
    }

    @Test
    fun `same or older is not newer`() {
        assertFalse(UpdateChecker.isNewer("1.0", "1.0"))
        assertFalse(UpdateChecker.isNewer("v1.0", "1.0"))
        assertFalse(UpdateChecker.isNewer("1.9", "1.10"))
        assertFalse(UpdateChecker.isNewer("0.9", "1.0"))
    }

    @Test
    fun `the leading v and a suffix are ignored`() {
        assertTrue(UpdateChecker.isNewer("v1.34", "1.33"))
        assertFalse(UpdateChecker.isNewer("v1.33-beta", "1.33"))
    }
}
