package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The first-grant guidance copy state (1.230): done wins, an unfinished pass is
 * retried, and an install that already used the folder is not re-copied.
 */
class InstructionMigrationTest {

    @Test
    fun `a completed migration does nothing`() {
        assertEquals(
            InstructionMigrationAction.NONE,
            instructionMigrationAction(done = true, migrating = true, publicProfiles = 0),
        )
        assertEquals(
            InstructionMigrationAction.NONE,
            instructionMigrationAction(done = true, migrating = false, publicProfiles = 3),
        )
    }

    @Test
    fun `an unfinished pass is retried`() {
        assertEquals(
            InstructionMigrationAction.COPY,
            instructionMigrationAction(done = false, migrating = true, publicProfiles = 2),
        )
    }

    @Test
    fun `an install already using the folder is marked done`() {
        assertEquals(
            InstructionMigrationAction.MARK_DONE,
            instructionMigrationAction(done = false, migrating = false, publicProfiles = 2),
        )
    }

    @Test
    fun `an empty folder is the first grant`() {
        assertEquals(
            InstructionMigrationAction.COPY,
            instructionMigrationAction(done = false, migrating = false, publicProfiles = 0),
        )
    }
}
