package lemon.mtl.data

import lemon.mtl.ai.PipelineLog
import lemon.mtl.domain.HistoryEntry
import lemon.mtl.domain.HistorySnapshot
import lemon.mtl.model.Project
import java.io.File

/**
 * Undo history kept inside the project folder, so undo and redo survive closing
 * Lemon MTL.
 *
 * `<project>/history/index.json` names the entry files in stack order, and
 * `s-<hash>.json.gz` holds one scene each ([HistoryCodec]). Nothing else lives
 * there, so a project with history is still a folder a person can copy by hand,
 * and a project without one has no folder at all.
 *
 * The stored snapshots point at cleanup overlays and masks that are no longer
 * any page's current state. [read] returns those names, so the sweep that runs
 * when a project opens does not delete a file the first undo needs.
 */
class HistoryStore(private val projects: ProjectRepository) {

    data class Stored(
        val snapshot: HistorySnapshot,
        /** Cleanup overlay names the stored snapshots point at. */
        val cleanup: Set<String> = emptySet(),
        /** Mask names the stored snapshots point at. */
        val masks: Set<String> = emptySet(),
    )

    /**
     * Writes the two stacks, newest last, and drops every entry file the index
     * no longer names. An empty snapshot deletes the folder: a project without
     * history should not keep an empty directory behind.
     */
    fun write(project: Project, snapshot: HistorySnapshot) {
        // A project already in Trash must not get a new history folder in
        // Projects; restore() clears the deleting flag before this can run.
        if (projects.isDeleting(project.id)) return
        if (snapshot.isEmpty) {
            clear(project)
            return
        }
        val dir = folder(project).apply { mkdirs() }
        val keep = HashSet<String>()

        fun names(entries: List<HistoryEntry>): List<String> = entries.map { entry ->
            val bytes = HistoryCodec.encode(entry)
            val name = HistoryCodec.name(bytes)
            val file = File(dir, name)
            // A content-addressed name means an existing file already holds
            // exactly these bytes: an undo/redo cycle writes nothing new.
            if (!file.isFile) file.writeBytes(bytes)
            keep += name
            name
        }

        val undo = names(snapshot.undo)
        val redo = names(snapshot.redo)
        writeAtomically(File(dir, HistoryCodec.INDEX), HistoryCodec.encodeIndex(undo, redo))
        dir.listFiles()?.forEach { file ->
            if (file.isFile && isEntryName(file.name) && file.name !in keep) file.delete()
        }
    }

    /**
     * Reads the stacks back. Any entry that is missing, garbled or from another
     * version discards the whole history rather than leaving a gap in the undo
     * timeline - a stack that skips a state undoes something the user never did.
     */
    fun read(project: Project): Stored? {
        val dir = folder(project)
        val indexFile = File(dir, HistoryCodec.INDEX)
        if (!indexFile.isFile) return null
        val index = runCatching { HistoryCodec.decodeIndex(indexFile.readBytes()) }.getOrNull()
        if (index == null) {
            PipelineLog.line("history: ${project.name} has an unreadable index; ignored")
            return null
        }
        val cleanup = HashSet<String>()
        val masks = HashSet<String>()

        fun load(names: List<String>): List<HistoryEntry>? = names.map { name ->
            val file = File(dir, name)
            val entry = if (isEntryName(name) && file.isFile) {
                HistoryCodec.decode(file.readBytes())
            } else {
                null
            }
            if (entry == null) {
                PipelineLog.line("history: ${project.name} entry $name is missing; ignored")
                return null
            }
            entry.project.pages.forEach { page ->
                page.cleanupFile?.let { cleanup += it }
                page.maskFile?.let { masks += it }
            }
            entry
        }

        val undo = load(index.undo) ?: return null
        val redo = load(index.redo) ?: return null
        return Stored(HistorySnapshot(undo, redo), cleanup, masks)
    }

    /**
     * The cleanup and mask names [snapshot] points at.
     *
     * The open sweep keeps a file only when a page or a history entry names it.
     * A stack restored from this session's memory has no folder to read those
     * names from, so it asks here instead.
     */
    fun references(snapshot: HistorySnapshot): Stored {
        val cleanup = HashSet<String>()
        val masks = HashSet<String>()
        (snapshot.undo + snapshot.redo).forEach { entry ->
            entry.project.pages.forEach { page ->
                page.cleanupFile?.let { cleanup += it }
                page.maskFile?.let { masks += it }
            }
        }
        return Stored(snapshot, cleanup, masks)
    }

    /** Deletes what this store wrote, and the folder when it is empty. */
    fun clear(project: Project) = clear(project.id)

    /** The same, for a project that is no longer open (and has no object here). */
    fun clear(projectId: String) {
        // The folder lives in Trash now; leave it (and the history it carries)
        // for a restore, and do not create an empty folder in Projects.
        if (projects.isDeleting(projectId)) return
        val dir = folder(projectId)
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { file ->
            if (file.isFile && (isEntryName(file.name) || file.name == HistoryCodec.INDEX)) {
                file.delete()
            }
        }
        dir.delete()
    }

    private fun folder(project: Project) = folder(project.id)

    private fun folder(projectId: String) = File(projects.directory(projectId), FOLDER)

    private fun isEntryName(name: String): Boolean =
        name.startsWith("s-") && name.endsWith(".json.gz") && '/' !in name && '\\' !in name

    /** A kill mid-write cannot leave a truncated index: it is renamed into place. */
    private fun writeAtomically(file: File, bytes: ByteArray) {
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeBytes(bytes)
        if (!temp.renameTo(file)) {
            file.writeBytes(bytes)
            temp.delete()
        }
    }

    companion object {
        /** The folder inside a project, and the entry prefix inside an archive. */
        const val FOLDER = "history"
    }
}
