package lemon.mtl.data

import lemon.mtl.ai.PipelineLog
import lemon.mtl.domain.HistoryEntry
import lemon.mtl.domain.HistorySnapshot
import lemon.mtl.model.Project
import java.io.File
import java.util.Locale

/**
 * Undo history kept inside the project folder, so undo and redo survive closing
 * Lemon MTL.
 *
 * `<project>/history/index.json` names the entry files in stack order and the
 * current-scene snapshot, and `s-<hash>.json.gz` holds one scene each
 * ([HistoryCodec]). Nothing else lives there, so a project with history is
 * still a folder a person can copy by hand, and a project without one has no
 * folder at all.
 *
 * The stack snapshots point at cleanup overlays, masks and page images that
 * are no longer any page's current state. [read] returns those names, so the
 * sweep that runs when a project opens does not delete a file the first undo
 * needs. The current-scene snapshot is kept for [latestScene] recovery (1.551).
 */
class HistoryStore(private val projects: ProjectRepository) {

    data class Stored(
        val snapshot: HistorySnapshot,
        /** Cleanup overlay names the stored snapshots point at. */
        val cleanup: Set<String> = emptySet(),
        /** Mask names the stored snapshots point at. */
        val masks: Set<String> = emptySet(),
        /** Page image names the stored snapshots point at (1.543). */
        val images: Set<String> = emptySet(),
    )

    /** True when the project folder already has a saved history index (1.549). */
    fun hasHistory(project: Project): Boolean = File(folder(project), HistoryCodec.INDEX).isFile

    /**
     * Writes the two stacks, newest last, and the current scene itself as
     * `index.current` (1.551), and drops every entry file the index no longer
     * names. An empty snapshot deletes the folder: a project without history
     * should not keep an empty directory behind.
     */
    @Synchronized
    fun write(project: Project, snapshot: HistorySnapshot): Boolean {
        // A project already in Trash must not get a new history folder in
        // Projects; restore() clears the deleting flag before this can run.
        if (projects.isDeleting(project.id)) return false
        if (snapshot.isEmpty) {
            val cleared = clear(project)
            if (!cleared) {
                PipelineLog.line("history: could not clear ${project.name}")
            }
            return cleared
        }
        val dir = folder(project).apply { mkdirs() }
        val keep = HashSet<String>()

        fun names(entries: List<HistoryEntry>): List<String> = entries.map { entry ->
            val bytes = HistoryCodec.encode(entry)
            val name = HistoryCodec.name(bytes)
            val file = File(dir, name)
            // The name is the hash of the bytes, so a same-named file should
            // already hold them. A kill mid-write can leave the right name with
            // a short body; it is rewritten rather than trusted for ever.
            if (!file.isFile || file.length() != bytes.size.toLong()) {
                writeAtomically(file, bytes)
            }
            keep += name
            name
        }

        val undo = names(snapshot.undo)
        val redo = names(snapshot.redo)
        // Also keep the current scene itself, so losing project.json recovers
        // the latest state rather than the pre-edit undo entry (1.551).
        val currentEntry = HistoryEntry(project, emptyList())
        val currentBytes = HistoryCodec.encode(currentEntry)
        val currentName = HistoryCodec.name(currentBytes)
        val currentFile = File(dir, currentName)
        if (!currentFile.isFile || currentFile.length() != currentBytes.size.toLong()) {
            writeAtomically(currentFile, currentBytes)
        }
        keep += currentName
        writeAtomically(
            File(dir, HistoryCodec.INDEX),
            HistoryCodec.encodeIndex(undo, redo, currentName),
        )
        dir.listFiles()?.forEach { file ->
            if (file.isFile && isEntryName(file.name) && file.name !in keep) file.delete()
        }
        return true
    }

