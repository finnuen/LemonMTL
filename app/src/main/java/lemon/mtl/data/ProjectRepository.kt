package lemon.mtl.data

import lemon.mtl.domain.literalText
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.provider.MediaStore
import android.util.LruCache
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import lemon.mtl.model.Page
import lemon.mtl.model.ProjectGroup
import lemon.mtl.ai.PipelineLog
import lemon.mtl.domain.InstructionMigrationAction
import lemon.mtl.domain.NaturalOrder
import lemon.mtl.domain.StageMerge
import lemon.mtl.domain.groupLanguageSummary
import lemon.mtl.domain.instructionMigrationAction
import lemon.mtl.domain.uniqueName
import lemon.mtl.domain.wordCount
import lemon.mtl.model.Project
import lemon.mtl.model.RunChoices
import lemon.mtl.model.resolveLanguages
import lemon.mtl.model.Stage
import lemon.mtl.model.TextLayer
import lemon.mtl.model.newId
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Resolves the distinct target languages of a group entry for display. */
private fun groupLanguageSummaryOf(
    languages: List<ProjectRepository.GroupLanguage>,
    defaultSource: String,
    defaultTarget: String,
): String = groupLanguageSummary(
    languages.map { item ->
        resolveLanguages(item.chosen, "", item.targetLanguage, defaultSource, defaultTarget).second
    },
)

/**
 * Projects live in phone storage under `Lemon MTL/Projects/<Project Name>/`, or
 * inside a one-level group folder at `Projects/<group>/<Project Name>/` whose
 * `.group.json` holds the group's `translated`, `createdAt` and `lastUsedAt`
 * (1.480):
 *   project.json            the editable scene
 *   pages/<file>            imported artwork
 *   cleanup/<pageId>-<t>.png inpainting overlay
 *   masks/<pageId>-<t>.png  the fill's text mask
 *
 * That folder is plain files, is visible to a file manager, and survives
 * uninstalling the app. Writing there needs "All files access" on Android 11+;
 * until it is granted (or on an older phone without the storage permission) the
 * app falls back to the private folder it used before and migrates everything
 * the first time access is available.
 *
 * The folder is named after the project, so renaming a project renames its
 * folder; a clash gets " (2)". Names are unique within the project's parent
 * folder, so the same name can exist in different groups.
 */
class ProjectRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    /** project id -> folder, so renames and saves do not rescan the tree. */
    private val folders = ConcurrentHashMap<String, File>()

    /**
     * Projects whose folder is being (or has been) moved to Trash or Archived.
     * A run that was cancelled a moment ago may still deliver a page save; that
     * save must not resolve a fresh folder and recreate the project after the
     * move. [restore] and [restoreArchived] remove the id again.
     */
    private val deleting = ConcurrentHashMap.newKeySet<String>()

    /** True while a project's folder is moving out of Projects, or after it has. */
    fun isDeleting(projectId: String): Boolean = projectId in deleting

    @Volatile
    private var migrated = false

    /** One guidance copy attempt per process unless the window's Retry asks again (1.230). */
    @Volatile
    private var migrationAttempted = false

    /** Serializes the guidance copy; it sleeps between retries (1.230). */
    private val migrationLock = Any()

    @Volatile
    private var straysMoved = false

    /** The trash tree whose legacy layout was already migrated (1.222). */
    @Volatile
    private var trashLayoutRoot: String? = null

    @Volatile
    private var noMediaEnsured = false

    /** The project folder shown read-only from Archived or the Recycle bin (1.490). */
    @Volatile
    private var readOnlyFolder: Pair<String, File>? = null

    private val imageCache = object : LruCache<String, Bitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    @Serializable
    private data class GroupMeta(
        val translated: Boolean = false,
        val createdAt: Long = 0L,
        val lastUsedAt: Long = 0L,
        /** Child project folder name -> when it was moved into an archived group (1.492). */
        val childArchivedAt: Map<String, Long> = emptyMap(),
    )

    private fun isProjectFolder(dir: File): Boolean = File(dir, "project.json").isFile

    private fun isGroupFolder(dir: File): Boolean =
        dir.isDirectory && !isProjectFolder(dir) &&
            (File(dir, GROUP_META).isFile ||
                dir.listFiles()?.any { it.isDirectory && isProjectFolder(it) } == true)

    private fun groupMetaFile(dir: File): File = File(dir, GROUP_META)

    private fun readGroupMeta(dir: File): GroupMeta {
        val modified = dir.lastModified()
        val fallback = GroupMeta(
            createdAt = modified,
            lastUsedAt = modified,
        )
        val file = groupMetaFile(dir)
        if (!file.isFile) return fallback
        return runCatching {
            json.decodeFromString(GroupMeta.serializer(), file.readText().removePrefix("\uFEFF"))
        }.getOrNull()?.let { meta ->
            meta.copy(
                createdAt = meta.createdAt.takeIf { it > 0 } ?: fallback.createdAt,
                lastUsedAt = meta.lastUsedAt.takeIf { it > 0 } ?: meta.createdAt.takeIf { it > 0 } ?: fallback.lastUsedAt,
            )
        } ?: fallback
    }

    private fun writeGroupMeta(dir: File, meta: GroupMeta) {
        dir.mkdirs()
        replaceFile(
            groupMetaFile(dir),
            json.encodeToString(GroupMeta.serializer(), meta).toByteArray(),
        )
    }

    /** A trashed or archived group folder's original name (its folder name without the stamp). */
    private fun groupNameOf(dir: File): String =
        dir.name.replace(TRASH_STAMP, "").trim().ifBlank { dir.name }

    private fun childProjects(dir: File): List<Project> =
        dir.listFiles()
            ?.filter { it.isDirectory && isProjectFolder(it) }
            ?.mapNotNull { read(it) }
            .orEmpty()

    /** All root project folders, then direct child projects of one-level groups. */
    private fun allProjectDirs(): List<File> = buildList {
        root().listFiles()?.filter { it.isDirectory }?.forEach { dir ->
            if (isProjectFolder(dir)) {
                add(dir)
            } else if (isGroupFolder(dir)) {
                dir.listFiles()
                    ?.filter { it.isDirectory && isProjectFolder(it) }
                    ?.let(::addAll)
            }
        }
    }

    /** Ungrouped projects only; groups live beside these in Projects. */
    fun rootProjects(): List<Project> = root().listFiles()
        ?.filter { it.isDirectory && isProjectFolder(it) }
        ?.mapNotNull { read(it) }
        ?.distinctBy { it.id }
        ?.sortedByDescending { it.createdAt }
        ?: emptyList()

    fun projectsInGroup(name: String): List<Project> =
        groupDirectory(name)?.let { dir -> childProjects(dir).distinctBy { it.id }.sortedByDescending { it.createdAt } }
            ?: emptyList()

    fun groups(): List<ProjectGroup> = root().listFiles()
        ?.filter { isGroupFolder(it) }
        ?.mapNotNull { dir ->
            val meta = readGroupMeta(dir)
            val projects = childProjects(dir).distinctBy { it.id }
            ProjectGroup(
                folder = dir,
                name = dir.name,
                translated = meta.translated,
                createdAt = meta.createdAt,
                lastUsedAt = meta.lastUsedAt,
                projectIds = projects.map { it.id },
                pages = projects.sumOf { it.pages.size },
            )
        }
        ?.sortedByDescending { it.createdAt }
        ?: emptyList()

    fun groupOf(projectId: String): String? {
        val dir = folders[projectId]?.takeIf { it.isDirectory } ?: run { scan(); folders[projectId] }
            ?: return null
        val parent = dir.parentFile ?: return null
        return if (parent.parentFile?.absolutePath == root().absolutePath) parent.name else null
    }

    private fun groupDirectory(name: String): File? =
        root().listFiles()?.firstOrNull { isGroupFolder(it) && it.name == name }

    fun createGroup(name: String): ProjectGroup? = synchronized(this) {
        val clean = safeName(name)
        val dir = uniqueFolder(root(), clean)
        val now = System.currentTimeMillis()
        writeGroupMeta(dir, GroupMeta(translated = false, createdAt = now, lastUsedAt = now))
        groups().firstOrNull { it.folder.absolutePath == dir.absolutePath }
    }

    fun setGroupTranslated(name: String, translated: Boolean): Boolean = synchronized(this) {
        val dir = groupDirectory(name) ?: return@synchronized false
        val meta = readGroupMeta(dir)
        writeGroupMeta(dir, meta.copy(translated = translated))
        true
    }

    /**
     * A folder in `Projects/` that is not a project yet, as the Adopt window
     * lists it: the images it holds itself (they would become one project) and
     * its subfolders that hold images (each one more project, inside a group
     * named after it).
     */
    data class Adoptable(
        val folder: File,
        val name: String,
        val pages: Int,
        val children: List<File>,
        /** The group the folder already sits in, when it is not at the root. */
        val group: String? = null,
    ) {
        val isGroup: Boolean get() = children.isNotEmpty()
    }

    /** What one Adopt import did: projects and groups added, images left behind. */
    data class AdoptResult(
        val projects: Int,
        val groups: Int,
        /** Images a failed move could not take out of their old folder. */
        val stranded: Int = 0,
    )

    /**
     * The folders waiting to be adopted: direct children of `Projects/` that
     * are neither projects nor groups - what a folder copied in by a file
     * manager looks like - and image folders kept inside an existing group,
     * which adopt in place. Images inside a nested project are not counted:
     * only what the folder holds itself.
     */
    fun strays(): List<Adoptable> {
        val entries = ArrayList<Adoptable>()
        root().listFiles()
            ?.filter { it.isDirectory && !isProjectFolder(it) && !isGroupFolder(it) }
            ?.sortedBy { NaturalOrder.key(it.name) }
            ?.forEach { dir -> adoptable(dir)?.let(entries::add) }
        groups().sortedBy { NaturalOrder.key(it.name) }.forEach { group ->
            group.folder.listFiles()
                ?.filter { it.isDirectory && !isProjectFolder(it) }
                ?.sortedBy { NaturalOrder.key(it.name) }
                ?.forEach { dir ->
                    // Inside a group only image folders are adoptable: a nested
                    // group is not allowed, so subfolders of a subfolder are not.
                    val pages = imageFiles(dir).size
                    if (pages > 0) {
                        entries += Adoptable(dir, dir.name, pages, emptyList(), group.name)
                    }
                }
        }
        return entries
    }

    /** One candidate folder: its own images and the subfolders that could be projects. */
    private fun adoptable(dir: File): Adoptable? {
        val children = dir.listFiles()
            ?.filter { it.isDirectory && imageFiles(it).isNotEmpty() }
            ?.sortedBy { NaturalOrder.key(it.name) }
            .orEmpty()
        val pages = imageFiles(dir).size
        return if (pages == 0 && children.isEmpty()) {
            null
        } else {
            Adoptable(dir, dir.name, pages, children)
        }
    }

    private fun imageFiles(dir: File): List<File> = dir.listFiles()
        ?.filter { it.isFile && it.extension.lowercase() in SceneFiles.IMAGE_EXTENSIONS }
        ?.sortedBy { NaturalOrder.key(it.name) }
        .orEmpty()

    /**
     * Takes [entry] as a project, or as a group when it holds subfolders of
     * images: the group keeps the folder's name, every subfolder becomes a
     * project inside it, and the folder's own images become one more project
     * named after it. Nothing is duplicated - the images are moved, by a copy
     * and delete only when a rename across volumes fails - and folders move
     * only when a group of that name already exists elsewhere. [AdoptResult]
     * counts what was adopted and how many images a failed move left behind.
     */
    fun adopt(entry: Adoptable, targetLanguage: String): AdoptResult = synchronized(this) {
        var projectsAdded = 0
        var groupsAdded = 0
        var stranded = 0
        if (entry.group != null) {
            // Already inside its group: only the project metadata is missing.
            if (adoptImages(entry.folder, entry.folder.name, targetLanguage) != null) projectsAdded++
            imageCache.evictAll()
            return@synchronized AdoptResult(projectsAdded, groupsAdded)
        }
        if (entry.children.isEmpty()) {
            if (adoptImages(entry.folder, entry.folder.name, targetLanguage) != null) projectsAdded++
            return@synchronized AdoptResult(projectsAdded, groupsAdded)
        }
        var groupDir = groupDirectory(entry.name)
        if (groupDir == null) {
            groupDir = entry.folder
            if (!File(groupDir, GROUP_META).isFile) {
                val now = System.currentTimeMillis()
                writeGroupMeta(
                    groupDir,
                    GroupMeta(
                        translated = false,
                        createdAt = groupDir.lastModified().takeIf { it > 0 } ?: now,
                        lastUsedAt = now,
                    ),
                )
            }
            groupsAdded++
        }
        for (child in entry.children) {
            val target = if (child.parentFile?.absolutePath == groupDir.absolutePath) {
                child
            } else {
                val moved = uniqueFolder(groupDir, child.name)
                if (!moveFolder(child, moved)) continue
                moved
            }
            if (adoptImages(target, target.name, targetLanguage) != null) projectsAdded++
        }
        if (entry.pages > 0) {
            // The container's own images need a folder of their own inside the group.
            val folder = uniqueFolder(groupDir, entry.name)
            folder.mkdirs()
            for (image in imageFiles(entry.folder)) {
                if (!moveFile(image, File(folder, image.name))) stranded++
            }
            if (adoptImages(folder, folder.name, targetLanguage) != null) projectsAdded++
        }
        imageCache.evictAll()
        AdoptResult(projectsAdded, groupsAdded, stranded)
    }

    /** Moves one file, falling back to copy + delete across volumes. */
    private fun moveFile(from: File, to: File): Boolean =
        from.renameTo(to) || runCatching {
            from.copyTo(to, overwrite = true)
            from.delete()
        }.getOrDefault(false)

    /**
     * One folder of images becomes a project in place: its files are the pages,
     * nothing is copied, and `project.json` is the only file written.
     */
    private fun adoptImages(folder: File, name: String, targetLanguage: String): Project? {
        val images = imageFiles(folder)
        if (images.isEmpty()) return null
        val pages = images.mapIndexedNotNull { index, file ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@mapIndexedNotNull null
            Page(
                id = newId("pg"),
                label = file.name.substringBeforeLast('.').ifBlank { "Page ${index + 1}" },
                imageFile = file.name,
                width = SceneFiles.clampEdge(bounds.outWidth),
                height = SceneFiles.clampEdge(bounds.outHeight),
            )
        }
        if (pages.isEmpty()) return null
        val now = System.currentTimeMillis()
        val project = Project(
            id = newId("p"),
            name = name,
            createdAt = now,
            lastUsedAt = now,
            targetLanguage = targetLanguage,
            pages = pages,
        )
        folders[project.id] = folder
        save(project)
        return project
    }

    fun touchGroup(name: String, at: Long = System.currentTimeMillis()): Boolean = synchronized(this) {
        val dir = groupDirectory(name) ?: return@synchronized false
        writeGroupMeta(dir, readGroupMeta(dir).copy(lastUsedAt = at))
        true
    }

    fun renameGroup(name: String, newName: String): String? = synchronized(this) {
        val dir = groupDirectory(name) ?: return@synchronized null
        val clean = safeName(newName)
        if (clean == dir.name) return@synchronized dir.name
        val target = uniqueChild(root(), clean, dir)
        if (!moveFolder(dir, target)) return@synchronized null
        val oldParent = dir.absolutePath + File.separator
        folders.entries.forEach { entry ->
            if (entry.value.absolutePath.startsWith(oldParent)) {
                folders[entry.key] = File(target, entry.value.name)
            }
        }
        target.name
    }

    /**
     * Moves a project into [groupName] (or back to Projects with null), keeping
     * its folder name unless the destination already has that name. A clash
     * gets " (2)" and the scene's name follows its folder (1.480).
     */
    fun moveToGroup(project: Project, groupName: String?): Project? = synchronized(this) {
        val targetParent = if (groupName == null) root() else groupDirectory(groupName) ?: return@synchronized null
        moveProjectToParent(project, targetParent)
    }

    /**
     * Moves an active project straight into an archived group (1.489), so a
     * finished project can join a finished group without restoring and
     * archiving the group again. The moved project becomes part of that
     * archived group and leaves the active project list.
     */
    fun moveToArchivedGroup(project: Project, group: Archived): Project? = synchronized(this) {
        if (!group.isGroup || !group.folder.isDirectory || !isGroupFolder(group.folder)) {
            return@synchronized null
        }
        val moved = moveProjectToParent(project, group.folder) ?: return@synchronized null
        val destination = folders[moved.id]
        if (destination != null) {
            val now = System.currentTimeMillis()
            runCatching {
                val meta = readGroupMeta(group.folder)
                writeGroupMeta(
                    group.folder,
                    meta.copy(childArchivedAt = meta.childArchivedAt + (destination.name to now)),
                )
            }.onFailure { error ->
                PipelineLog.line(
                    "archived group ${group.name}: could not record ${destination.name} as archived: ${error.message}",
                )
            }
        }
        moved
    }

    private fun moveProjectToParent(project: Project, targetParent: File): Project? {
        if (project.id in deleting) return null
        val source = folders[project.id]?.takeIf { it.isDirectory } ?: directory(project.id)
        if (source.parentFile?.absolutePath == targetParent.absolutePath) {
            return read(source) ?: project
        }
        if (!deleting.add(project.id)) return null
        val target = try {
            val dest = uniqueChild(targetParent, source.name, source)
            if (!moveFolder(source, dest)) return null
            folders[project.id] = dest
            dest
        } finally {
            deleting.remove(project.id)
        }
        val scene = read(target) ?: project
        if (scene.name != target.name) writeScene(target, scene.copy(name = target.name))
        imageCache.evictAll()
        return read(target)
    }

    fun ungroupProject(project: Project): Project? = moveToGroup(project, null)

    fun disbandGroup(name: String): Boolean = synchronized(this) {
        val dir = groupDirectory(name) ?: return@synchronized false
        val childDirs = dir.listFiles()?.filter { it.isDirectory && isProjectFolder(it) }.orEmpty()
        for (child in childDirs) {
            val scene = read(child) ?: return@synchronized false
            if (!deleting.add(scene.id)) return@synchronized false
            try {
                val target = uniqueChild(root(), child.name, child)
                if (!moveFolder(child, target)) {
                    deleting.remove(scene.id)
                    return@synchronized false
                }
                folders[scene.id] = target
                if (scene.name != target.name) writeScene(target, scene.copy(name = target.name))
            } finally {
                deleting.remove(scene.id)
            }
        }
        groupMetaFile(dir).delete()
        // Keep any foreign leftover; only an empty shell disappears.
        if (dir.listFiles().orEmpty().isEmpty()) dir.delete()
        imageCache.evictAll()
        true
    }

    fun duplicateGroup(name: String): ProjectGroup? = synchronized(this) {
        val sourceDir = groupDirectory(name) ?: return@synchronized null
        val base = safeName(sourceDir.name)
        val originals = childProjects(sourceDir).distinctBy { it.id }
        var index = 2
        var targetDir: File
        while (true) {
            val suffix = "-$index"
            val candidate = base.take((60 - suffix.length).coerceAtLeast(1)) + suffix
            targetDir = File(root(), candidate)
            if (!targetDir.exists()) break
            index++
        }
        if (!runCatching { sourceDir.copyRecursively(targetDir, overwrite = false) }.getOrDefault(false)) {
            return@synchronized null
        }
        val now = System.currentTimeMillis()
        try {
            val copiedChildren = targetDir.listFiles()?.filter { it.isDirectory && isProjectFolder(it) }.orEmpty()
            for (child in copiedChildren) {
                val oldScene = originals.firstOrNull { it.name == child.name }
                    ?: read(child) ?: continue
                val history = runCatching { HistoryStore(this).read(oldScene) }.getOrNull()
                val newId = newId("p")
                val scene = oldScene.copy(id = newId, name = child.name, createdAt = now, lastUsedAt = now)
                File(child, HistoryStore.FOLDER).deleteRecursively()
                writeScene(child, scene)
                folders[newId] = child
                history?.snapshot?.let { snapshot ->
                    if (!snapshot.isEmpty) {
                        val rewritten = lemon.mtl.domain.HistorySnapshot(
                            undo = snapshot.undo.map { it.copy(project = it.project.copy(id = newId, name = child.name)) },
                            redo = snapshot.redo.map { it.copy(project = it.project.copy(id = newId, name = child.name)) },
                        )
                        runCatching { HistoryStore(this).write(scene, rewritten) }
                    }
                }
            }
            val oldMeta = readGroupMeta(targetDir)
            writeGroupMeta(
                targetDir,
                oldMeta.copy(createdAt = now, lastUsedAt = now),
            )
        } catch (error: Throwable) {
            targetDir.deleteRecursively()
            return@synchronized null
        }
        groups().firstOrNull { it.folder.absolutePath == targetDir.absolutePath }
    }

    fun hasPublicAccess(): Boolean = PhoneStorage.hasAccess(context)

    fun storageDescription(): String =
        if (hasPublicAccess()) "Phone storage / Lemon MTL" else "App-private storage (temporary)"

    /**
     * The folder the app owns: `Lemon MTL/` in phone storage, or the app's own
     * files directory until access is granted. Projects go in `Projects/` under
     * it, exports in `Exports/`, fonts in `Fonts/` — one list of what is what.
     */
    fun storageRoot(): File =
        if (hasPublicAccess()) PhoneStorage.root(context).apply { mkdirs() } else context.filesDir

    /**
     * The downloaded update APK, kept in the app's tree rather than the cache.
     *
     * A cache is the system's to clear and an update cancelled at the installer
     * should not cost 106 MB again, so the file sits beside the projects until
     * it is installed or a newer one replaces it.
     */
    fun updatesDir(): File = File(storageRoot(), "Updates").apply { mkdirs() }

    /**
     * The translation guidance ("optional guidance") as plain files the user can
     * edit: one per profile in `Lemon MTL/Instructions/<profile>.txt` beside the
     * project folders, or the private copy until file access is granted. One
     * folder for the app, not one per project.
     */
    fun instructionsDir(): File = File(storageRoot(), INSTRUCTIONS_DIR).apply { mkdirs() }

    /** Where an earlier build kept its single guidance file. */
    private fun legacyInstructionsFile(): File = File(storageRoot(), "Instructions.txt")

    /**
     * Brings earlier guidance into the profile folder: the one file an earlier
     * build kept at `Lemon MTL/Instructions.txt` becomes `Default.txt` (a
     * rename, not a copy), and profiles created in the private folder before
     * file access was granted are copied out. The copy runs once, when the
     * public folder has no profile, and leaves `.instructions-migrated` in the
     * storage root (1.227): running it on every launch resurrected a profile
     * the user had renamed or deleted. It is called at launch and on resume,
     * and is a no-op after the marker.
     */
    /**
     * Brings earlier guidance into the profile folder: the one file an earlier
     * build kept at `Lemon MTL/Instructions.txt` becomes `Default.txt` (a
     * rename, not a copy), and profiles created in the private folder before
     * file access was granted are copied out. The copy runs once, when the
     * public folder has no profile, and leaves `.instructions-migrated` in the
     * storage root (1.227): running it on every launch resurrected a profile
     * the user had renamed or deleted.
     *
     * A pass that fails leaves `.instructions-migrating` and returns the names
     * it could not copy (1.230). The profiles window reports them with Retry;
     * the next launch tries once more. Returns the pending names, empty when
     * there is nothing to do.
     */
    fun migrateInstructions(force: Boolean = false): List<String> {
        synchronized(migrationLock) {
            if (!hasPublicAccess()) {
                // Before the grant the profiles, and the old single file, live
                // in the private tree. Move the old file there so the first
                // grant copies it as Default.txt (1.231). No pending line: the
                // private profiles are the ones the app is using.
                if (instructionProfiles().isEmpty()) {
                    migrateLegacyInstructions(
                        File(context.filesDir, "Instructions.txt"),
                        instructionsDir(),
                    )
                }
                return emptyList()
            }
            val root = storageRoot()
            val done = File(root, INSTRUCTIONS_MIGRATED)
            val migrating = File(root, INSTRUCTIONS_MIGRATING)
            when (
                instructionMigrationAction(
                    done = done.exists(),
                    migrating = migrating.exists(),
                    publicProfiles = instructionProfiles().size,
                )
            ) {
                InstructionMigrationAction.NONE -> return emptyList()
                InstructionMigrationAction.MARK_DONE -> {
                    // An install that has been using the public folder; the
                    // private copies are stale and must not be resurrected.
                    runCatching { done.writeText("") }
                    return emptyList()
                }
                InstructionMigrationAction.COPY -> Unit
            }
            // One copy attempt per process unless the window's Retry asks again.
            if (!force && migrationAttempted) return pendingInstructionImports()
            migrationAttempted = true
            runCatching { migrating.writeText("") }
            val pending = ArrayList<String>()
            val publicDir = instructionsDir()
            // The old single file at the public root, and one a pre-grant move
            // left in the private root, both become Default.txt.
            val publicLegacy = legacyInstructionsFile()
            if (!migrateLegacyInstructions(publicLegacy, publicDir)) {
                pending += publicLegacy.name
            }
            val privateLegacy = File(context.filesDir, "Instructions.txt")
            if (!migrateLegacyInstructions(privateLegacy, publicDir)) {
                pending += privateLegacy.name
            }
            pending += InstructionCopy.copyMissing(
                File(context.filesDir, INSTRUCTIONS_DIR),
                publicDir,
            )
            val result = pending.distinct().sortedBy { it.lowercase() }
            if (result.isEmpty()) {
                runCatching { migrating.delete() }
                runCatching { done.writeText("") }
            }
            return result
        }
    }

    /**
     * Moves the old single guidance file into [dir]/Default.txt, when it is
     * still there and no Default exists (1.230). Returns false when the move
     * failed.
     */
    private fun migrateLegacyInstructions(legacy: File, dir: File): Boolean {
        if (!legacy.isFile) return true
        dir.mkdirs()
        val target = File(dir, "${DEFAULT_INSTRUCTION_PROFILE}.txt")
        if (target.exists()) return true
        val moved = runCatching {
            legacy.renameTo(target) || run {
                // A rename can fail across a mount; the text still has to
                // survive.
                target.writeText(legacy.readText().removePrefix("\uFEFF"), Charsets.UTF_8)
                target.exists()
            }
        }.getOrDefault(false)
        if (moved) PipelineLog.line("storage: moved ${legacy.name} into Instructions/")
        return moved
    }

    /**
     * The private profiles the public folder still lacks, plus an old single
     * guidance file that could not be moved (1.230). Used after the one attempt
     * per process; the window's Retry forces another pass.
     */
    fun pendingInstructionImports(): List<String> {
        if (!hasPublicAccess()) return emptyList()
        val pending = ArrayList<String>()
        val publicDir = instructionsDir()
        File(context.filesDir, INSTRUCTIONS_DIR).listFiles()
            ?.filter { it.isFile && it.extension.equals("txt", ignoreCase = true) }
            ?.filter { !File(publicDir, it.name).exists() }
            ?.mapTo(pending) { it.name }
        val default = File(publicDir, "${DEFAULT_INSTRUCTION_PROFILE}.txt")
        val publicLegacy = legacyInstructionsFile()
        if (publicLegacy.isFile && !default.exists()) {
            pending += publicLegacy.name
        }
        val privateLegacy = File(context.filesDir, "Instructions.txt")
        if (privateLegacy.isFile && !default.exists()) {
            pending += privateLegacy.name
        }
        return pending.distinct().sortedBy { it.lowercase() }
    }

    /** The profiles on disk, by file name, sorted for a stable list. */
    fun instructionProfiles(): List<String> =
        instructionsDir().listFiles()
            ?.filter { it.isFile && it.extension.equals("txt", ignoreCase = true) }
            ?.map { it.nameWithoutExtension }
            ?.sortedBy { it.lowercase() }
            ?: emptyList()

    /**
     * Creation times of the profile files, by profile name (1.414). Uses the
     * filesystem creation time when it has one, falling back to the modified
     * time on filesystems where creation time is unavailable.
     */
    fun instructionCreatedTimes(): Map<String, Long> =
        instructionsDir().listFiles()
            ?.filter { it.isFile && it.extension.equals("txt", ignoreCase = true) }
            ?.associate { file ->
                val created = runCatching {
                    java.nio.file.Files.readAttributes(
                        file.toPath(),
                        java.nio.file.attribute.BasicFileAttributes::class.java,
                    ).creationTime().toMillis()
                }.getOrNull()?.takeIf { it > 0L } ?: file.lastModified()
                file.nameWithoutExtension to created
            }
            ?: emptyMap()

    /** What a profile read found, so an unreadable file is not mistaken for a blank one. */
    sealed interface InstructionRead {
        data class Text(val text: String) : InstructionRead
        data object Missing : InstructionRead
        data object Unreadable : InstructionRead
    }

    fun readInstruction(profile: String): InstructionRead {
        val file = instructionFile(profile)
        if (!file.exists()) return InstructionRead.Missing
        if (!file.isFile) return InstructionRead.Unreadable
        return runCatching {
            InstructionRead.Text(file.readText().removePrefix("\uFEFF"))
        }.getOrElse { error ->
            PipelineLog.line("instructions: could not read $profile: ${error.message}")
            InstructionRead.Unreadable
        }
    }

    /** A profile's text, or null when it is missing or could not be read. */
    fun readInstructions(profile: String): String? =
        (readInstruction(profile) as? InstructionRead.Text)?.text

    /**
     * Writes a profile's file. False when the write failed (a full disk, a
     * folder that is gone), so a caller that is about to point something at the
     * name can stop instead of naming a file that is not there (1.243).
     *
     * With [createIfMissing] false a missing file is left missing: a debounced
     * edit or a close-time flush must not resurrect a profile that was deleted.
     */
    /** What an instruction profile write did. */
    enum class InstructionWrite { WRITTEN, MISSING, FAILED }

    /**
     * Writes a profile's file and says whether it landed, was missing when
     * asked not to create it, or failed. Automatic debounced/close-time
     * writes keep treating a missing file as a quiet no-op; explicit edits
     * use [InstructionWrite.MISSING] to report that the profile is gone.
     */
    fun writeInstructionsResult(
        profile: String,
        text: String,
        createIfMissing: Boolean = true,
    ): InstructionWrite {
        val file = instructionFile(profile)
        if (!createIfMissing && !file.exists()) return InstructionWrite.MISSING
        return if (runCatching { file.writeText(text, Charsets.UTF_8) }.isSuccess) {
            InstructionWrite.WRITTEN
        } else {
            InstructionWrite.FAILED
        }
    }

    fun writeInstructions(profile: String, text: String, createIfMissing: Boolean = true): Boolean =
        when (writeInstructionsResult(profile, text, createIfMissing)) {
            InstructionWrite.WRITTEN, InstructionWrite.MISSING -> true
            InstructionWrite.FAILED -> false
        }

    /** True when the profile's file is on disk. */
    fun instructionProfileExists(profile: String): Boolean = instructionFile(profile).isFile

    /** Removes a profile file created by an operation that then failed. */
    fun discardInstructionProfile(profile: String): Boolean =
        runCatching { instructionFile(profile).delete() }.getOrDefault(false)

    /**
     * Renames a profile's file. Returns the name it ended up with (a profile
     * name is a file name, so it is cleaned like one), or null when there is
     * nothing to rename or the rename fails. A name another profile holds is
     * numbered, not refused.
     */
    fun renameInstructionProfile(from: String, to: String): String? {
        val source = instructionFile(from)
        if (!source.isFile) return null
        // A name another profile already holds gets " (2)", " (3)" ..., like a
        // project rename (1.228); the profile being renamed does not count, so
        // keeping its own name is a no-op.
        val target = instructionFile(uniqueProfileName(to, excluding = from))
        if (target.absolutePath == source.absolutePath) return source.nameWithoutExtension
        // A case-only change points at the same file on a case-insensitive
        // filesystem; keep the name as it is rather than fail the rename.
        if (target.name.equals(source.name, ignoreCase = true)) return source.nameWithoutExtension
        // The numbered name is free by construction; this guards a race or a
        // name the cap changed, and must never replace another profile (1.229).
        if (target.exists()) return null
        return if (runCatching { source.renameTo(target) }.getOrDefault(false)) {
            target.nameWithoutExtension
        } else {
            null
        }
    }

    /**
     * Moves a profile's guidance file into `Trash/Instructions/`, so a wrong
     * delete can be undone from the profiles window (1.222).
     */
    fun deleteInstructionProfile(profile: String): Boolean {
        val source = instructionFile(profile)
        if (!source.isFile) return false
        val stamp = SimpleDateFormat("yyMMdd-HHmmss", Locale.US).format(Date())
        var target = File(instructionTrashRoot(), "${source.nameWithoutExtension} $stamp.txt")
        var index = 2
        while (target.exists()) {
            target = File(instructionTrashRoot(), "${source.nameWithoutExtension} $stamp ($index).txt")
            index++
        }
        return runCatching { source.renameTo(target) }.getOrDefault(false) ||
            runCatching {
                source.copyTo(target, overwrite = false)
                source.delete()
            }.getOrDefault(false)
    }

    /**
     * Saves `This project` guidance that has no profile file into
     * `Trash/Instructions/`, named after the project with the same timestamp
     * suffix a deleted profile gets, so a profile switch never loses it and
     * the Recycle bin can restore it (1.412).
     */
    fun trashInstructionsText(projectName: String, text: String): Boolean {
        val base = instructionFile(projectName).nameWithoutExtension
        val stamp = SimpleDateFormat("yyMMdd-HHmmss", Locale.US).format(Date())
        val root = instructionTrashRoot()
        var target = File(root, "$base $stamp.txt")
        var index = 2
        while (target.exists()) {
            target = File(root, "$base $stamp ($index).txt")
            index++
        }
        return runCatching { target.writeText(text, Charsets.UTF_8) }.isSuccess
    }

    /** A deleted instructions profile waiting in `Trash/Instructions/`. */
    data class TrashedInstruction(
        val file: File,
        val name: String,
        val deletedAt: Long,
        /** The file's word count, so the bin row can say how much is in it (1.274). */
        val words: Int = 0,
    )

    /** The instructions waiting in `Trash/Instructions/`, newest first. */
    fun instructionTrash(): List<TrashedInstruction> =
        instructionTrashRoot().listFiles()
            ?.filter { it.isFile && it.extension.equals("txt", ignoreCase = true) }
            ?.map { file ->
                val base = file.nameWithoutExtension
                TrashedInstruction(
                    file = file,
                    name = base.replace(TRASH_STAMP, "").trim().ifBlank { "Instructions" },
                    deletedAt = deletedAtOfName(base) ?: file.lastModified(),
                    // A guidance file is a few kilobytes; reading it here is what
                    // makes the row's count honest after an external edit.
                    words = runCatching { wordCount(file.readText()) }.getOrDefault(0),
                )
            }
            ?.sortedByDescending { it.deletedAt }
            ?: emptyList()

    /** Puts a deleted guidance file back under `Instructions/`, unique-named. */
    fun restoreInstructionProfile(entry: TrashedInstruction): Boolean {
        if (!entry.file.isFile) return false
        val target = instructionFile(uniqueProfileName(entry.name))
        if (target.exists()) return false
        return runCatching { entry.file.renameTo(target) }.getOrDefault(false) ||
            runCatching {
                entry.file.copyTo(target, overwrite = false)
                entry.file.delete()
            }.getOrDefault(false)
    }

    /** Deletes one trashed guidance file for good. */
    fun forgetInstructionProfile(entry: TrashedInstruction): Boolean = entry.file.delete()

    /** Empties `Trash/Instructions/` for good. Returns how many files remain. */
    fun emptyInstructionTrash(): Int =
        instructionTrashRoot().listFiles()
            ?.count { it.isFile && it.extension.equals("txt", ignoreCase = true) && !it.delete() }
            ?: 0

    /**
     * A profile name free for the taking, starting from [base] (1.189): an
     * imported project's guidance is filed under its own name, and a second
     * import of a chapter with the same name gets " (2)". [excluding] is a
     * profile name that does not count as taken, so a rename can keep its own
     * name (1.228).
     */
    fun uniqueProfileName(base: String, excluding: String? = null): String =
        uniqueName(
            instructionFile(base).nameWithoutExtension,
            instructionProfiles().filter {
                excluding == null || !it.equals(excluding, ignoreCase = true)
            },
            MAX_PROFILE_NAME,
        )

    /** The cleaned profile name a file called [name] would have on disk. */
    fun instructionProfileName(name: String): String = instructionFile(name).nameWithoutExtension

    /** A profile's file; the name is cleaned so it cannot leave the folder. */
    private fun instructionFile(profile: String): File {
        val name = profile.trim()
            .map { if (it in "<>:\"/\\|?*" || it.isISOControl()) '_' else it }
            .joinToString("")
            .trim()
            .trimEnd('.')
            .ifBlank { DEFAULT_INSTRUCTION_PROFILE }
            .take(MAX_PROFILE_NAME)
        return File(instructionsDir(), "$name.txt")
    }

    private fun root(): File {
        if (!hasPublicAccess()) return File(context.filesDir, "projects").apply { mkdirs() }
        val public = PhoneStorage.root(context).apply { mkdirs() }
        ensureNoMedia(public)
        // Projects live in their own folder now, beside Exports and Fonts, so
        // the app's root stays a short list of what it owns.
        val projects = File(public, PROJECTS).apply { mkdirs() }
        adoptStrays(public, projects)
        migrateLegacy(projects)
        return projects
    }

    /**
     * Moves project folders an earlier build left in `Lemon MTL/` itself into
     * `Lemon MTL/Projects/`, once per process. Only a folder holding a
     * `project.json` is a project; `Exports`, `Fonts` and the app's own files
     * stay where they are.
     */
    private fun adoptStrays(public: File, projects: File) {
        if (straysMoved) return
        straysMoved = true
        public.listFiles()?.forEach { dir ->
            if (!dir.isDirectory) return@forEach
            if (dir.name == PROJECTS || dir.name == TRASH || dir.name == ARCHIVED ||
                dir.name == "Exports" || dir.name == "Fonts"
            ) {
                return@forEach
            }
            if (!File(dir, "project.json").isFile) return@forEach
            val target = uniqueFolder(projects, dir.name)
            runCatching {
                if (dir.renameTo(target)) {
                    PipelineLog.line("storage: moved ${dir.name} into Projects")
                }
            }
        }
    }

    /**
     * Keeps the project tree out of the gallery.
     *
     * `.nomedia` makes the media scanner skip the whole folder, pages and
     * cleanup overlays included. Rows an earlier scan already added are removed
     * from MediaStore here (the file itself is untouched), and the scanner is
     * pointed at the marker so the folder is revisited.
     */
    private fun ensureNoMedia(publicRoot: File) {
        if (noMediaEnsured) return
        noMediaEnsured = true
        val marker = File(publicRoot, ".nomedia")
        runCatching { if (!marker.exists()) marker.createNewFile() }
        runCatching { purgeIndexed(publicRoot) }
        runCatching {
            MediaScannerConnection.scanFile(context, arrayOf(marker.absolutePath), null, null)
        }
    }

    /** Drops MediaStore rows for images inside [root]; the files stay. */
    private fun purgeIndexed(root: File) {
        val prefix = root.absolutePath + File.separator
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATA)
        context.contentResolver.query(collection, projection, null, null, null)?.use { cursor ->
            val idColumn = cursor.getColumnIndex(MediaStore.Images.Media._ID)
            val pathColumn = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
            if (idColumn < 0 || pathColumn < 0) return
            while (cursor.moveToNext()) {
                val path = cursor.getString(pathColumn) ?: continue
                if (!path.startsWith(prefix)) continue
                runCatching {
                    context.contentResolver.delete(
                        ContentUris.withAppendedId(collection, cursor.getLong(idColumn)),
                        null,
                        null,
                    )
                }
            }
        }
    }

    /** Copies older private projects into the public folder, once per process. */
    private fun migrateLegacy(target: File) {
        if (migrated) return
        synchronized(this) {
            if (migrated) return
            // Read what is already in the public root *before* copying: checking
            // only the in-memory map made every app start copy the same legacy
            // project again, under " (2)", " (3)", … with the same id.
            scanInto(target)
            val legacy = File(context.filesDir, "projects")
            // A trash folder made before the storage grant lives in the private
            // tree, where the public bin cannot see it. Move it across so a
            // deleted project can still be restored. A tree made after 1.222
            // has `Projects/` and `Instructions/` under it; the old one had the
            // project folders at the root.
            val privateTrash = File(context.filesDir, TRASH)
            val privateProjectSources = listOf(
                File(privateTrash, PROJECTS),
                privateTrash,
            )
            privateProjectSources.forEach { source ->
                if (!source.isDirectory) return@forEach
                source.listFiles()
                    ?.filter { it.isDirectory && it.name != PROJECTS && it.name != INSTRUCTIONS_DIR }
                    ?.forEach { dir ->
                        val destination = File(trashRoot(), dir.name)
                        if (destination.exists()) return@forEach
                        val moved = runCatching { dir.renameTo(destination) }.getOrDefault(false) ||
                            runCatching {
                                dir.copyRecursively(destination, overwrite = false) &&
                                    dir.deleteRecursively()
                            }.getOrDefault(false)
                        if (moved) PipelineLog.line("storage: moved ${dir.name} into the recycle bin")
                    }
            }
            val privateInstructionTrash = File(privateTrash, INSTRUCTIONS_DIR)
            if (privateInstructionTrash.isDirectory) {
                privateInstructionTrash.listFiles()
                    ?.filter { it.isFile && it.extension.equals("txt", ignoreCase = true) }
                    ?.forEach { file ->
                        val destination = File(instructionTrashRoot(), file.name)
                        if (destination.exists()) return@forEach
                        val moved = runCatching { file.renameTo(destination) }.getOrDefault(false) ||
                            runCatching {
                                file.copyTo(destination, overwrite = false)
                                file.delete()
                            }.getOrDefault(false)
                        if (moved) PipelineLog.line("storage: moved ${file.name} into the instructions bin")
                    }
            }
            // Archived folders made before the grant need the same move; a
            // finished project must not vanish when the public tree takes over.
            val privateArchived = File(context.filesDir, ARCHIVED)
            if (privateArchived.isDirectory) {
                privateArchived.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
                    val destination = File(archivedRoot(), dir.name)
                    if (destination.exists()) return@forEach
                    val moved = runCatching { dir.renameTo(destination) }.getOrDefault(false) ||
                        runCatching {
                            dir.copyRecursively(destination, overwrite = false) &&
                                dir.deleteRecursively()
                        }.getOrDefault(false)
                    if (moved) PipelineLog.line("storage: moved ${dir.name} into the archive")
                }
            }
            // A copied backup must not resurrect a project the user deleted or
            // archived after the grant: the Projects folder is gone, but the
            // private copy would come back as a new row on every start.
            val hiddenIds = HashSet<String>()
            fun collectHidden(dir: File) {
                if (isProjectFolder(dir)) {
                    decodeScene(File(dir, "project.json"))?.id?.let(hiddenIds::add)
                } else if (isGroupFolder(dir)) {
                    dir.listFiles()
                        ?.filter { it.isDirectory && isProjectFolder(it) }
                        ?.forEach { child ->
                            decodeScene(File(child, "project.json"))?.id?.let(hiddenIds::add)
                        }
                }
            }
            (trashRoot().listFiles()?.toList().orEmpty() +
                archivedRoot().listFiles()?.toList().orEmpty())
                .filter { it.isDirectory }
                .forEach(::collectHidden)
            val targetPath = target.absolutePath + File.separator
            if (legacy.isDirectory) {
                legacy.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
                    val source = File(dir, "project.json").takeIf { it.isFile } ?: return@forEach
                    val project = decodeScene(source) ?: return@forEach
                    if (project.id in hiddenIds) return@forEach
                    // "Already migrated" means the id resolves to a folder
                    // inside the public root. A project that was created or
                    // opened before the grant is still mapped to its private
                    // folder in `folders`, and treating that as done is why it
                    // disappeared from the list once access was granted.
                    val existing = folders[project.id]
                    val alreadyPublic = existing != null && existing.isDirectory &&
                        existing.absolutePath.startsWith(targetPath)
                    if (alreadyPublic) return@forEach
                    val destination = uniqueFolder(target, safeName(project.name))
                    // Copy rather than move: the private tree stays as a backup.
                    val copied = runCatching { dir.copyRecursively(destination, overwrite = false) }
                        .getOrDefault(false)
                    if (copied) {
                        folders[project.id] = destination
                        PipelineLog.line("storage: copied ${project.name} into phone storage")
                    }
                }
                // A group created while the app was still in private storage
                // copies across once (1.480, deduplicated in 1.485): only its
                // missing child projects are copied, so relaunching does not
                // create Group (2), Group (3) ... copies and a project already
                // in public storage keeps its folder.
                legacy.listFiles()
                    ?.filter { it.isDirectory && !isProjectFolder(it) && isGroupFolder(it) }
                    ?.forEach { groupDir ->
                        val children = groupDir.listFiles()
                            ?.filter { it.isDirectory && isProjectFolder(it) }
                            ?.mapNotNull { child -> read(child)?.let { child to it } }
                            .orEmpty()
                        fun alreadyPublic(projectId: String): Boolean {
                            val existing = folders[projectId]
                            return existing != null && existing.isDirectory &&
                                existing.absolutePath.startsWith(targetPath)
                        }
                        val missing = children.filter { (_, scene) ->
                            scene.id !in hiddenIds && !alreadyPublic(scene.id)
                        }
                        val matchingPublic = target.listFiles()
                            ?.filter { isGroupFolder(it) }
                            ?.firstOrNull { it.name == safeName(groupDir.name) }
                        val destination = when {
                            matchingPublic != null -> matchingPublic
                            missing.isEmpty() && children.isNotEmpty() -> return@forEach
                            else -> {
                                val dest = uniqueFolder(target, safeName(groupDir.name))
                                val meta = groupMetaFile(groupDir)
                                if (meta.isFile) {
                                    runCatching { meta.copyTo(groupMetaFile(dest), overwrite = true) }
                                }
                                dest
                            }
                        }
                        if (missing.isEmpty()) {
                            PipelineLog.line("storage: copied group ${groupDir.name} into phone storage")
                            return@forEach
                        }
                        var copiedAny = false
                        for ((source, scene) in missing) {
                            val childDest = uniqueFolder(destination, source.name)
                            val copied = runCatching {
                                source.copyRecursively(childDest, overwrite = false)
                            }.getOrDefault(false)
                            if (copied) {
                                folders[scene.id] = childDest
                                read(childDest)?.let { copiedScene ->
                                    if (copiedScene.name != childDest.name) {
                                        writeScene(childDest, copiedScene.copy(name = childDest.name))
                                    }
                                }
                                copiedAny = true
                            } else {
                                childDest.deleteRecursively()
                            }
                        }
                        if (!groupMetaFile(destination).isFile) {
                            writeGroupMeta(destination, readGroupMeta(groupDir))
                        }
                        if (copiedAny) {
                            PipelineLog.line("storage: copied group ${groupDir.name} into phone storage")
                        }
                    }
            }
            // A mapping that still points into the private tree now resolves to
            // a project the public list cannot see; drop it so `directory`
            // rebuilds the path under the public root.
            val legacyPath = legacy.absolutePath + File.separator
            folders.keys.removeIf { key ->
                folders[key]?.absolutePath?.startsWith(legacyPath) == true
            }
            migrated = true
        }
    }

    /**
     * Registers [folder] as the source of a project opened read-only from
     * Archived or the Recycle bin (1.490), without moving it back into
     * Projects. Reads resolve through the usual directory lookup; the view
     * model blocks edits and scene saves while this is active.
     */
    fun openReadOnly(folder: File): Project? = synchronized(this) {
        val project = read(folder) ?: return@synchronized null
        readOnlyFolder = project.id to folder
        project
    }

    /** Ends a read-only open started by [openReadOnly]. */
    fun closeReadOnly(projectId: String? = null) = synchronized(this) {
        val current = readOnlyFolder ?: return@synchronized
        if (projectId == null || current.first == projectId) readOnlyFolder = null
    }

    /**
     * The group a previewed project came from (1.523): an archived or trashed
     * project sits in `Archived/<group> <stamp>/` or
     * `Trash/Projects/<group> <stamp>/`, so its parent is the group's folder.
     * Null for an entry that was not archived or trashed as part of a group.
     */
    fun groupOfPreview(projectId: String): String? = synchronized(this) {
        val dir = directory(projectId)
        val parent = dir.parentFile ?: return@synchronized null
        val grand = parent.parentFile ?: return@synchronized null
        val underRoot = grand.absolutePath == archivedRoot().absolutePath ||
            grand.absolutePath == trashRoot().absolutePath
        if (underRoot && isGroupFolder(parent)) groupNameOf(parent) else null
    }

    fun directory(projectId: String): File {
        readOnlyFolder?.let { (id, folder) ->
            if (id == projectId && folder.isDirectory) return folder
        }
        folders[projectId]?.let { if (it.isDirectory) return it }
        // A project in Trash or Archived must not be given a fresh folder in
        // Projects by a late read or save; restore() puts it back.
        if (projectId in deleting) return File(root(), projectId)
        scan()
        folders[projectId]?.let { return it }
        return File(root(), projectId).apply { mkdirs() }
    }

    private fun scan() = scanInto(root())

    private fun scanInto(dir: File) {
        dir.listFiles()?.filter { it.isDirectory }?.forEach { folder ->
            if (isProjectFolder(folder)) {
                registerScanned(folder)
            } else if (isGroupFolder(folder)) {
                folder.listFiles()
                    ?.filter { it.isDirectory && isProjectFolder(it) }
                    ?.forEach { child -> registerScanned(child) }
            }
        }
    }

    private fun registerScanned(folder: File) {
        val file = File(folder, "project.json")
        if (!file.isFile) return
        val project = decodeScene(file) ?: return
        // Two folders can share an id after a hand copy; keep the first
        // live mapping, which is the row `list()` shows first, so a delete
        // or save acts on the same folder the user sees. A mapping whose
        // folder no longer exists is stale and must be replaced.
        val existing = folders[project.id]
        if (existing == null || !existing.isDirectory) folders[project.id] = folder
    }

    fun list(): List<Project> = allProjectDirs()
        .mapNotNull { dir -> read(dir) }
        // Two folders can share an id only if an older build duplicated them;
        // showing both would break list keys, so keep one.
        .distinctBy { it.id }
        .sortedByDescending { it.createdAt }

    fun read(dir: File): Project? {
        val file = File(dir, "project.json")
        if (!file.isFile) return null
        val project = decodeScene(file) ?: return null
        val unsafe = project.pages.any { page ->
            !SceneFiles.isSafe(page.imageFile) ||
                page.cleanupFile?.let { !SceneFiles.isSafe(it) } == true ||
                page.maskFile?.let { !SceneFiles.isSafe(it) } == true
        }
        if (unsafe) {
            PipelineLog.line("project ${dir.name}: file name outside the project, skipped")
            return null
        }
        // A page is drawn into a bitmap of its stated size, so a corrupt scene
        // claiming 60,000 px would allocate gigabytes on open. Keep the sheet it
        // says it is, but never past what a scan can be.
        val clamped = project.copy(
            pages = project.pages.map { page ->
                val width = SceneFiles.clampEdge(page.width)
                val height = SceneFiles.clampEdge(page.height)
                if (width == page.width && height == page.height) page else page.copy(width = width, height = height)
            },
        )
        return clamped
    }

    fun read(projectId: String): Project? = read(directory(projectId))

    /**
     * Records that [projectId] was opened, without touching anything else.
     *
     * The project is re-read under the repository lock and only its timestamp
     * is replaced, so this cannot write a stale list snapshot over a page a run
     * is saving at the same moment. A project that is gone, or whose stored
     * stamp is already newer, is left alone.
     */
    fun touch(projectId: String, at: Long = System.currentTimeMillis()) = synchronized(this) {
        if (projectId in deleting) return@synchronized
        val folder = folders[projectId] ?: return@synchronized
        val stored = read(folder) ?: return@synchronized
        if (stored.lastUsedAt >= at) return@synchronized
        save(stored.copy(lastUsedAt = at))
        // A grouped project's open time is its group's open time too.
        val parent = folder.parentFile
        if (parent != null && parent.parentFile?.absolutePath == root().absolutePath && isGroupFolder(parent)) {
            runCatching { writeGroupMeta(parent, readGroupMeta(parent).copy(lastUsedAt = at)) }
        }
    }

    /**
     * Sets the project-list "translated" mark.
     *
     * Re-reads the scene under the lock like [touch], so marking a project on
     * the list cannot write a stale snapshot over a page a run is saving. The
     * mark is manual: it stays until the user clears it.
     */
    fun setTranslated(projectId: String, translated: Boolean): Boolean = synchronized(this) {
        if (projectId in deleting) return@synchronized false
        val folder = folders[projectId] ?: return@synchronized false
        val stored = read(folder) ?: return@synchronized false
        if (stored.translated == translated) return@synchronized true
        save(stored.copy(translated = translated))
        true
    }

    /**
     * Applies a scene-level change to the project as it stands on disk (1.339).
     *
     * A caller that has to write something else between reading a project and
     * saving it - filing a guidance profile is the case this was added for -
     * would otherwise write a snapshot taken before a page a run saved in
     * between. The transform runs under the lock [savePage] takes, on the scene
     * the folder holds now, so only what it changes is written and the run's
     * pages survive.
     *
     * Null when the project is gone, being deleted or its scene cannot be read.
     */
    fun updateScene(projectId: String, transform: (Project) -> Project): Project? =
        synchronized(this) {
            if (projectId in deleting) return@synchronized null
            val folder = folders[projectId] ?: return@synchronized null
            val stored = read(folder) ?: return@synchronized null
            val updated = transform(stored)
            if (updated != stored) {
                val saved = runCatching { save(updated) }
                if (saved.isFailure) {
                    PipelineLog.line(
                        "save ${stored.name} failed: ${saved.exceptionOrNull()?.message}",
                    )
                    return@synchronized null
                }
            }
            updated
        }

    /**
     * Saves one page into the project as it stands on disk.
     *
     * A run works on its own copy of the project; writing that whole copy back
     * after every page would overwrite anything the user typed in another page
     * while the run was going. Only the page the stage produced is written.
     */
    /**
     * Writes what one stage changed into the page as it stands on disk.
     *
     * Returns the page that was written, or null when the project or the page
     * could not be read, so a caller marking the page finished can tell the
     * difference between saved and lost.
     *
     * [previous] is the page as the run saw it before the stage. A field the
     * user changed in the meantime is kept: the run must not overwrite an edit
     * typed while the stage was working, which is why a translation typed
     * during the provider call survives the answer.
     */
    fun savePage(projectId: String, incoming: Page, stage: Stage, previous: Page?): Page? = synchronized(this) {
        if (projectId in deleting) return@synchronized null
        val stored = read(projectId)
        val current = stored?.pages?.firstOrNull { it.id == incoming.id }
        if (stored == null || current == null) {
            PipelineLog.line("savePage: ${incoming.label} not saved, the project could not be read")
            return@synchronized null
        }
        val merged = mergeStage(current, incoming, previous, stage)
        save(
            stored.copy(
                // A run on a project that is not on screen is still using it,
                // and must move it to the top of a "last used" list.
                lastUsedAt = System.currentTimeMillis(),
                pages = stored.pages.map { if (it.id == incoming.id) merged else it },
            ),
        )
        merged
    }

    /**
     * Records that [stage] failed on one page, so the pages drawer can show it.
     * The page's existing data is kept: a failed stage did not write anything.
     */
    fun markStageFailed(projectId: String, pageId: String, stage: Stage): Page? = synchronized(this) {
        if (projectId in deleting) return@synchronized null
        val stored = read(projectId) ?: return@synchronized null
        val page = stored.pages.firstOrNull { it.id == pageId } ?: return@synchronized null
        if (stage.name in page.failedStages) return@synchronized page
        val updated = page.copy(failedStages = page.failedStages + stage.name)
        save(stored.copy(pages = stored.pages.map { if (it.id == pageId) updated else it }))
        updated
    }

    /** What [stage] is allowed to change; everything else stays as the user left it. */
    private fun mergeStage(current: Page, incoming: Page, previous: Page?, stage: Stage): Page =
        when (stage) {
            // Detection rebuilds the page's analysis, so its page is the page.
            // A new analysis also clears every older failure.
            Stage.DETECTION -> incoming.copy(failedStages = emptyList())

            // Masking owns the page mask, and nothing else. The frames the mask
            // was built from come with it (1.226), so a later crop does not
            // strand the source ink.
            Stage.MASKING -> current.copy(
                maskFile = incoming.maskFile,
                text = current.text.map { layer ->
                    val fresh = incoming.text.firstOrNull { it.id == layer.id }
                    if (fresh?.maskBox != null) layer.copy(maskBox = fresh.maskBox) else layer
                },
                failedStages = current.failedStages - Stage.MASKING.name,
            )

            // OCR owns source and translation; the user's box, typography and
            // a translation typed while it ran stay.
            Stage.OCR -> current.copy(
                text = StageMerge.text(current.text, incoming.text, previous?.text, source = true),
                status = incoming.status,
                failedStages = current.failedStages - Stage.OCR.name,
            )

            // Translation owns the words only.
            Stage.TRANSLATION -> current.copy(
                text = StageMerge.text(current.text, incoming.text, previous?.text, source = false),
                status = incoming.status,
                failedStages = current.failedStages - Stage.TRANSLATION.name,
            )

            // Inpainting owns the overlay, and settles a frame the translation
            // cut to its text after the fill, without touching the words.
            Stage.INPAINTING -> current.copy(
                text = StageMerge.layout(current.text, incoming.text, previous?.text),
                cleanupFile = incoming.cleanupFile,
                // A new overlay resets the areas a deleted box hid: the fill
                // either is fresh or has those rectangles erased into it.
                cleanupCleared = incoming.cleanupCleared,
                status = incoming.status,
                failedStages = current.failedStages - Stage.INPAINTING.name,
            )
        }

    fun create(
        name: String,
        targetLanguage: String = "English",
        groupName: String? = null,
    ): Project {
        // The folder name is the project's name, so a clash gets " (2)" in both
        // places; two projects with the same display name were otherwise
        // indistinguishable in the list. Inside a group the clash is only among
        // that group's projects (1.480).
        val parent = if (groupName == null) root() else groupDirectory(groupName) ?: root()
        val dir = uniqueFolder(parent, safeName(name.ifBlank { "Untitled" }))
        val now = System.currentTimeMillis()
        val project = Project(
            id = newId("p"),
            name = dir.name,
            createdAt = now,
            lastUsedAt = now,
            // Settings' target language is what a new chapter starts from
            // (1.187); before this the data class's English won and a user whose
            // default was French got an English chapter.
            targetLanguage = targetLanguage,
            // A created chapter keeps the target it started with; its source
            // stays blank and follows Settings until chosen (1.199).
            run = RunChoices(languagesChosen = true),
        )
        folders[project.id] = dir
        save(project)
        return project
    }

    /**
     * A full copy of [project] under `<name>-2`, `<name>-3`, … in Projects.
     * The copy gets a fresh project id and timestamp so it is a separate row
     * and its history belongs to it; page, cleanup and mask files keep their
     * names inside the copied folder.
     */
    fun duplicate(project: Project): Project? = synchronized(this) {
        val sourceDir = directory(project.id)
        if (!sourceDir.isDirectory) return@synchronized null
        val source = read(sourceDir) ?: project
        val parent = sourceDir.parentFile ?: root()
        val base = safeName(source.name)
        var index = 2
        fun candidateName(n: Int): String {
            val suffix = "-$n"
            return base.take((60 - suffix.length).coerceAtLeast(1)) + suffix
        }
        var targetName = candidateName(index)
        while (File(parent, targetName).exists()) {
            index++
            targetName = candidateName(index)
        }
        val targetDir = File(parent, targetName)
        val copied = runCatching {
            sourceDir.copyRecursively(targetDir, overwrite = false)
        }.getOrDefault(false)
        if (!copied) {
            targetDir.deleteRecursively()
            return@synchronized null
        }
        // Read the source history before the copy's folder is replaced; the
        // copied history folder is rebuilt below with the new project id.
        val history = runCatching { HistoryStore(this).read(source) }.getOrNull()
        File(targetDir, HistoryStore.FOLDER).deleteRecursively()
        val now = System.currentTimeMillis()
        val newId = newId("p")
        val duplicate = source.copy(
            id = newId,
            name = targetName,
            createdAt = now,
            lastUsedAt = now,
        )
        folders[newId] = targetDir
        val saved = runCatching { save(duplicate) }.isSuccess
        if (!saved) {
            folders.remove(newId)
            targetDir.deleteRecursively()
            return@synchronized null
        }
        history?.snapshot?.let { snapshot ->
            if (!snapshot.isEmpty) {
                val rewritten = lemon.mtl.domain.HistorySnapshot(
                    undo = snapshot.undo.map {
                        it.copy(project = it.project.copy(id = newId, name = targetName))
                    },
                    redo = snapshot.redo.map {
                        it.copy(project = it.project.copy(id = newId, name = targetName))
                    },
                )
                runCatching { HistoryStore(this).write(duplicate, rewritten) }
            }
        }
        imageCache.evictAll()
        read(targetDir) ?: duplicate
    }

    /**
     * An empty folder for an imported project. The name is unique only within
     * its parent folder (Projects/ or one group), so the same chapter name can
     * live in two groups; guidance filed for an import gets its own numbered
     * profile name instead (1.480).
     */
    fun newFolder(
        name: String,
        groupName: String? = null,
    ): File {
        val base = safeName(name)
        val parent = if (groupName == null) root() else groupDirectory(groupName) ?: root()
        return uniqueFolder(parent, base)
    }

    /**
     * Removes a folder an import created and then could not fill. It never
     * became a project, so it is deleted rather than moved to the recycle bin,
     * where `trash()` (which needs a readable scene) could never show it.
     */
    fun discard(dir: File) {
        folders.entries.removeIf { it.value.absolutePath == dir.absolutePath }
        runCatching { dir.deleteRecursively() }
    }

    fun register(project: Project, dir: File) {
        folders[project.id] = dir
    }

    private fun writeScene(dir: File, project: Project) {
        replaceFile(
            File(dir, "project.json"),
            json.encodeToString(Project.serializer(), project).toByteArray(),
        )
    }

    fun save(project: Project) {
        // A close racing a delete must not create the folder again; delete()
        // adds the id before touching the folder and keeps it until restore().
        if (project.id in deleting) return
        synchronized(this) {
            if (project.id in deleting) return
            val dir = ensureFolderName(project)
            // The folder is the project's name: a clash becomes " (2)" there,
            // and the scene must say the same or exports and rows disagree.
            val stored = if (project.name == dir.name) project else project.copy(name = dir.name)
            val file = File(dir, "project.json")
            replaceFile(file, json.encodeToString(Project.serializer(), stored).toByteArray())
        }
    }

    /** Renames the folder when the project name changed; the folder *is* the name. */
    private fun ensureFolderName(project: Project): File {
        val dir = directory(project.id)
        val desired = safeName(project.name)
        if (dir.name == desired) return dir
        val target = uniqueFolder(dir.parentFile ?: root(), desired, dir)
        if (runCatching { dir.renameTo(target) }.getOrDefault(false)) {
            folders[project.id] = target
            return target
        }
        return dir
    }

    /**
     * A project moved out of Projects, with the name it had and when it went.
     * [folder] is the folder inside [trashRoot]. 
     */
    /** One project's saved target-language choice, for a group summary. */
    data class GroupLanguage(val chosen: Boolean, val targetLanguage: String)

    data class Trashed(
        val folder: File,
        val name: String,
        val deletedAt: Long,
        val pages: Int,
        val translated: Boolean = false,
        /** The chapter's own language fields, resolved against Settings at display time. */
        val sourceLanguage: String = "",
        val targetLanguage: String = "English",
        val languagesChosen: Boolean = false,
        val isGroup: Boolean = false,
        val projectCount: Int = 0,
        val targetLanguages: List<GroupLanguage> = emptyList(),
    ) {
        fun language(defaultSource: String, defaultTarget: String): String =
            resolveLanguages(
                languagesChosen,
                sourceLanguage,
                targetLanguage,
                defaultSource,
                defaultTarget,
            ).second

        fun groupLanguage(defaultSource: String, defaultTarget: String): String =
            groupLanguageSummaryOf(targetLanguages, defaultSource, defaultTarget)
    }

    /**
     * Where deleted projects wait: `Trash/Projects` under the app's tree.
     *
     * Older builds put the project folders directly in `Trash/`; [ensureTrashLayout]
     * moves those into the new folder once, so both bins can sit side by side.
     */
    fun trashRoot(): File {
        ensureTrashLayout()
        return File(File(storageRoot(), TRASH), PROJECTS).apply { mkdirs() }
    }

    /** Where deleted instructions profiles wait: `Trash/Instructions`. */
    fun instructionTrashRoot(): File {
        ensureTrashLayout()
        return File(File(storageRoot(), TRASH), INSTRUCTIONS_DIR).apply { mkdirs() }
    }

    /**
     * Moves a project folder an older build left at `Trash/<name>` into
     * `Trash/Projects/<name>`, and leaves `Trash/Instructions` alone. Runs once
     * per storage root, so the first grant of phone storage migrates the public
     * tree too.
     */
    private fun ensureTrashLayout() {
        val root = File(storageRoot(), TRASH)
        val key = root.absolutePath
        if (trashLayoutRoot == key) return
        synchronized(this) {
            if (trashLayoutRoot == key) return
            val projects = File(root, PROJECTS).apply { mkdirs() }
            File(root, INSTRUCTIONS_DIR).mkdirs()
            root.listFiles()?.forEach { entry ->
                if (!entry.isDirectory || entry.name == PROJECTS || entry.name == INSTRUCTIONS_DIR) {
                    return@forEach
                }
                var target = File(projects, entry.name)
                var index = 2
                while (target.exists()) {
                    target = File(projects, "${entry.name} ($index)")
                    index++
                }
                val moved = runCatching { entry.renameTo(target) }.getOrDefault(false) ||
                    runCatching {
                        entry.copyRecursively(target, overwrite = false) &&
                            entry.deleteRecursively()
                    }.getOrDefault(false)
                if (moved) {
                    PipelineLog.line("storage: moved ${entry.name} into Trash/Projects")
                }
            }
            trashLayoutRoot = key
        }
    }

    /**
     * Removes a project from the list by moving its folder into `Trash/Projects/`,
     * so a wrong delete is recoverable. Nothing is copied when both live on the
     * same storage, which they do; the copy is only a fallback.
     */
    fun delete(project: Project) {
        if (project.id in deleting) return
        // Resolve the real folder before the deleting mark: directory() uses
        // that mark to refuse creating a folder for a project already in Trash.
        val dir = directory(project.id)
        if (!deleting.add(project.id)) return
        try {
            synchronized(this) {
                val stamp = SimpleDateFormat("yyMMdd-HHmmss", Locale.US).format(Date())
                var target = File(trashRoot(), "${dir.name} $stamp")
                var index = 2
                while (target.exists()) {
                    target = File(trashRoot(), "${dir.name} $stamp ($index)")
                    index++
                }
                if (!runCatching { dir.renameTo(target) }.getOrDefault(false)) {
                    if (!runCatching { dir.copyRecursively(target, overwrite = true) }.getOrDefault(false)) {
                        error("Could not move the folder for **${literalText(project.name)}** into the **Recycle bin**. Check free space and try again.")
                    }
                    if (!dir.deleteRecursively()) error("Could not remove the original folder for **${literalText(project.name)}** after copying it to the **Recycle bin**. Delete it from phone storage by hand.")
                }
                folders.remove(project.id)
                imageCache.evictAll()
            }
        } catch (error: Throwable) {
            // The move failed; the original folder may still be usable, so a
            // later save/delete may try again.
            deleting.remove(project.id)
            throw error
        }
    }

    /**
     * Moves a whole group and its contents into `Trash/Projects`, as one entry.
     * Every child project is marked deleting so a late page save cannot
     * recreate a folder inside Projects while the group is moving (1.480).
     */
    fun deleteGroup(group: ProjectGroup) {
        val dir = groupDirectory(group.name) ?: return
        val children = childProjects(dir)
        val marked = ArrayList<String>()
        for (project in children) {
            if (deleting.add(project.id)) marked += project.id
        }
        try {
            synchronized(this) {
                val stamp = SimpleDateFormat("yyMMdd-HHmmss", Locale.US).format(Date())
                var target = File(trashRoot(), "${dir.name} $stamp")
                var index = 2
                while (target.exists()) {
                    target = File(trashRoot(), "${dir.name} $stamp ($index)")
                    index++
                }
                if (!moveFolder(dir, target)) {
                    error("Could not move the group **${literalText(group.name)}** into the **Recycle bin**. Check free space and try again.")
                }
                for (project in children) folders.remove(project.id)
                imageCache.evictAll()
            }
        } catch (error: Throwable) {
            deleting.removeAll(marked.toSet())
            throw error
        }
    }

    /** The projects waiting in Trash, newest first. */
    fun trash(): List<Trashed> = trashRoot().listFiles()
        ?.filter { it.isDirectory }
        ?.mapNotNull { dir ->
            val project = read(dir)
            if (project != null) {
                Trashed(
                    folder = dir,
                    name = project.name,
                    deletedAt = deletedAtOf(dir),
                    pages = project.pages.size,
                    translated = project.translated,
                    sourceLanguage = project.sourceLanguage,
                    targetLanguage = project.targetLanguage,
                    languagesChosen = project.run.languagesChosen,
                )
            } else if (isGroupFolder(dir)) {
                val children = childProjects(dir)
                Trashed(
                    folder = dir,
                    name = groupNameOf(dir),
                    deletedAt = deletedAtOf(dir),
                    pages = children.sumOf { it.pages.size },
                    translated = readGroupMeta(dir).translated,
                    isGroup = true,
                    projectCount = children.size,
                    targetLanguages = children.map {
                        GroupLanguage(it.run.languagesChosen, it.targetLanguage)
                    },
                )
            } else {
                null
            }
        }
        ?.sortedByDescending { it.deletedAt }
        ?: emptyList()

    private fun deletedAtOf(dir: File): Long =
        deletedAtOfName(dir.name) ?: dir.lastModified()

    /**
     * The deletion time in a trash name: `<name> <yyMMdd-HHmmss>`, optionally
     * followed by " (2)" for a duplicate in the same second. A rename keeps the
     * old mtime, so the stamp is the deletion time.
     */
    private fun deletedAtOfName(name: String): Long? {
        val stamp = TRASH_STAMP.find(name)?.groupValues?.getOrNull(1) ?: return null
        return runCatching {
            SimpleDateFormat("yyMMdd-HHmmss", Locale.US).parse(stamp)?.time
        }.getOrNull()
    }

    /** The projects inside an archived group, for entering the group window (1.489). */
    fun archivedChildren(group: Archived): List<Archived> {
        if (!group.isGroup || !group.folder.isDirectory) return emptyList()
        val archivedAtByChild = readGroupMeta(group.folder).childArchivedAt
        return group.folder.listFiles()
            ?.filter { it.isDirectory && isProjectFolder(it) }
            ?.mapNotNull { dir ->
                val project = read(dir) ?: return@mapNotNull null
                Archived(
                    folder = dir,
                    name = project.name,
                    archivedAt = archivedAtByChild[dir.name] ?: group.archivedAt,
                    pages = project.pages.size,
                    translated = project.translated,
                    createdAt = project.createdAt,
                    sourceLanguage = project.sourceLanguage,
                    targetLanguage = project.targetLanguage,
                    languagesChosen = project.run.languagesChosen,
                )
            }
            ?.sortedBy { NaturalOrder.key(it.name) }
            ?: emptyList()
    }

    /** The projects inside a trashed group, for entering the Recycle bin group (1.489). */
    fun trashChildren(group: Trashed): List<Trashed> {
        if (!group.isGroup || !group.folder.isDirectory) return emptyList()
        return group.folder.listFiles()
            ?.filter { it.isDirectory && isProjectFolder(it) }
            ?.mapNotNull { dir ->
                val project = read(dir) ?: return@mapNotNull null
                Trashed(
                    folder = dir,
                    name = project.name,
                    deletedAt = group.deletedAt,
                    pages = project.pages.size,
                    translated = project.translated,
                    sourceLanguage = project.sourceLanguage,
                    targetLanguage = project.targetLanguage,
                    languagesChosen = project.run.languagesChosen,
                )
            }
            ?.sortedBy { NaturalOrder.key(it.name) }
            ?: emptyList()
    }

    /** Puts a trashed folder back under Projects, unique-named like a create. */
    fun restore(trashed: Trashed): Boolean {
        if (!trashed.folder.isDirectory) return false
        if (trashed.isGroup) return restoreGroupFolder(trashed.folder, trashed.name)
        // A folder whose scene cannot be read is not a project to put back;
        // moving it would leave an unsavable project and block its id.
        val restored = read(trashed.folder) ?: return false
        val target = uniqueChild(root(), safeName(trashed.name), trashed.folder)
        if (!moveFolder(trashed.folder, target)) return false
        imageCache.evictAll()
        deleting.remove(restored.id)
        folders[restored.id] = target
        if (restored.name != target.name) writeScene(target, restored.copy(name = target.name))
        // Restoring is using it: put it back at the top of a last-used list.
        touch(restored.id)
        return true
    }

    /** Deletes one trashed folder for good. */
    fun forget(trashed: Trashed): Boolean = trashed.folder.deleteRecursively()

    /** Empties `Trash/Projects` for good. Returns how many folders could not be removed. */
    fun emptyTrash(): Int =
        trashRoot().listFiles()?.count { it.isDirectory && !it.deleteRecursively() } ?: 0

    /**
     * A finished project moved out of Projects, with its name and when it went.
     * [folder] is the folder inside `Archived/`; [translated] is the project's
     * own mark, so the dialog can show it the way the list does.
     */
    data class Archived(
        val folder: File,
        val name: String,
        val archivedAt: Long,
        val pages: Int,
        val translated: Boolean = false,
        /** When the project was created, so "Newest first" means here what it means in the list (1.368). */
        val createdAt: Long = 0L,
        /** The chapter's own language fields, resolved against Settings at display time. */
        val sourceLanguage: String = "",
        val targetLanguage: String = "English",
        val languagesChosen: Boolean = false,
        val isGroup: Boolean = false,
        val projectCount: Int = 0,
        val targetLanguages: List<GroupLanguage> = emptyList(),
    ) {
        fun language(defaultSource: String, defaultTarget: String): String =
            resolveLanguages(
                languagesChosen,
                sourceLanguage,
                targetLanguage,
                defaultSource,
                defaultTarget,
            ).second

        fun groupLanguage(defaultSource: String, defaultTarget: String): String =
            groupLanguageSummaryOf(targetLanguages, defaultSource, defaultTarget)
    }

    /** Where finished projects wait, beside Projects in the app's tree. */
    fun archivedRoot(): File = File(storageRoot(), ARCHIVED).apply { mkdirs() }

    /**
     * Moves a project into `Archived/` so it leaves the list without being
     * deleted. The `deleting` mark keeps a page in flight from recreating the
     * folder after the move, exactly as the trash does.
     */
    fun archive(project: Project) {
        if (project.id in deleting) return
        val dir = directory(project.id)
        if (!deleting.add(project.id)) return
        try {
            synchronized(this) {
                val stamp = SimpleDateFormat("yyMMdd-HHmmss", Locale.US).format(Date())
                var target = File(archivedRoot(), "${dir.name} $stamp")
                var index = 2
                while (target.exists()) {
                    target = File(archivedRoot(), "${dir.name} $stamp ($index)")
                    index++
                }
                if (!runCatching { dir.renameTo(target) }.getOrDefault(false)) {
                    if (!runCatching { dir.copyRecursively(target, overwrite = true) }
                            .getOrDefault(false)
                    ) {
                        error("Could not move the folder for **${literalText(project.name)}** into **Archived**. Check free space and try again.")
                    }
                    if (!dir.deleteRecursively()) error("Could not remove the original folder for **${literalText(project.name)}** after copying it to **Archived**. Delete it from phone storage by hand.")
                }
                folders.remove(project.id)
                imageCache.evictAll()
            }
        } catch (error: Throwable) {
            // The move failed; the original folder may still be usable.
            deleting.remove(project.id)
            throw error
        }
    }

    /** Moves a whole group and its contents into `Archived/`, as one entry. */
    fun archiveGroup(group: ProjectGroup) {
        val dir = groupDirectory(group.name) ?: return
        val children = childProjects(dir)
        val marked = ArrayList<String>()
        for (project in children) {
            if (deleting.add(project.id)) marked += project.id
        }
        try {
            synchronized(this) {
                val stamp = SimpleDateFormat("yyMMdd-HHmmss", Locale.US).format(Date())
                var target = File(archivedRoot(), "${dir.name} $stamp")
                var index = 2
                while (target.exists()) {
                    target = File(archivedRoot(), "${dir.name} $stamp ($index)")
                    index++
                }
                if (!moveFolder(dir, target)) {
                    error("Could not move the group **${literalText(group.name)}** into **Archived**. Check free space and try again.")
                }
                // Every child is archived now; old per-child move-in stamps no
                // longer describe this archive (1.492).
                runCatching {
                    writeGroupMeta(target, readGroupMeta(target).copy(childArchivedAt = emptyMap()))
                }.onFailure { error ->
                    PipelineLog.line("archived group ${group.name}: could not reset child archive dates: ${error.message}")
                }
                for (project in children) folders.remove(project.id)
                imageCache.evictAll()
            }
        } catch (error: Throwable) {
            deleting.removeAll(marked.toSet())
            throw error
        }
    }

    /** The finished projects and groups waiting in Archived, newest first. */
    fun archived(): List<Archived> = archivedRoot().listFiles()
        ?.filter { it.isDirectory }
        ?.mapNotNull { dir ->
            val project = read(dir)
            if (project != null) {
                Archived(
                    folder = dir,
                    name = project.name,
                    archivedAt = deletedAtOf(dir),
                    pages = project.pages.size,
                    translated = project.translated,
                    createdAt = project.createdAt,
                    sourceLanguage = project.sourceLanguage,
                    targetLanguage = project.targetLanguage,
                    languagesChosen = project.run.languagesChosen,
                )
            } else if (isGroupFolder(dir)) {
                val children = childProjects(dir)
                Archived(
                    folder = dir,
                    name = groupNameOf(dir),
                    archivedAt = deletedAtOf(dir),
                    pages = children.sumOf { it.pages.size },
                    translated = readGroupMeta(dir).translated,
                    createdAt = readGroupMeta(dir).createdAt,
                    isGroup = true,
                    projectCount = children.size,
                    targetLanguages = children.map {
                        GroupLanguage(it.run.languagesChosen, it.targetLanguage)
                    },
                )
            } else {
                null
            }
        }
        ?.sortedByDescending { it.archivedAt }
        ?: emptyList()

    /**
     * Deletes every saved undo history folder (1.368): `history/` with its
     * `s-*.json.gz` entries and index, under Projects, Archived and the project
     * trash, in the active tree and the private stand-in. Returns how many
     * folders were removed, or -1 when any folder could not be read or deleted
     * (1.388: a partial failure is not reported as success).
     */
    fun clearHistoryFiles(): Int {
        var removed = 0
        var failed = false
        val roots = listOf(
            root(),
            archivedRoot(),
            trashRoot(),
            File(context.filesDir, "projects"),
            File(context.filesDir, ARCHIVED),
            File(File(context.filesDir, TRASH), PROJECTS),
            File(context.filesDir, TRASH),
        ).distinctBy { it.absolutePath }
        for (parent in roots) {
            if (!parent.isDirectory) continue
            val children = parent.listFiles()
            if (children == null) {
                failed = true
                continue
            }
            fun clearProject(dir: File) {
                val history = File(dir, HistoryStore.FOLDER)
                if (!history.isDirectory) return
                if (history.deleteRecursively()) {
                    removed++
                } else {
                    failed = true
                }
            }
            children.forEach { dir ->
                if (!dir.isDirectory) return@forEach
                if (isProjectFolder(dir)) {
                    clearProject(dir)
                } else {
                    // One group level: clear each contained project's history.
                    dir.listFiles()?.filter { it.isDirectory && isProjectFolder(it) }?.forEach(::clearProject)
                }
            }
        }
        return if (failed) -1 else removed
    }

    /**
     * Moves a folder back to Projects under a unique name and registers every
     * contained project. Group metadata keeps the actual restored folder name.
     */
    private fun restoreGroupFolder(folder: File, originalName: String): Boolean {
        val target = uniqueChild(root(), safeName(originalName), folder)
        if (!moveFolder(folder, target)) return false
        val children = target.listFiles()?.filter { it.isDirectory && isProjectFolder(it) }.orEmpty()
        val now = System.currentTimeMillis()
        for (child in children) {
            val project = read(child) ?: continue
            deleting.remove(project.id)
            folders[project.id] = child
        }
        val meta = readGroupMeta(target)
        writeGroupMeta(target, meta.copy(lastUsedAt = now))
        imageCache.evictAll()
        return true
    }

    /** Puts an archived folder back under Projects, unique-named like a create. */
    fun restoreArchived(entry: Archived): Boolean {
        if (!entry.folder.isDirectory) return false
        if (entry.isGroup) return restoreGroupFolder(entry.folder, entry.name)
        val restored = read(entry.folder) ?: return false
        val target = uniqueChild(root(), safeName(entry.name), entry.folder)
        if (!moveFolder(entry.folder, target)) return false
        imageCache.evictAll()
        deleting.remove(restored.id)
        folders[restored.id] = target
        if (restored.name != target.name) writeScene(target, restored.copy(name = target.name))
        // Restoring is using it: put it back at the top of a last-used list.
        touch(restored.id)
        return true
    }

    fun pageFile(projectId: String, page: Page): File = File(directory(projectId), "pages/${page.imageFile}")

    /**
     * Imported fonts live beside the project folders in phone storage, so they
     * survive an uninstall; before file access is granted they live in the
     * app's private folder and are copied out by [LemonViewModel.migrateLocalFonts].
     */
    fun fontsDir(): File =
        if (hasPublicAccess()) {
            File(PhoneStorage.root(context), "Fonts").apply { mkdirs() }
        } else {
            File(context.filesDir, "fonts").apply { mkdirs() }
        }

    /**
     * Models the app downloads (detection and OCR) live beside the projects too,
     * so a reinstall does not fetch 708 MB again; before the storage grant they
     * are private and are fetched again once it is given.
     */
    fun modelsDir(): File =
        if (hasPublicAccess()) {
            File(PhoneStorage.root(context), "Models").apply { mkdirs() }
        } else {
            File(context.filesDir, "models").apply { mkdirs() }
        }

    /**
     * The imported-font list lives beside the files, so a reinstall can rebuild
     * it: preferences are app data and are wiped by an uninstall, while
     * `Lemon MTL/Fonts` is not. Each line is `id|label|file name`.
     */
    fun writeFontManifest(fonts: List<lemon.mtl.model.LocalFont>) {
        if (!hasPublicAccess()) return
        runCatching {
            File(fontsDir(), FONT_MANIFEST).writeText(
                fonts.joinToString("\n") { "${it.id}|${it.label}|${File(it.file).name}" },
            )
        }
    }

    /** Fonts recorded by a previous install whose files still exist. */
    fun readFontManifest(): List<lemon.mtl.model.LocalFont> {
        if (!hasPublicAccess()) return emptyList()
        val file = File(fontsDir(), FONT_MANIFEST)
        if (!file.isFile) return emptyList()
        return runCatching {
            file.readLines().mapNotNull { line ->
                val parts = line.split('|')
                if (parts.size < 3) return@mapNotNull null
                // A bare name only: the manifest sits on shared storage, and
                // "../../DCIM/x" would register a file the app may later
                // delete when the font is removed.
                if (!SceneFiles.isSafe(parts[2])) return@mapNotNull null
                val font = File(fontsDir(), parts[2])
                if (!font.isFile) return@mapNotNull null
                lemon.mtl.model.LocalFont(parts[0], parts[1], font.absolutePath)
            }
        }.getOrDefault(emptyList())
    }

    fun cleanupFile(projectId: String, page: Page): File? =
        page.cleanupFile?.let { File(directory(projectId), "cleanup/$it") }

    fun maskFile(projectId: String, page: Page): File? =
        page.maskFile?.let { File(directory(projectId), "masks/$it") }

    /**
     * Deletes cleanup overlays and masks no page refers to any more.
     *
     * Replaced overlays stay on disk so undo can point back at them; once the
     * project is closed (history cleared) those files are only taking space.
     * Called when a project is opened, before any editing.
     *
     * [keepCleanup] and [keepMask] are the names a stored undo history still
     * points at: with persistence on, those overlays are *not* orphans, and
     * deleting one would make the first undo after reopening paint over the
     * page with a missing file.
     */
    fun sweep(
        project: Project,
        keepCleanup: Set<String> = emptySet(),
        keepMask: Set<String> = emptySet(),
    ) {
        val dir = directory(project.id)
        val cleanups = HashSet(keepCleanup)
        val masks = HashSet(keepMask)
        for (page in project.pages) {
            page.cleanupFile?.let { cleanups += it }
            page.maskFile?.let { masks += it }
        }
        File(dir, "cleanup").listFiles()?.forEach { file ->
            if (file.isFile && file.name !in cleanups) file.delete()
        }
        File(dir, "masks").listFiles()?.forEach { file ->
            if (file.isFile && file.name !in masks) file.delete()
        }
    }

    /**
     * The folder a page file is written into. A deleted project must not get a
     * fresh folder here: [directory] deliberately returns a path without
     * creating it for an id in Trash, and mkdirs() undid that, leaving an
     * orphan folder beside the project list.
     */
    private fun writeDir(projectId: String, child: String): File {
        check(projectId !in deleting) { "This project was deleted, so no more files can be saved for it." }
        return File(directory(projectId), child).apply { mkdirs() }
    }

    fun newPageFile(projectId: String, pageId: String, extension: String): File {
        val dir = writeDir(projectId, "pages")
        return File(dir, "$pageId.$extension")
    }

    /**
     * A fresh name every time an overlay is written.
     *
     * The name is part of the page state and of the bitmap cache key, so a
     * brush stroke that kept the old name would leave the canvas showing the
     * previous overlay until the page was reopened. Overlays are not deleted
     * as they are replaced: undo points at them. [sweep] removes the ones no
     * page refers to any more, when the project is opened.
     */
    fun newCleanupFile(projectId: String, pageId: String): File {
        val dir = writeDir(projectId, "cleanup")
        return File(dir, "$pageId-${System.currentTimeMillis()}.png")
    }

    fun newMaskFile(projectId: String, pageId: String): File {
        val dir = writeDir(projectId, "masks")
        // A fresh name per write, like a cleanup overlay: undo points at the
        // previous mask file, and overwriting the name would turn "undo the
        // mask" into "keep the new one". The canvas also watches the name, so
        // a re-masked page redraws its mask layer at once.
        return File(dir, "$pageId-${System.currentTimeMillis()}.png")
    }

    fun pageBitmap(projectId: String, page: Page): Bitmap? {
        val file = pageFile(projectId, page)
        if (!file.isFile) return null
        // The file's stamp belongs in the key: a restore or an outside tool can
        // replace a page image under the same name, and the cache would serve
        // the old one for the rest of the process.
        val key = "page:${projectId}:${page.id}:${page.imageFile}:" +
            "${file.length()}:${file.lastModified()}"
        imageCache.get(key)?.let { return it }
        val bitmap = decode(file, maxOf(page.width, page.height)) ?: return null
        imageCache.put(key, bitmap)
        return bitmap
    }

    /**
     * The detection mask, decoded at no more than the page's own size.
     *
     * It is written at half scale by the app, so the bound only matters when a
     * file was replaced outside it; it keeps a hostile mask from allocating
     * more than the page itself would.
     */
    fun maskBitmap(projectId: String, page: Page): Bitmap? {
        val file = maskFile(projectId, page) ?: return null
        if (!file.isFile) return null
        return decode(file, maxOf(page.width, page.height))
    }

    fun cleanupBitmap(projectId: String, page: Page): Bitmap? {
        val file = cleanupFile(projectId, page) ?: return null
        if (!file.isFile) return null
        // lastModified as well as length: an overwrite that keeps the same byte
        // count would otherwise be served from the cache forever.
        val key = "cleanup:${projectId}:${page.id}:${file.length()}:${file.lastModified()}"
        imageCache.get(key)?.let { return it }
        val bitmap = decode(file, maxOf(page.width, page.height)) ?: return null
        imageCache.put(key, bitmap)
        return bitmap
    }

    fun invalidate(page: Page) {
        imageCache.snapshot().keys
            .filter { it.contains(":${page.id}:") }
            .forEach { imageCache.remove(it) }
    }

    fun clearCache() = imageCache.evictAll()

    /**
     * Reads a bitmap without trusting the file's declared size.
     *
     * A JPEG can claim 20,000 px in a few hundred kilobytes, and decoding it
     * at native size allocates gigabytes before anything is drawn. The decode
     * is sampled down to [maxEdge] (never past the page a scene allows) and
     * scaled the rest of the way, so a broken or hostile file costs one page's
     * memory at worst.
     */
    private fun decode(file: File, maxEdge: Int = SceneFiles.MAX_PAGE_EDGE): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        val target = maxEdge.coerceIn(1, SceneFiles.MAX_PAGE_EDGE)
        val options = BitmapFactory.Options().apply {
            inSampleSize = SceneFiles.sampleSize(bounds.outWidth, bounds.outHeight, target)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, options)
            ?: return@runCatching null
        val scaled = if (maxOf(decoded.width, decoded.height) > target) {
            val scale = target.toFloat() / maxOf(decoded.width, decoded.height)
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true,
            ).also { if (it !== decoded) decoded.recycle() }
        } else {
            decoded
        }
        if (scaled.config == Bitmap.Config.ARGB_8888) scaled
        else scaled.copy(Bitmap.Config.ARGB_8888, false).also { scaled.recycle() }
    }.getOrNull()

    private fun safeName(name: String): String {
        val cleaned = name.trim()
            .map { if (it in "<>:\"/\\|?*" || it.isISOControl()) '_' else it }
            .joinToString("")
            .trim()
            .trimEnd('.')
        return cleaned.ifBlank { "Project" }.take(60)
    }

    /**
     * Reads one scene, with a byte cap: a corrupt or hand-edited
     * `project.json` of gigabytes must not be read into the heap on startup.
     * The page edges are clamped separately.
     */
    private fun decodeScene(file: File): Project? {
        if (file.length() > MAX_SCENE_BYTES) {
            PipelineLog.line("project ${file.parentFile?.name}: project.json is too large, skipped")
            return null
        }
        return runCatching {
            json.decodeFromString(Project.serializer(), file.readText().removePrefix("\uFEFF"))
        }.getOrNull()
    }

    private fun uniqueChild(parent: File, name: String, except: File? = null): File {
        var candidate = File(parent, name)
        var index = 2
        while (candidate.exists() && candidate.absolutePath != except?.absolutePath) {
            candidate = File(parent, "$name ($index)")
            index++
        }
        return candidate
    }

    private fun uniqueFolder(root: File, name: String, except: File? = null): File {
        val candidate = uniqueChild(root, name, except)
        candidate.mkdirs()
        return candidate
    }

    private fun moveFolder(source: File, target: File): Boolean {
        if (runCatching { source.renameTo(target) }.getOrDefault(false)) return true
        return runCatching {
            source.copyRecursively(target, overwrite = false) && source.deleteRecursively()
        }.getOrDefault(false)
    }

    companion object {
        private const val GROUP_META = ".group.json"
        private const val FONT_MANIFEST = "fonts.txt"
        private const val PROJECTS = "Projects"
        private const val TRASH = "Trash"
        private const val ARCHIVED = "Archived"
        private const val INSTRUCTIONS_DIR = "Instructions"

        /** Marks the one-time copy of the pre-grant profiles (1.227). */
        private const val INSTRUCTIONS_MIGRATED = ".instructions-migrated"

        /** A guidance copy pass that did not finish; retried (1.230). */
        private const val INSTRUCTIONS_MIGRATING = ".instructions-migrating"

        /** The longest profile name, file extension aside (1.229). */
        private const val MAX_PROFILE_NAME = 60

        /** The stamp a trash entry's name ends with (1.222). */
        private val TRASH_STAMP = Regex("""(\d{6}-\d{6})(?: \(\d+\))?$""")

        /** A scene bigger than this is corrupt or hostile; do not read it. */
        private const val MAX_SCENE_BYTES = 32L * 1024 * 1024

        /** The profile a fresh install starts in, and the one the old file became. */
        const val DEFAULT_INSTRUCTION_PROFILE = "Default"
    }
}
