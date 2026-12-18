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

    /**
     * The stacks restricted to [pageIds], for an archive that carries only part
     * of the project: a snapshot of a page the archive does not contain would
     * import as a page with no artwork. An entry left with no page is dropped.
     */
    /**
     * The steps after [entry] is appended as a new edit: the existing undo
     * stack plus the pre-edit scene, capped to [limit], and the redo stack
     * cleared because this is a new branch (1.447).
     */
    fun withUndo(entry: HistoryEntry, limit: Int): HistorySnapshot =
        HistorySnapshot(undo = (undo + entry).takeLast(limit), redo = emptyList())

    fun within(pageIds: Set<String>): HistorySnapshot = HistorySnapshot(
        undo = undo.mapNotNull { it.within(pageIds) },
        redo = redo.mapNotNull { it.within(pageIds) },
    )

    private fun HistoryEntry.within(pageIds: Set<String>): HistoryEntry? {
        val pages = project.pages.filter { it.id in pageIds }
        if (pages.isEmpty()) return null
        val layers = pages.flatMapTo(HashSet()) { page -> page.text.map { it.id } }
        return copy(
            project = project.copy(pages = pages),
            selected = selected.filter { it in layers },
        )
    }
}
