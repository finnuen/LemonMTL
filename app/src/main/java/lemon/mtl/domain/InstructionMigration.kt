package lemon.mtl.domain

/** What the first-grant guidance copy should do (1.230). */
enum class InstructionMigrationAction {
    /** The migration already ran; do nothing. */
    NONE,

    /** The folder has been in use without a marker; mark it done, copy nothing. */
    MARK_DONE,

    /** Copy the private profiles that the public folder lacks. */
    COPY,
}

/**
 * The state machine behind the first-grant guidance copy (1.230).
 *
 * - [done] wins: a completed migration is never repeated, so a rename or a
 *   delete is not undone by a stale private copy.
 * - [migrating] means a pass started and did not finish; retry the missing
 *   files.
 * - No markers with public profiles means the folder has been in use (an
 *   install that predates the marker); mark it done rather than copy the stale
 *   private files.
 * - No markers and an empty folder is the first grant: copy.
 */
fun instructionMigrationAction(
    done: Boolean,
    migrating: Boolean,
    publicProfiles: Int,
): InstructionMigrationAction = when {
    done -> InstructionMigrationAction.NONE
    migrating -> InstructionMigrationAction.COPY
    publicProfiles > 0 -> InstructionMigrationAction.MARK_DONE
    else -> InstructionMigrationAction.COPY
}
