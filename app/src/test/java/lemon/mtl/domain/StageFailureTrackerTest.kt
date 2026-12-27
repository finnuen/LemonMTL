package lemon.mtl.domain

import lemon.mtl.model.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StageFailureTrackerTest {

    @Test
    fun `three consecutive failures give the stage up`() {
        val tracker = StageFailureTracker()
        assertFalse(tracker.failed(Stage.OCR))
        assertFalse(tracker.failed(Stage.OCR))
        assertTrue(tracker.failed(Stage.OCR))
        assertTrue(tracker.isSkipped(Stage.OCR))
        assertEquals(setOf(Stage.OCR), tracker.skipped())
    }

    @Test
    fun `a successful page resets the failure streak`() {
        val tracker = StageFailureTracker()
        tracker.failed(Stage.OCR)
        tracker.failed(Stage.OCR)
        tracker.succeeded(Stage.OCR)
        assertFalse(tracker.failed(Stage.OCR))
        assertFalse(tracker.failed(Stage.OCR))
        assertFalse(tracker.isSkipped(Stage.OCR))
        assertTrue(tracker.failed(Stage.OCR))
    }

    @Test
    fun `stages count independently`() {
        val tracker = StageFailureTracker()
        tracker.failed(Stage.OCR)
        tracker.failed(Stage.OCR)
        tracker.failed(Stage.OCR)
        assertTrue(tracker.isSkipped(Stage.OCR))
        assertFalse(tracker.isSkipped(Stage.TRANSLATION))
        assertFalse(tracker.failed(Stage.TRANSLATION))
        assertEquals(setOf(Stage.OCR), tracker.skipped())
    }

    @Test
    fun `giveUp skips a stage immediately`() {
        val tracker = StageFailureTracker()
        tracker.giveUp(Stage.TRANSLATION)
        assertTrue(tracker.isSkipped(Stage.TRANSLATION))
        assertTrue(tracker.failed(Stage.TRANSLATION))
        assertEquals(setOf(Stage.TRANSLATION), tracker.skipped())
    }

    @Test
    fun `reset clears streaks and given-up stages for Resume`() {
        val tracker = StageFailureTracker()
        tracker.failed(Stage.OCR)
        tracker.failed(Stage.OCR)
        tracker.giveUp(Stage.TRANSLATION)
        tracker.reset()
        assertTrue(tracker.skipped().isEmpty())
        assertFalse(tracker.isSkipped(Stage.TRANSLATION))
        assertFalse(tracker.failed(Stage.OCR))
        assertFalse(tracker.failed(Stage.OCR))
        assertTrue(tracker.failed(Stage.OCR))
    }
}