    /**
     * Rewrites every stored entry (including the current snapshot) under a new
     * project id/name after recovery or a restore rename (1.551, 1.552). When an
     * entry is unreadable or belongs to another project, the history is dropped
     * rather than left under stale ids or names, and false is returned (1.552).
     */
    @Synchronized
    fun reassignProject(projectDir: File, fromId: String, toId: String, newName: String): Boolean {
        val dir = File(projectDir, FOLDER)
        val indexFile = File(dir, HistoryCodec.INDEX)
        if (!indexFile.isFile) return true
        fun drop(): Boolean {
            runCatching { dir.deleteRecursively() }
            return false
        }
        val index = runCatching { HistoryCodec.decodeIndex(indexFile.readBytes()) }.getOrNull() ?: return drop()
        val oldNames = index.undo + index.redo + listOfNotNull(index.current)
        if (oldNames.isEmpty()) return true
        val decoded = HashMap<String, HistoryEntry>()
        for (name in oldNames) {
            val file = File(dir, name)
            if (!isEntryName(name) || !file.isFile || file.length() > MAX_ENTRY_BYTES) return drop()
            val entry = HistoryCodec.decode(file.readBytes()) ?: return drop()
            if (entry.project.id != fromId) return drop()
            decoded[name] = entry
        }
        val encoded = HashMap<String, Pair<ByteArray, String>>()
        for ((name, entry) in decoded) {
            val updated = entry.copy(project = entry.project.copy(id = toId, name = newName))
            val bytes = HistoryCodec.encode(updated)
            encoded[name] = bytes to HistoryCodec.name(bytes)
        }
        val newUndo = index.undo.map { encoded.getValue(it).second }
        val newRedo = index.redo.map { encoded.getValue(it).second }
        val newCurrent = index.current?.let { encoded.getValue(it).second }
        encoded.values.forEach { (bytes, name) ->
            val file = File(dir, name)
            if (!file.isFile || file.length() != bytes.size.toLong()) writeAtomically(file, bytes)
        }
        writeAtomically(File(dir, HistoryCodec.INDEX), HistoryCodec.encodeIndex(newUndo, newRedo, newCurrent))
        val keep = (newUndo + newRedo + listOfNotNull(newCurrent)).toSet()
        dir.listFiles()?.forEach { file ->
            if (file.isFile && isEntryName(file.name) && file.name !in keep) file.delete()
        }
        return true
    }

    /**
     * Reads the stacks back. Any entry that is missing, garbled or from another
     * version discards the whole history rather than leaving a gap in the undo
     * timeline - a stack that skips a state undoes something the user never did.
     * The `current` snapshot is only for [latestScene] and is not read here.
     */
    @Synchronized
    fun read(project: Project): Stored? {
        val dir = folder(project)
        val indexFile = File(dir, HistoryCodec.INDEX)
        if (!indexFile.isFile) return null
        if (indexFile.length() > MAX_INDEX_BYTES) {
            PipelineLog.line("history: ${project.name} index is too large; ignored")
            return null
        }
        val index = runCatching { HistoryCodec.decodeIndex(indexFile.readBytes()) }.getOrNull()
        if (index == null) {
            PipelineLog.line("history: ${project.name} has an unreadable index; ignored")
            return null
        }
        val cleanup = HashSet<String>()
        val masks = HashSet<String>()
        val images = HashSet<String>()

        fun load(names: List<String>): List<HistoryEntry>? = names.map { name ->
            val file = File(dir, name)
            val entry = if (
                isEntryName(name) && file.isFile && file.length() <= MAX_ENTRY_BYTES
            ) {
                HistoryCodec.decode(file.readBytes())?.let { sanitize(it, project.id) }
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
                images += page.imageFile
            }
            entry
        }

        val undo = load(index.undo) ?: return null
        val redo = load(index.redo) ?: return null
        return Stored(HistorySnapshot(undo, redo), cleanup, masks, images)
    }

    /**
     * The newest scene a project folder's history holds, for recovering a
     * project whose `project.json` was deleted (1.525). Since 1.551 [write]
     * stores the current scene itself as `index.current`; it is returned first.
     * An older folder without that entry falls back to the newest undo entry
     * (the state before the latest edit) and then redo entries. Entries are
     * read with the same caps and file-name checks as [read], and an unsafe one
     * is skipped rather than trusted.
     */
    @Synchronized
    fun latestScene(dir: File): Project? {
        val indexFile = File(dir, HistoryCodec.INDEX)
        if (!indexFile.isFile || indexFile.length() > MAX_INDEX_BYTES) return null
        val index = runCatching { HistoryCodec.decodeIndex(indexFile.readBytes()) }.getOrNull()
            ?: return null
        // The current scene snapshot is the exact state at the last save; try
        // it before the undo/redo history (1.551).
        fun loadScene(name: String?): Project? {
            if (name == null || !isEntryName(name)) return null
            val file = File(dir, name)
            if (!file.isFile || file.length() > MAX_ENTRY_BYTES) return null
            val entry = HistoryCodec.decode(file.readBytes()) ?: return null
            val project = entry.project
            val unsafe = project.pages.any { page ->
                !SceneFiles.isSafePageId(page.id) ||
                    !SceneFiles.isSafe(page.imageFile) ||
                    page.cleanupFile?.let { !SceneFiles.isSafe(it) } == true ||
                    page.maskFile?.let { !SceneFiles.isSafe(it) } == true
            }
            if (unsafe) return null
            return project.copy(
                pages = project.pages.map { page ->
                    page.copy(
                        width = SceneFiles.clampEdge(page.width),
                        height = SceneFiles.clampEdge(page.height),
                    )
                },
            )
        }
        loadScene(index.current)?.let { return it }
        for (name in index.undo.asReversed() + index.redo) {
            loadScene(name)?.let { return it }
        }
        return null
    }

