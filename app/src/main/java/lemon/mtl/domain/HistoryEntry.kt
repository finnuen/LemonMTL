package lemon.mtl.domain

import kotlinx.serialization.Serializable
import lemon.mtl.model.Project

/**
 * One state the undo stack can return to: the whole scene, plus which text
 * boxes were selected.
 *
 * It is the project value itself rather than a diff, so it serialises exactly
 * as the scene does. That is what lets history be written into the project
 * folder, read back on open, and carried in an exported project archive.
 */
@Serializable
data class HistoryEntry(
    val project: Project,
    val selected: List<String> = emptyList(),
)

/** A project's two stacks, in the order they were recorded (oldest first). */
data class HistorySnapshot(
    val undo: List<HistoryEntry> = emptyList(),
    val redo: List<HistoryEntry> = emptyList(),
) {
    val isEmpty: Boolean get() = undo.isEmpty() && redo.isEmpty()
}
