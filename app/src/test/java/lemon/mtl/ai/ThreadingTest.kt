package lemon.mtl.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadingTest {

    @Test
    fun `high uses the capped core count`() {
        assertEquals(6, Threading.threadsFor(ThreadMode.HIGH, 8))
        assertEquals(6, Threading.threadsFor(ThreadMode.HIGH, 12))
        assertEquals(4, Threading.threadsFor(ThreadMode.HIGH, 4))
    }

    @Test
    fun `medium and low step down`() {
        assertEquals(4, Threading.threadsFor(ThreadMode.MEDIUM, 6))
        assertEquals(2, Threading.threadsFor(ThreadMode.LOW, 6))
        assertEquals(3, Threading.threadsFor(ThreadMode.MEDIUM, 4))
        assertEquals(2, Threading.threadsFor(ThreadMode.LOW, 4))
    }

    @Test
    fun `off is one thread`() {
        assertEquals(1, Threading.threadsFor(ThreadMode.OFF, 8))
        assertEquals(1, Threading.threadsFor(ThreadMode.OFF, 1))
    }

    @Test
    fun `every mode stays within the device`() {
        for (cores in 1..16) {
            for (mode in ThreadMode.values()) {
                val threads = Threading.threadsFor(mode, cores)
                assertTrue("$mode on $cores cores gave $threads", threads in 1..cores)
            }
        }
    }

    @Test
    fun `labels name the thread count`() {
        assertEquals("High · 6 cores", Threading.label(ThreadMode.HIGH, 8))
        assertEquals("Off · 1 core", Threading.label(ThreadMode.OFF, 8))
    }
}