    /**
     * The cleanup, mask and page image names [snapshot] points at.
     *
     * The open sweep keeps a file only when a page or a history entry names it.
     * A stack restored from this session's memory has no folder to read those
     * names from, so it asks here instead.
     */
    fun references(snapshot: HistorySnapshot): Stored {
        val cleanup = HashSet<String>()
        val masks = HashSet<String>()
        val images = HashSet<String>()
        (snapshot.undo + snapshot.redo).forEach { entry ->
            entry.project.pages.forEach { page ->
                page.cleanupFile?.let { cleanup += it }
                page.maskFile?.let { masks += it }
                images += page.imageFile
            }
        }
        return Stored(snapshot, cleanup, masks, images)
    }

    /** True when any stored scene entry names [profile] as a primary or secondary slot (1.551). */
    @Synchronized
    fun referencesProfile(projectDir: File, profile: String): Boolean {
        if (profile.isBlank()) return false
        val dir = File(projectDir, FOLDER)
        val indexFile = File(dir, HistoryCodec.INDEX)
        if (!indexFile.isFile || indexFile.length() > MAX_INDEX_BYTES) return false
        val index = runCatching { HistoryCodec.decodeIndex(indexFile.readBytes()) }.getOrNull() ?: return false
        val target = SceneSplit.profileFileName(profile).lowercase(Locale.ROOT)
        if (target.isEmpty()) return false
        fun matches(field: String): Boolean =
            field.isNotBlank() && SceneSplit.profileFileName(field).lowercase(Locale.ROOT) == target
        val names = index.undo + index.redo + listOfNotNull(index.current)
        for (name in names) {
            if (!isEntryName(name)) continue
            val file = File(dir, name)
            if (!file.isFile || file.length() > MAX_ENTRY_BYTES) continue
            val project = HistoryCodec.decode(file.readBytes())?.project ?: continue
            if (matches(project.run.instructionsProfile) || matches(project.run.instructionsProfile2)) {
                return true
            }
        }
        return false
    }

    /** Deletes what this store wrote, and the folder when it is empty. */
    fun clear(project: Project): Boolean = clear(project.id)

    /**
     * The same, for a project that is no longer open (and has no object here).
     * Returns false when any history file or the index could not be removed.
     */
    @Synchronized
    fun clear(projectId: String): Boolean {
        // The folder lives in Trash now; leave it (and the history it carries)
        // for a restore, and do not create an empty folder in Projects.
        if (projects.isDeleting(projectId)) return true
        val dir = folder(projectId)
        if (!dir.exists()) return true
        if (!dir.isDirectory) return false
        val files = dir.listFiles() ?: return false
        var removed = true
        for (file in files) {
            if (file.isFile && (isEntryName(file.name) || file.name == HistoryCodec.INDEX)) {
                if (!file.delete() && file.exists()) removed = false
            }
        }
        if (removed) dir.delete()
        val indexGone = !File(dir, HistoryCodec.INDEX).exists()
        val entriesGone = if (!dir.exists()) {
            true
        } else {
            dir.listFiles()?.none { it.isFile && isEntryName(it.name) } == true
        }
        return removed && indexGone && entriesGone
    }

    private fun folder(project: Project) = folder(project.id)

    private fun folder(projectId: String) = File(projects.directory(projectId), FOLDER)

    private fun isEntryName(name: String): Boolean =
        name.startsWith("s-") && name.endsWith(".json.gz") && '/' !in name && '\\' !in name

    /**
     * A history entry is a whole project snapshot and comes from a file on
     * shared storage: it must name only files inside the project and must not
     * carry a page size the canvas would allocate gigabytes for. An entry from
     * another project id would make Undo adopt that project and save into its
     * folder, so it is rejected too.
     */
    private fun sanitize(entry: HistoryEntry, projectId: String): HistoryEntry? {
        val project = entry.project
        if (project.id != projectId) return null
        val unsafe = project.pages.any { page ->
            !SceneFiles.isSafePageId(page.id) ||
                !SceneFiles.isSafe(page.imageFile) ||
                page.cleanupFile?.let { !SceneFiles.isSafe(it) } == true ||
                page.maskFile?.let { !SceneFiles.isSafe(it) } == true
        }
        if (unsafe) return null
        val pages = project.pages.map { page ->
            page.copy(
                width = SceneFiles.clampEdge(page.width),
                height = SceneFiles.clampEdge(page.height),
            )
        }
        return entry.copy(project = project.copy(pages = pages))
    }

    /** A kill mid-write cannot leave a truncated index: it is renamed into place. */
    private fun writeAtomically(file: File, bytes: ByteArray) {
        replaceFile(file, bytes)
    }

    companion object {
        /** The folder inside a project, and the entry prefix inside an archive. */
        const val FOLDER = "history"

        /** A hand-edited or corrupt history file bigger than this is not read. */
        private const val MAX_INDEX_BYTES = 1L * 1024 * 1024
        private const val MAX_ENTRY_BYTES = 32L * 1024 * 1024
    }
}
