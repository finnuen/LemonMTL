package lemon.mtl.vm

import lemon.mtl.model.ActivityEntry
import lemon.mtl.model.ActivityState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Undo and redo are refused while anything is writing (1.528).
 *
 * The reason is not a stale view: `undo()` restores a snapshot taken **before**
 * a job began and calls `saveNow()`, which writes that older scene over the
 * pages the job has just stored. So the gate is "any job", not "a run".
 */
class UndoBusyTest {

    private fun state(
        undo: Int = 1,
        redo: Int = 0,
        activity: List<ActivityEntry> = emptyList(),
        running: Boolean = false,
        backgroundRun: Boolean = false,
    ) = UiState(
        undoDepth = undo,
        redoDepth = redo,
        activity = activity,
        running = running,
        backgroundRun = backgroundRun,
    )

    private fun entry(state: ActivityState) =
        ActivityEntry(id = "a1", title = "job", state = state)

    @Test
    fun `an idle app offers undo`() {
        val idle = state()
        assertFalse(idle.busy)
        assertTrue(idle.canUndo)
    }

    @Test
    fun `a running job blocks undo and redo`() {
        val busy = state(redo = 1, activity = listOf(entry(ActivityState.RUNNING)))
        assertTrue(busy.busy)
        assertFalse(busy.canUndo)
        assertFalse(busy.canRedo)
    }

    @Test
    fun `a queued job blocks too, because it writes within a frame`() {
        assertTrue(state(activity = listOf(entry(ActivityState.QUEUED))).busy)
    }

    @Test
    fun `a paused run blocks, since resume is one tap away`() {
        assertTrue(state(activity = listOf(entry(ActivityState.PAUSED))).busy)
    }

    @Test
    fun `a finished job does not block`() {
        val done = state(
            activity = listOf(
                entry(ActivityState.DONE),
                entry(ActivityState.FAILED),
                entry(ActivityState.STOPPED),
            ),
        )
        assertFalse(done.busy)
        assertTrue(done.canUndo)
    }

    @Test
    fun `a local run and a detached run both block`() {
        assertTrue(state(running = true).busy)
        assertTrue(state(backgroundRun = true).busy)
    }

    @Test
    fun `a job blocks undo even when the history is empty`() {
        // Nothing to undo either way; this pins that the two reasons are
        // independent, so a later change cannot make the arrow appear because
        // one of them was dropped.
        val empty = state(undo = 0, activity = listOf(entry(ActivityState.RUNNING)))
        assertFalse(empty.canUndo)
        assertFalse(state(undo = 0).canUndo)
    }
}
