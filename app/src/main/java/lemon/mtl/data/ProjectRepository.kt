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
import lemon.mtl.domain.PageNames
import lemon.mtl.domain.StageMerge
import lemon.mtl.domain.groupLanguageSummary
import lemon.mtl.domain.instructionMigrationAction
import lemon.mtl.domain.uniqueName
import lemon.mtl.domain.wordCount
import lemon.mtl.model.Project
import lemon.mtl.model.RunChoices
import lemon.mtl.model.pinLegacyProfile
import lemon.mtl.model.resolveLanguages
import lemon.mtl.model.Stage
import lemon.mtl.model.TextLayer
import lemon.mtl.model.newId
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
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
 * folder; a clash within the same list level gets " (2)". Root groups and root
 * projects share `Projects/`, and projects inside one group share that group's
 * folder; a group and its child project, or projects in different groups, may
 * share a name (1.572). Guidance profile names are checked only on a
 * project-archive import carrying guidance (1.571).
 */
class ProjectRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    /** project id -> folder, so renames and saves do not rescan the tree. */
    private val folders = ConcurrentHashMap<String, File>()

    /** What restoring a project's missing profile backups did (1.540). */
    data class ProfileRestore(
        val restored: List<String> = emptyList(),
        val failed: List<String> = emptyList(),
    )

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

    /** Serializes profile backup restores with live profile writes (1.551). */
    private val profileFileLock = Any()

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
        val dir = uniqueFolder(root(), uniqueProjectFolderName(root(), clean))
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
        /** A project whose `project.json` is gone, with its pages still there. */
        val damaged: Boolean = false,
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
     * manager looks like - and image or damaged project folders kept inside an
     * existing group (a damaged folder is offered for recovery). Images inside
     * a nested project are not counted: only what the folder holds itself.
     */
    fun strays(): List<Adoptable> {
        val entries = ArrayList<Adoptable>()
        root().listFiles()
            ?.filter { it.isDirectory && !isProjectFolder(it) && !isGroupFolder(it) }
            ?.sortedBy { NaturalOrder.key(it.name) }
            ?.forEach { dir -> adoptable(dir)?.let(entries::add) }
        groups().sortedBy { NaturalOrder.key(it.name) }.forEach { group ->
            entries += adoptablesInside(group.folder, group.name)
        }
        return entries
    }

    /** The adoptable folders directly inside [folder], for the window's drill-down. */
    fun adoptableChildren(folder: File): List<Adoptable> = adoptablesInside(folder, null)

    /**
     * Image folders directly inside [parent], as entries of [group] when it is
     * one. A folder with `pages/` but no `project.json` is listed as damaged
     * here too, so recovery works inside groups and entered containers (1.551).
     */
    private fun adoptablesInside(parent: File, group: String?): List<Adoptable> =
        parent.listFiles()
            ?.filter { it.isDirectory && !isProjectFolder(it) }
            ?.sortedBy { NaturalOrder.key(it.name) }
            ?.mapNotNull { dir ->
                val pagesDir = File(dir, "pages")
                if (pagesDir.isDirectory) {
                    val pages = imageFiles(pagesDir).size
                    if (pages > 0) {
                        Adoptable(dir, dir.name, pages, emptyList(), group, damaged = true)
                    } else {
                        null
                    }
                } else {
                    val pages = imageFiles(dir).size
                    if (pages > 0) Adoptable(dir, dir.name, pages, emptyList(), group) else null
                }
            }
            .orEmpty()

    /** One candidate folder: its own images and the subfolders that could be projects. */
    private fun adoptable(dir: File): Adoptable? {
        // A folder holding pages/ is a project whose scene file is gone, never
        // a container: its cleanup/ and masks/ must not become "projects".
        val pagesDir = File(dir, "pages")
        if (pagesDir.isDirectory) {
            val pages = imageFiles(pagesDir).size
            return if (pages > 0) {
                Adoptable(dir, dir.name, pages, emptyList(), damaged = true)
            } else {
                null
            }
        }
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
    fun adopt(
        entry: Adoptable,
        targetLanguage: String,
        instructionProfile: String = "",
        onProgress: (Float) -> Unit = {},
    ): AdoptResult = synchronized(this) {
        var projectsAdded = 0
        var groupsAdded = 0
        var stranded = 0
        // A damaged project is recovered, never adopted as a container.
        if (entry.damaged) return@synchronized AdoptResult(0, 0)
        onProgress(0.05f)
        if (entry.group != null) {
            // Already inside its group: only the project metadata is missing.
            val parent = entry.folder.parentFile ?: root()
            val name = uniqueProjectFolderName(
                parent,
                entry.folder.name,
                except = entry.folder,
                excludingDirs = listOf(entry.folder),
            )
            val folder = if (name == entry.folder.name) {
                entry.folder
            } else {
                val moved = File(parent, name)
                if (!moveFolder(entry.folder, moved)) return@synchronized AdoptResult(0, 0)
                moved
            }
            if (adoptImages(folder, folder.name, targetLanguage, instructionProfile) != null) projectsAdded++
            imageCache.evictAll()
            onProgress(0.95f)
            return@synchronized AdoptResult(projectsAdded, groupsAdded)
        }
        if (entry.children.isEmpty()) {
            val parent = entry.folder.parentFile ?: root()
            val name = uniqueProjectFolderName(
                parent,
                entry.folder.name,
                except = entry.folder,
                excludingDirs = listOf(entry.folder),
            )
            val folder = if (name == entry.folder.name) {
                entry.folder
            } else {
                val moved = File(parent, name)
                if (!moveFolder(entry.folder, moved)) return@synchronized AdoptResult(0, 0)
                moved
            }
            if (adoptImages(folder, folder.name, targetLanguage, instructionProfile) != null) projectsAdded++
            onProgress(0.95f)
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
        for ((childIndex, child) in entry.children.withIndex()) {
            val childName = uniqueProjectFolderName(
                groupDir,
                child.name,
                except = child,
                excludingDirs = listOf(child),
            )
            val target = if (child.parentFile?.absolutePath == groupDir.absolutePath && childName == child.name) {
                child
            } else {
                val moved = File(groupDir, childName)
                if (!moveFolder(child, moved)) continue
                moved
            }
            if (adoptImages(target, target.name, targetLanguage, instructionProfile) != null) projectsAdded++
            onProgress(0.1f + 0.7f * (childIndex + 1) / entry.children.size.coerceAtLeast(1))
        }
        if (entry.pages > 0) {
            // The container's own images need a folder of their own inside the group.
            val ownName = uniqueProjectFolderName(
                groupDir,
                entry.name,
                except = entry.folder,
                excludingDirs = listOf(entry.folder),
            )
            val folder = File(groupDir, ownName)
            folder.mkdirs()
            for (image in imageFiles(entry.folder)) {
                if (!moveFile(image, File(folder, image.name))) stranded++
            }
            if (adoptImages(folder, folder.name, targetLanguage, instructionProfile) != null) projectsAdded++
        }
        onProgress(0.95f)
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
     * Adopts one folder found inside a container as a root project (1.525):
     * the folder moves out to `Projects/` and its images into its own
     * `pages/`. No group is made for the container.
     */
    fun adoptToRoot(
        entry: Adoptable,
        targetLanguage: String,
        instructionProfile: String = "",
        onProgress: (Float) -> Unit = {},
    ): Project? = synchronized(this) {
        if (entry.damaged) return@synchronized null
        onProgress(0.1f)
        val targetName = uniqueProjectFolderName(
            root(),
            entry.name,
            except = entry.folder,
            excludingDirs = listOf(entry.folder),
        )
        val target = File(root(), targetName)
        if (!moveFolder(entry.folder, target)) return@synchronized null
        onProgress(0.5f)
        val project = adoptImages(target, target.name, targetLanguage, instructionProfile)
        onProgress(0.9f)
        imageCache.evictAll()
        project
    }

    /**
     * One folder of images becomes a project in place: its images move into the
     * project's `pages/` (the layout every reader and sweep expects), nothing is
     * duplicated, and `project.json` is the only file written.
     */
    private fun adoptImages(
        folder: File,
        name: String,
        targetLanguage: String,
        instructionProfile: String,
    ): Project? {
        val images = imageFiles(folder)
        if (images.isEmpty()) return null
        // Only files that decode are taken; an unreadable one is left alone.
        val readable = images.mapNotNull { file ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                null
            } else {
                Triple(file, bounds.outWidth, bounds.outHeight)
            }
        }
        if (readable.isEmpty()) return null
        val pagesDir = File(folder, "pages").apply { mkdirs() }
        val projectId = newId("p")
        folders[projectId] = folder
        val pages = readable.mapIndexedNotNull { index, (file, width, height) ->
            // The id is generated first so the file can be moved straight to its
            // numbered name (1.529); an adopted folder is in the picker's order,
            // which the number records.
            val pageId = newId("pg")
            val extension = file.extension.ifBlank { "png" }
            val target = File(pagesDir, PageNames.pageImageName(index + 1, pageId, extension))
            if (!moveFile(file, target)) return@mapIndexedNotNull null
            Page(
                id = pageId,
                label = file.name.substringBeforeLast('.').ifBlank { "Page ${index + 1}" },
                imageFile = target.name,
                width = SceneFiles.clampEdge(width),
                height = SceneFiles.clampEdge(height),
            )
        }
        if (pages.isEmpty()) {
            folders.remove(projectId)
            return null
        }
        val now = System.currentTimeMillis()
        val project = Project(
            id = projectId,
            name = name,
            createdAt = now,
            lastUsedAt = now,
            targetLanguage = targetLanguage,
            // A new project pins the active profile once (1.573); a blank name
            // is the explicit `None` choice.
            run = RunChoices(instructionsChosen = true, instructionsProfile = instructionProfile),
            pages = pages,
        )
        save(project)
        return project
    }

    /** What a recovery found: the project, and whether the undo history supplied its scene. */
    data class Recovered(val project: Project?, val fromHistory: Boolean)

    /**
     * Rebuilds a project whose `project.json` was deleted (1.525).
     *
     * The saved current-scene snapshot comes first when the history has one
     * (1.551): it is the only surviving copy of the text, translations,
     * typography and page order. An older folder without it falls back to the
     * newest readable undo snapshot (the state before the latest edit), then
     * redo entries. If recovery changes the project id or name, stored history
     * entries are rewritten to match (1.551). A folder of pages alone is the
     * last resort: it keeps the artwork and re-attaches the newest cleanup
     * overlay and mask per page, which the open-time sweep would otherwise
     * delete as unreferenced (1.526). When [toRoot] is true (a damaged folder
     * inside an entered container) the folder is moved out to `Projects/`
     * first, so the recovered project appears in the project list (1.552).
     */
    fun recover(
        entry: Adoptable,
        targetLanguage: String,
        instructionProfile: String = "",
        toRoot: Boolean = false,
        onProgress: (Float) -> Unit = {},
    ): Recovered = synchronized(this) {
        val sourceFolder = entry.folder
        val folder = if (toRoot) {
            val targetName = uniqueProjectFolderName(
                root(),
                entry.name,
                except = sourceFolder,
                excludingDirs = listOf(sourceFolder),
            )
            val target = File(root(), targetName)
            if (!moveFolder(sourceFolder, target)) return@synchronized Recovered(null, false)
            target
        } else {
            sourceFolder
        }
        onProgress(0.05f)
        val scene = HistoryStore(this).latestScene(folder)
        if (scene != null) {
            // Its stored id belongs to this project; mint a new one only if
            // another folder still claims it.
            val owner = folders[scene.id]
            val id = if (owner != null && owner.absolutePath != folder.absolutePath) {
                newId("p")
            } else {
                scene.id
            }
            val recovered = scene.copy(id = id, name = folder.name).pinLegacyProfile(instructionProfile)
            folders[recovered.id] = folder
            onProgress(0.5f)
            writeScene(folder, recovered)
            if (scene.id != id || scene.name != folder.name) {
                val rewritten = HistoryStore(this).reassignProject(folder, scene.id, id, folder.name)
                if (!rewritten) {
                    PipelineLog.line("recover: could not rewrite history for ${folder.name}; history dropped")
                }
            }
            onProgress(0.9f)
            imageCache.evictAll()
            return@synchronized Recovered(recovered, true)
        }
        val rebuilt = rebuildFromPages(folder, targetLanguage, instructionProfile)
        if (rebuilt == null && toRoot && folder != sourceFolder) {
            // Nothing could be recovered; put the folder back where it came from.
            runCatching { moveFolder(folder, sourceFolder) }
            return@synchronized Recovered(null, false)
        }
        onProgress(0.9f)
        imageCache.evictAll()
        Recovered(rebuilt, false)
    }

    /** The last resort of [recover]: a project from the images in `pages/`. */
    private fun rebuildFromPages(
        folder: File,
        targetLanguage: String,
        instructionProfile: String,
    ): Project? {
        val images = imageFiles(File(folder, "pages"))
        val pages = images.mapIndexedNotNull { index, file ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@mapIndexedNotNull null
            Page(
                // The image is named after the page it belonged to, and the
                // cleanup overlays and masks are named after that same id, so
                // the id has to survive the rebuild (1.526).
                id = pageIdOf(file) ?: newId("pg"),
                label = file.name.substringBeforeLast('.').ifBlank { "Page ${index + 1}" },
                imageFile = file.name,
                width = SceneFiles.clampEdge(bounds.outWidth),
                height = SceneFiles.clampEdge(bounds.outHeight),
            )
        }
        if (pages.isEmpty()) return null
        // Files are named `<pageId>-<millis>.png`, so a page's newest overlay and
        // mask can be found again without the scene that named them.
        val cleanup = latestPerPage(File(folder, "cleanup"))
        val masks = latestPerPage(File(folder, "masks"))
        // Text boxes are keyed by the page id that survives in the image name,
        // so a project.json lost on its own gives them back too. The legacy
        // combined snapshot (`<project name> profile.txt`, 1.534-1.539) is
        // read as own guidance only; literal profile backups are named after
        // profiles and the slot manifest saved beside them restores the named
        // profile links (1.551).
        val guidance = SceneSplit.readLegacySnapshot(folder, folder.name).orEmpty()
        val slots = SceneSplit.readProfileSlots(folder)
        val hasNamedSlots = slots != null && (slots.primary.isNotBlank() || slots.secondary.isNotBlank())
        val attached = pages.map { page ->
            page.copy(
                cleanupFile = cleanup[page.id],
                maskFile = masks[page.id],
                text = SceneSplit.readTextBoxes(folder, page.id).orEmpty(),
            )
        }
        val now = System.currentTimeMillis()
        val run = when {
            hasNamedSlots -> {
                // A slot set written while the project still followed Settings
                // (no chosen marker and a blank primary) is pinned once now
                // (1.573); a chosen blank primary is an explicit `None`.
                val primary = slots!!.primary.ifBlank {
                    if (!slots.instructionsChosen) instructionProfile else ""
                }
                RunChoices(
                    instructionsChosen = slots.instructionsChosen || primary.isNotBlank(),
                    instructionsProfile = primary,
                    instructionsProfile2 = slots.secondary,
                )
            }
            guidance.isNotBlank() -> RunChoices(instructionsChosen = true)
            else -> RunChoices(instructionsChosen = true, instructionsProfile = instructionProfile)
        }
        val ownText = hasNamedSlots && slots!!.instructionsChosen && slots.primary.isBlank()
        val project = Project(
            id = newId("p"),
            name = folder.name,
            createdAt = now,
            lastUsedAt = now,
            targetLanguage = targetLanguage,
            instructions = if (hasNamedSlots && !ownText) "" else guidance,
            // Guidance found in a .txt is the chapter's own: no profile is named
            // in a missing scene, so mark it chosen or it would be ignored.
            run = run,
            pages = attached,
        )
        folders[project.id] = folder
        save(project)
        return project
    }

    /**
     * The page id an image file was named after, when it carries one.
     *
     * [PageNames.pageIdOf] reads all four shapes (`pg-a1b2c3d4.png`,
     * `pg-0003-pg-a1b2c3d4.png`, `0003-a1b2c3d4.png` and
     * `0003-pg-a1b2c3d4.png`). The id is what the cleanup overlays and masks
     * are named after - a freshly generated id could never match them, and the
     * overlay was swept (1.526, 1.527).
     */
    private fun pageIdOf(file: File): String? =
        PageNames.pageIdOf(file.name)?.takeIf { SceneFiles.isSafe(it) }

    /** The newest `<pageId>-<millis>.<ext>` file per page id in [dir]. */
    private fun latestPerPage(dir: File): Map<String, String> {
        val newest = HashMap<String, Pair<Long, String>>()
        dir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val stem = file.name.substringBeforeLast('.')
            val pageId = stem.substringBeforeLast('-', "")
            val stamp = stem.substringAfterLast('-').toLongOrNull() ?: return@forEach
            if (pageId.isEmpty() || !SceneFiles.isSafe(file.name)) return@forEach
            val current = newest[pageId]
            if (current == null || stamp > current.first) newest[pageId] = stamp to file.name
        }
        return newest.mapValues { it.value.second }
    }

    fun touchGroup(name: String, at: Long = System.currentTimeMillis()): Boolean = synchronized(this) {
        val dir = groupDirectory(name) ?: return@synchronized false
        writeGroupMeta(dir, readGroupMeta(dir).copy(lastUsedAt = at))
        true
    }

    fun renameGroup(name: String, newName: String, onProgress: (Float) -> Unit = {}): String? = synchronized(this) {
        val dir = groupDirectory(name) ?: return@synchronized null
        val clean = safeName(newName)
        if (clean == dir.name) return@synchronized dir.name
        onProgress(0.1f)
        val target = File(
            root(),
            uniqueProjectFolderName(root(), clean, except = dir, excludingDirs = listOf(dir)),
        )
        if (!moveFolder(dir, target)) return@synchronized null
        onProgress(0.8f)
        val oldParent = dir.absolutePath + File.separator
        folders.entries.forEach { entry ->
            if (entry.value.absolutePath.startsWith(oldParent)) {
                folders[entry.key] = File(target, entry.value.name)
            }
        }
        onProgress(0.95f)
        target.name
    }

    /**
     * Moves a project into [groupName] (or back to Projects with null), keeping
     * its folder name unless the destination already has that name. A clash
     * gets " (2)" and the scene's name follows its folder (1.480).
     */
    fun moveToGroup(
        project: Project,
        groupName: String?,
        onProgress: (Float) -> Unit = {},
    ): Project? = synchronized(this) {
        val targetParent = if (groupName == null) root() else groupDirectory(groupName) ?: return@synchronized null
        moveProjectToParent(project, targetParent, onProgress)
    }

    /**
     * Moves an active project straight into an archived group (1.489), so a
     * finished project can join a finished group without restoring and
     * archiving the group again. The moved project becomes part of that
     * archived group and leaves the active project list.
     */
    fun moveToArchivedGroup(
        project: Project,
        group: Archived,
        onProgress: (Float) -> Unit = {},
    ): Project? = synchronized(this) {
        if (!group.isGroup || !group.folder.isDirectory || !isGroupFolder(group.folder)) {
            return@synchronized null
        }
        val moved = moveProjectToParent(project, group.folder) { inner ->
            onProgress(inner * 0.8f)
        } ?: return@synchronized null
        val destination = folders[moved.id]
        if (destination != null) {
            val now = System.currentTimeMillis()
            onProgress(0.85f)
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
            onProgress(0.95f)
        }
        moved
    }

    private fun moveProjectToParent(
        project: Project,
        targetParent: File,
        onProgress: (Float) -> Unit = {},
    ): Project? {
        if (project.id in deleting) return null
        onProgress(0.05f)
        val source = folders[project.id]?.takeIf { it.isDirectory } ?: directory(project.id)
        if (source.parentFile?.absolutePath == targetParent.absolutePath) {
            return read(source) ?: project
        }
        if (!deleting.add(project.id)) return null
        val target = try {
            val destName = uniqueProjectFolderName(
                targetParent,
                source.name,
                except = source,
                excludingDirs = listOf(source),
            )
            val dest = File(targetParent, destName)
            if (!moveFolder(source, dest)) return null
            onProgress(0.5f)
            folders[project.id] = dest
            dest
        } finally {
            deleting.remove(project.id)
        }
        val scene = read(target) ?: project
        if (scene.name != target.name) {
            writeScene(target, scene.copy(name = target.name))
        }
        onProgress(0.85f)
        imageCache.evictAll()
        return read(target)
    }

    fun ungroupProject(project: Project, onProgress: (Float) -> Unit = {}): Project? =
        moveToGroup(project, null, onProgress)

    fun disbandGroup(name: String, onProgress: (Float) -> Unit = {}): Boolean = synchronized(this) {
        val dir = groupDirectory(name) ?: return@synchronized false
        val childDirs = dir.listFiles()?.filter { it.isDirectory && isProjectFolder(it) }.orEmpty()
        onProgress(0.05f)
        for ((index, child) in childDirs.withIndex()) {
            val scene = read(child) ?: return@synchronized false
            if (!deleting.add(scene.id)) return@synchronized false
            try {
                val target = File(
                    root(),
                    uniqueProjectFolderName(root(), child.name, except = child, excludingDirs = listOf(child)),
                )
                if (!moveFolder(child, target)) {
                    deleting.remove(scene.id)
                    return@synchronized false
                }
                folders[scene.id] = target
                if (scene.name != target.name) writeScene(target, scene.copy(name = target.name))
                onProgress(0.1f + 0.8f * (index + 1) / childDirs.size)
            } finally {
                deleting.remove(scene.id)
            }
        }
        groupMetaFile(dir).delete()
        // Keep any foreign leftover; only an empty shell disappears.
        if (dir.listFiles().orEmpty().isEmpty()) dir.delete()
        imageCache.evictAll()
        onProgress(0.95f)
        true
    }

    /**
     * Undoes a disband (1.564): recreates the group with its original metadata
     * and moves each captured project back under its original name. The exact
     * group name is used when no project or group folder holds it (a same-named
     * guidance profile does not block it, 1.569); a folder conflict gets a
     * numbered fallback. Returns false before creating the group if any project
     * is missing, or after a move fails.
     */
    fun restoreDisbandedGroup(
        group: ProjectGroup,
        originalNames: Map<String, String>,
        onProgress: (Float) -> Unit = {},
    ): Boolean = synchronized(this) {
        onProgress(0.05f)
        val children = ArrayList<Pair<String, File>>(group.projectIds.size)
        for (id in group.projectIds) {
            val source = folders[id]?.takeIf { it.isDirectory }
                ?: run {
                    scan()
                    folders[id]?.takeIf { it.isDirectory }
                }
            if (source == null || read(source) == null) {
                PipelineLog.line("group ${group.name}: could not find project $id to restore")
                return@synchronized false
            }
            children += id to source
        }
        val dir = uniqueFolder(root(), uniqueProjectFolderName(root(), safeName(group.name)))
        writeGroupMeta(
            dir,
            GroupMeta(
                translated = group.translated,
                createdAt = group.createdAt,
                lastUsedAt = group.lastUsedAt,
            ),
        )
        var failed = false
        for ((index, child) in children.withIndex()) {
            val (id, source) = child
            val project = read(source) ?: run {
                failed = true
                continue
            }
            val wanted = safeName(originalNames[id] ?: project.name)
            val target = uniqueChild(dir, wanted, except = source)
            if (!moveFolder(source, target)) {
                failed = true
                continue
            }
            folders[id] = target
            val scene = read(target) ?: project
            if (scene.name != target.name) {
                writeScene(target, scene.copy(name = target.name))
            }
            onProgress(0.1f + 0.8f * (index + 1) / children.size.coerceAtLeast(1))
        }
        imageCache.evictAll()
        onProgress(0.95f)
        !failed
    }

    fun duplicateGroup(
        name: String,
        onProgress: (Float) -> Unit = {},
    ): ProjectGroup? = synchronized(this) {
        val sourceDir = groupDirectory(name) ?: return@synchronized null
        val base = safeName(sourceDir.name)
        val originals = childProjects(sourceDir).distinctBy { it.id }
        val targetDir = File(root(), uniqueDuplicateName(base, root()))
        onProgress(0.05f)
        if (!runCatching { sourceDir.copyRecursively(targetDir, overwrite = false) }.getOrDefault(false)) {
            return@synchronized null
        }
        onProgress(0.5f)
        val now = System.currentTimeMillis()
        try {
            val copiedChildren = targetDir.listFiles()?.filter { it.isDirectory && isProjectFolder(it) }.orEmpty()
            for ((childIndex, child) in copiedChildren.withIndex()) {
                val oldScene = originals.firstOrNull { it.name == child.name }
                    ?: read(child) ?: continue
                val history = runCatching { HistoryStore(this).read(oldScene) }.getOrNull()
                val newId = newId("p")
                val newName = uniqueProjectFolderName(
                    targetDir,
                    child.name,
                    except = child,
                    excludingDirs = listOf(child),
                )
                val childDir = if (newName == child.name) {
                    child
                } else {
                    val moved = File(targetDir, newName)
                    if (!moveFolder(child, moved)) error("could not rename duplicated child")
                    moved
                }
                val scene = oldScene.copy(id = newId, name = childDir.name, createdAt = now, lastUsedAt = now)
                File(childDir, HistoryStore.FOLDER).deleteRecursively()
                writeScene(childDir, scene)
                folders[newId] = childDir
                history?.snapshot?.let { snapshot ->
                    if (!snapshot.isEmpty) {
                        val rewritten = lemon.mtl.domain.HistorySnapshot(
                            undo = snapshot.undo.map { it.copy(project = it.project.copy(id = newId, name = childDir.name)) },
                            redo = snapshot.redo.map { it.copy(project = it.project.copy(id = newId, name = childDir.name)) },
                        )
                        runCatching { HistoryStore(this).write(scene, rewritten) }
                    }
                }
                onProgress(0.5f + 0.4f * (childIndex + 1) / copiedChildren.size.coerceAtLeast(1))
            }
            val oldMeta = readGroupMeta(targetDir)
            writeGroupMeta(
                targetDir,
                oldMeta.copy(createdAt = now, lastUsedAt = now),
            )
            onProgress(0.95f)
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

    /** The storage root path without creating it, for lock keys (1.545). */
    private fun storageRootPath(): File =
        if (hasPublicAccess()) PhoneStorage.root(context) else context.filesDir

    /** The path of `Trash/Projects` without touching the filesystem (1.545). */
    fun trashRootPath(): File = File(File(storageRootPath(), TRASH), PROJECTS)

    /** The path of `Trash/Instructions` without touching the filesystem (1.545). */
    fun instructionTrashRootPath(): File = File(File(storageRootPath(), TRASH), INSTRUCTIONS_DIR)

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
    ): InstructionWrite = synchronized(profileFileLock) {
        val file = instructionFile(profile)
        if (!createIfMissing && !file.exists()) return@synchronized InstructionWrite.MISSING
        return@synchronized if (runCatching { file.writeText(text, Charsets.UTF_8) }.isSuccess) {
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
    fun discardInstructionProfile(profile: String): Boolean = synchronized(profileFileLock) {
        runCatching { instructionFile(profile).delete() }.getOrDefault(false)
    }

    /**
     * Renames a profile's file. Returns the name it ended up with (a profile
     * name is a file name, so it is cleaned like one), or null when there is
     * nothing to rename or the rename fails. A name another profile holds is
     * numbered, not refused.
     */
    fun renameInstructionProfile(from: String, to: String): String? = synchronized(profileFileLock) {
        val source = instructionFile(from)
        if (!source.isFile) return@synchronized null
        // A name another profile already holds gets " (2)", " (3)" ..., like a
        // project rename (1.228); the profile being renamed does not count, so
        // keeping its own name is a no-op.
        val target = instructionFile(uniqueProfileName(to, excluding = from))
        if (target.absolutePath == source.absolutePath) return@synchronized source.nameWithoutExtension
        // A case-only change points at the same file on a case-insensitive
        // filesystem; keep the name as it is rather than fail the rename.
        if (target.name.equals(source.name, ignoreCase = true)) return@synchronized source.nameWithoutExtension
        // The numbered name is free by construction; this guards a race or a
        // name the cap changed, and must never replace another profile (1.229).
        if (target.exists()) return@synchronized null
        return@synchronized if (runCatching { source.renameTo(target) }.getOrDefault(false)) {
            target.nameWithoutExtension
        } else {
            null
        }
    }

    /**
     * Moves a profile's guidance file into `Trash/Instructions/`, so a wrong
     * delete can be undone from the profiles window (1.222).
     */
    fun deleteInstructionProfile(profile: String, onProgress: (Float) -> Unit = {}): Boolean =
        synchronized(profileFileLock) {
            val source = instructionFile(profile)
            if (!source.isFile) return@synchronized false
            onProgress(0.1f)
            val stamp = SimpleDateFormat("yyMMdd-HHmmss", Locale.US).format(Date())
            var target = File(instructionTrashRoot(), "${source.nameWithoutExtension} $stamp.txt")
            var index = 2
            while (target.exists()) {
                target = File(instructionTrashRoot(), "${source.nameWithoutExtension} $stamp ($index).txt")
                index++
            }
            val done = runCatching { source.renameTo(target) }.getOrDefault(false) ||
                runCatching {
                    source.copyTo(target, overwrite = false)
                    source.delete()
                }.getOrDefault(false)
            if (done) onProgress(0.9f)
            done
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
    fun restoreInstructionProfile(
        entry: TrashedInstruction,
        onProgress: (Float) -> Unit = {},
    ): Boolean = synchronized(profileFileLock) {
        if (!entry.file.isFile) return@synchronized false
        onProgress(0.1f)
        val target = instructionFile(uniqueProfileName(entry.name))
        if (target.exists()) return@synchronized false
        val done = runCatching { entry.file.renameTo(target) }.getOrDefault(false) ||
            runCatching {
                entry.file.copyTo(target, overwrite = false)
                entry.file.delete()
            }.getOrDefault(false)
        if (done) onProgress(0.9f)
        done
    }

    /** Deletes one trashed guidance file for good. */
    fun forgetInstructionProfile(
        entry: TrashedInstruction,
        onProgress: (Float) -> Unit = {},
    ): Boolean {
        onProgress(0.1f)
        val done = entry.file.delete()
        if (done) onProgress(0.9f)
        return done
    }

    /** Empties `Trash/Instructions/` for good. Returns how many files remain. */
    fun emptyInstructionTrash(onProgress: (Float) -> Unit = {}): Int {
        val files = instructionTrashRoot().listFiles()
            ?.filter { it.isFile && it.extension.equals("txt", ignoreCase = true) }
            ?: return 0
        if (files.isEmpty()) return 0
        var failed = 0
        files.forEachIndexed { index, file ->
            if (!file.delete()) failed++
            onProgress(0.95f * (index + 1) / files.size)
        }
        return failed
    }

    /**
     * A profile name free for the taking, starting from [base] (1.189): an
     * imported project's guidance is filed under its own name, and a second
     * import of a chapter with the same name gets " (2)". Only other guidance
     * profiles are treated as taken (1.571); project and group folders may
     * share a profile's name, and a project-archive import that brings
     * guidance makes its folder avoid profile names instead. [excluding] is a
     * profile name that does not count as taken, so a rename can keep its own
     * name (1.228).
     */
    fun uniqueProfileName(
        base: String,
        excluding: String? = null,
    ): String {
        val taken = instructionProfiles().filter {
            excluding == null || !it.equals(excluding, ignoreCase = true)
        }
        return uniqueName(
            instructionFile(base).nameWithoutExtension,
            taken,
            SceneSplit.MAX_PROFILE_NAME,
        )
    }

    /** The cleaned profile name a file called [name] would have on disk. */
    fun instructionProfileName(name: String): String = instructionFile(name).nameWithoutExtension

    /** A profile's file; the name is cleaned so it cannot leave the folder. */
    private fun instructionFile(profile: String): File =
        File(instructionsDir(), SceneSplit.profileFileName(profile))

    /**
     * Restores a project's missing named profiles from their literal backups
     * in the project folder, copying each byte-for-byte into `Instructions/`
     * (1.540). A live profile file is never overwritten. Open/run callers
     * reload the profile cache after a non-empty [ProfileRestore.restored];
     * the export path reads the restored file fresh and the view model reloads
     * the cache after the export (1.543).
     */
    fun restoreProfileBackups(project: Project): ProfileRestore = synchronized(profileFileLock) {
        val names = SceneSplit.backupProfileNames(project)
        if (names.isEmpty()) return@synchronized ProfileRestore()
        val dir = directory(project.id)
        if (!dir.isDirectory) return@synchronized ProfileRestore()
        val restored = ArrayList<String>()
        val failed = ArrayList<String>()
        for (name in names) {
            when (SceneSplit.restoreProfileBackup(dir, name, instructionFile(name))) {
                SceneSplit.RestoreResult.RESTORED -> restored += name
                SceneSplit.RestoreResult.FAILED -> {
                    failed += name
                    PipelineLog.line("profiles: could not restore $name for ${project.name} from its backup")
                }
                SceneSplit.RestoreResult.LIVE_EXISTS, SceneSplit.RestoreResult.NO_BACKUP -> Unit
            }
        }
        ProfileRestore(restored, failed)
    }

    /** Reads a named profile's project backup without restoring it into `Instructions/` (1.551). */
    fun readProfileBackup(project: Project, name: String): String? {
        val dir = directory(project.id)
        if (!dir.isDirectory) return null
        return SceneSplit.readProfileBackup(dir, name)
    }

    /**
     * Runs [block] while no profile file write, rename, delete or backup
     * restore can interleave (1.552).
     */
    fun <T> withProfileFileLock(block: () -> T): T = synchronized(profileFileLock) { block() }

    /**
     * Removes the literal backups of deleted or renamed profiles from every
     * project folder (active, archived and trashed, root and groups): both the
     * `Instructions/` copy and a legacy root backup (1.540, 1.543, 1.551).
     * A root `.txt` is removed only when its bytes match the project's
     * `Instructions/` backup, or the project scene or saved history still names
     * the profile; an unrelated user file of that name is kept. Runs under
     * `profileFileLock` so a concurrent backup restore cannot recreate the
     * profile after cleanup (1.552).
     */
    fun removeProfileBackups(names: Set<String>) {
        if (names.isEmpty()) return
        synchronized(profileFileLock) {
            val profiles = names.filter { it.isNotBlank() }
            val targetByFile = profiles.associateBy {
                SceneSplit.profileFileName(it).lowercase(java.util.Locale.ROOT)
            }
            if (targetByFile.isEmpty()) return@synchronized
            val targets = targetByFile.keys
            val history = HistoryStore(this)
            val bases = listOf(root(), archivedRoot(), trashRoot())
            for (base in bases) {
                base.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
                    val projects = if (isProjectFolder(dir)) {
                        listOf(dir)
                    } else if (isGroupFolder(dir)) {
                        dir.listFiles()?.filter { it.isDirectory && isProjectFolder(it) }.orEmpty()
                    } else {
                        emptyList()
                    }
                    for (projectDir in projects) {
                        val backupDir = File(projectDir, SceneSplit.INSTRUCTIONS)
                        val backupsByFile = HashMap<String, ByteArray>()
                        backupDir.listFiles()?.forEach { file ->
                            if (!file.isFile || !file.extension.equals("txt", ignoreCase = true)) return@forEach
                            val lower = file.name.lowercase(java.util.Locale.ROOT)
                            if (lower in targets) {
                                runCatching { file.readBytes() }.getOrNull()?.let { backupsByFile[lower] = it }
                                file.delete()
                            }
                        }
                        val scene = runCatching { decodeScene(File(projectDir, "project.json")) }.getOrNull()
                        fun namesProfile(field: String, target: String): Boolean =
                            field.isNotBlank() &&
                                SceneSplit.profileFileName(field).lowercase(java.util.Locale.ROOT) == target
                        fun sceneNames(profile: String): Boolean {
                            val target = SceneSplit.profileFileName(profile).lowercase(java.util.Locale.ROOT)
                            return scene != null && (
                                namesProfile(scene.run.instructionsProfile, target) ||
                                    namesProfile(scene.run.instructionsProfile2, target)
                                )
                        }
                        projectDir.listFiles()?.forEach { file ->
                            if (!file.isFile || !file.extension.equals("txt", ignoreCase = true)) return@forEach
                            val lower = file.name.lowercase(java.util.Locale.ROOT)
                            val profile = targetByFile[lower] ?: return@forEach
                            val backup = backupsByFile[lower]
                            val sameAsBackup = backup != null && runCatching {
                                file.readBytes().contentEquals(backup)
                            }.getOrDefault(false)
                            if (sameAsBackup || sceneNames(profile) || history.referencesProfile(projectDir, profile)) {
                                file.delete()
                            }
                        }
                    }
                }
            }
        }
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

    /**
     * Pins every active project that still followed Settings (blank profile and
     * no chosen marker) to [profile] once (1.573), saving only the scenes that
     * changed, and returns the active projects as they now stand.
     */
    fun pinLegacyProfiles(profile: String): List<Project> = synchronized(this) {
        val result = ArrayList<Project>()
        val seen = HashSet<String>()
        for (dir in allProjectDirs()) {
            val project = read(dir) ?: continue
            if (!seen.add(project.id)) continue
            val pinned = project.pinLegacyProfile(profile)
            if (pinned != project) {
                val saved = runCatching { save(pinned) }
                if (saved.isFailure) {
                    PipelineLog.line(
                        "pin profile ${project.name} failed: ${saved.exceptionOrNull()?.message}",
                    )
                    result += project
                    continue
                }
            }
            result += pinned
        }
        result.sortedByDescending { it.createdAt }
    }

    fun read(dir: File): Project? {
        val file = File(dir, "project.json")
        if (!file.isFile) return null
        val decoded = decodeScene(file) ?: return null
        // Format 2 keeps text boxes in `textboxes/` and literal profile
        // backups in the project's own `Instructions/` folder (1.540, 1.543);
        // format 1 (and every scene written before 1.533) already carries the
        // text inline (1.532).
        val project = if (decoded.format >= SceneSplit.FORMAT) {
            SceneSplit.hydrate(dir, decoded)
        } else {
            decoded
        }
        val unsafe = project.pages.any { page ->
            !SceneFiles.isSafePageId(page.id) ||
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

    /**
     * Reads one project under the repository lock, so an open during a live
     * run cannot catch a page save halfway (1.561).
     */
    fun read(projectId: String): Project? = synchronized(this) { read(directory(projectId)) }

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
    fun setTranslated(
        projectId: String,
        translated: Boolean,
        onProgress: (Float) -> Unit = {},
    ): Boolean = synchronized(this) {
        if (projectId in deleting) return@synchronized false
        onProgress(0.1f)
        val folder = folders[projectId] ?: return@synchronized false
        val stored = read(folder) ?: return@synchronized false
        if (stored.translated == translated) return@synchronized true
        onProgress(0.5f)
        save(stored.copy(translated = translated))
        onProgress(0.9f)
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
        // A total OCR failure replaces the partial marker: the page did not
        // read any of its boxes, so "partially failed" would understate it.
        val kept = if (stage == Stage.OCR) {
            page.failedStages.filterNot { it == Page.OCR_PARTIAL }
        } else {
            page.failedStages
        }
        val updated = page.copy(failedStages = kept + stage.name)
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
            // a translation typed while it ran stay. A partial read marks the
            // page; a complete read clears the old mark (1.560).
            Stage.OCR -> current.copy(
                text = StageMerge.text(current.text, incoming.text, previous?.text, source = true),
                status = incoming.status,
                failedStages = current.failedStages.filterNot {
                    it == Stage.OCR.name || it == Page.OCR_PARTIAL
                } + if (Page.OCR_PARTIAL in incoming.failedStages) listOf(Page.OCR_PARTIAL) else emptyList(),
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

    /**
     * A folder name free for a project or group under [parent], unique among
     * the entries in that parent folder only (1.572): root groups and root
     * projects share `Projects/`, and projects inside one group share that
     * group's folder; a group and its child project, or projects in different
     * groups, may share a name. [avoidProfiles] also avoids guidance profile
     * names; only a project-archive import carrying guidance passes it (1.571),
     * so the imported project and its filed profile share one name. [except] is
     * an existing folder that does not count as taken (the project being
     * renamed); [excludingDirs] are other folders being moved with it.
     */
    private fun uniqueProjectFolderName(
        parent: File,
        base: String,
        except: File? = null,
        excludingDirs: Collection<File> = emptyList(),
        /** Project-archive imports pass true so their filed profile keeps the same name (1.570). */
        avoidProfiles: Boolean = false,
    ): String {
        val excluded = (excludingDirs + listOfNotNull(except))
            .mapTo(HashSet()) { it.absolutePath.lowercase(Locale.ROOT) }
        val taken = HashSet<String>()
        if (avoidProfiles) {
            for (profile in instructionProfiles()) taken += profile.lowercase(Locale.ROOT)
        }
        parent.listFiles()?.forEach { file ->
            if (file.absolutePath.lowercase(Locale.ROOT) !in excluded) {
                taken += file.name.lowercase(Locale.ROOT)
            }
        }
        return uniqueName(safeName(base), taken, MAX_PROJECT_NAME)
    }

    /** The `<name>-2`, `<name>-3` name a duplicate takes, avoiding only the entries in [parent] (1.572). */
    private fun uniqueDuplicateName(base: String, parent: File): String {
        val clean = safeName(base)
        val taken = HashSet<String>()
        parent.listFiles()?.forEach { taken += it.name.lowercase(Locale.ROOT) }
        var index = 2
        while (true) {
            val suffix = "-$index"
            val candidate = clean.take((MAX_PROJECT_NAME - suffix.length).coerceAtLeast(1)) + suffix
            if (candidate.lowercase(Locale.ROOT) !in taken) return candidate
            index++
        }
    }

    private fun allProjectFolderDirs(): List<File> = buildList {
        for (child in root().listFiles().orEmpty()) {
            if (!child.isDirectory) continue
            if (isProjectFolder(child)) {
                add(child)
            } else if (isGroupFolder(child)) {
                child.listFiles().orEmpty().forEach { if (it.isDirectory && isProjectFolder(it)) add(it) }
            }
        }
    }

    private fun allGroupFolderDirs(): List<File> =
        root().listFiles()?.filter { it.isDirectory && isGroupFolder(it) }.orEmpty()

    fun create(
        name: String,
        targetLanguage: String = "English",
        groupName: String? = null,
        instructionProfile: String = "",
        onProgress: (Float) -> Unit = {},
    ): Project {
        onProgress(0.1f)
        // The folder name is the project's name, so a clash gets " (2)" in both
        // places. The clash is checked across the whole of `Projects/` and the
        // guidance profiles, not just this parent (1.528).
        val parent = if (groupName == null) root() else groupDirectory(groupName) ?: root()
        val dir = uniqueFolder(parent, uniqueProjectFolderName(parent, safeName(name.ifBlank { "Untitled" })))
        onProgress(0.3f)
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
            // stays blank and follows Settings until chosen (1.199). Its
            // primary profile is copied once from Settings (1.573); blank is
            // the explicit `None` choice.
            run = RunChoices(
                languagesChosen = true,
                instructionsChosen = true,
                instructionsProfile = instructionProfile,
            ),
        )
        folders[project.id] = dir
        save(project)
        onProgress(0.95f)
        return project
    }

    /**
     * A full copy of [project] under `<name>-2`, `<name>-3`, … in Projects.
     * The copy gets a fresh project id and timestamp so it is a separate row
     * and its history belongs to it; page, cleanup and mask files keep their
     * names inside the copied folder.
     *
     * [onProgress] reports 0..1 while the folder copies and the history is
     * rewritten, so a chapter of 30 pages does not sit silent (1.526).
     */
    fun duplicate(
        project: Project,
        onProgress: (Float) -> Unit = {},
    ): Project? = synchronized(this) {
        val sourceDir = directory(project.id)
        if (!sourceDir.isDirectory) return@synchronized null
        val source = read(sourceDir) ?: project
        val parent = sourceDir.parentFile ?: root()
        val targetName = uniqueDuplicateName(source.name, parent)
        val targetDir = File(parent, targetName)
        onProgress(0.1f)
        val copied = runCatching {
            sourceDir.copyRecursively(targetDir, overwrite = false)
        }.getOrDefault(false)
        if (!copied) {
            targetDir.deleteRecursively()
            return@synchronized null
        }
        onProgress(0.6f)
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
        onProgress(0.95f)
        read(targetDir) ?: duplicate
    }

    /**
     * An empty folder for an imported project. The name is unique among the
     * entries in its parent folder (root `Projects/` or the group folder,
     * 1.572); only a project-archive import that carries chosen, non-blank
     * guidance passes [avoidProfiles], so its folder avoids existing guidance
     * profiles and the profile filed for it keeps the same name (1.571).
     */
    fun newFolder(
        name: String,
        groupName: String? = null,
        avoidProfiles: Boolean = false,
    ): File {
        val parent = if (groupName == null) root() else groupDirectory(groupName) ?: root()
        val base = uniqueProjectFolderName(parent, safeName(name), avoidProfiles = avoidProfiles)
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
        // The split layout (1.533/1.540): textboxes/, a literal copy of every
        // live profile the project names, then the small scene. Every write
        // path goes through here or [save]. A profile that is missing or
        // unreadable right now has no entry, so its last good backup stays.
        val backups = HashMap<String, ByteArray>()
        for (name in SceneSplit.backupProfileNames(project)) {
            val file = instructionFile(name)
            if (!file.isFile) continue
            runCatching { file.readBytes() }.getOrNull()?.let { backups[name] = it }
        }
        val currentFiles = SceneSplit.backupProfileFileNames(project)
            .mapTo(HashSet()) { it.lowercase(java.util.Locale.ROOT) }
        val candidates = dir.listFiles()?.filter { f ->
            f.isFile && f.extension.equals("txt", ignoreCase = true) &&
                f.name.lowercase(java.util.Locale.ROOT) !in currentFiles
        }.orEmpty()
        val liveProfiles = HashMap<String, ByteArray>()
        if (candidates.isNotEmpty()) {
            // A root .txt byte-identical to a live profile is a duplicate old
            // backup (1.545); different contents are left as user data.
            for (name in instructionProfiles()) {
                val backupName = SceneSplit.profileFileName(name)
                if (candidates.none { it.name.equals(backupName, ignoreCase = true) }) continue
                val file = instructionFile(name)
                if (file.isFile) {
                    runCatching { file.readBytes() }.getOrNull()?.let { liveProfiles[name] = it }
                }
            }
        }
        SceneSplit.write(
            dir,
            project,
            backups,
            liveProfiles = liveProfiles,
        )
    }

    fun save(project: Project, onProgress: (Float) -> Unit = {}) {
        // A close racing a delete must not create the folder again; delete()
        // adds the id before touching the folder and keeps it until restore().
        if (project.id in deleting) return
        synchronized(this) {
            if (project.id in deleting) return
            onProgress(0.05f)
            val dir = ensureFolderName(project)
            // The folder is the project's name: a clash becomes " (2)" there,
            // and the scene must say the same or exports and rows disagree.
            val stored = if (project.name == dir.name) project else project.copy(name = dir.name)
            // Page files carry their order (1.529). Doing it here rather than in
            // every move command means one place covers a reorder, a delete, an
            // import, an undo - anything that leaves the pages in a new order.
            val numbered = renumberPages(dir, stored)
            onProgress(0.3f)
            writeScene(dir, numbered)
            onProgress(0.95f)
        }
    }

    /**
     * Renames the page images so each one states its place in the chapter
     * (1.529), and answers the scene naming them.
     *
     * A rename keeps the page **id**, so cleanup overlays, masks, history
     * snapshots and `last_page_<id>` all keep pointing at the same page; only
     * the order moves into the file name. A file that is already right is left
     * alone, so an ordinary edit renames nothing.
     *
     * The rename happens only when the target name is free. A history snapshot
     * or an older build can leave a stale file behind for a page that no longer
     * exists; `sweep()` removes it on the next project open once no current
     * page or saved undo history references it (1.543).
     */
    private fun renumberPages(dir: File, project: Project): Project {
        val pagesDir = File(dir, "pages")
        if (!pagesDir.isDirectory) return project
        var changed = false
        val pages = project.pages.mapIndexed { index, page ->
            val current = File(pagesDir, page.imageFile)
            val extension = page.imageFile.substringAfterLast('.', "").ifBlank {
                current.extension.ifBlank { "png" }
            }
            val wanted = PageNames.pageImageName(index + 1, page.id, extension)
            if (page.imageFile == wanted) return@mapIndexed page
            val target = File(pagesDir, wanted)
            val source = if (current.isFile) current else pageFile(project.id, page)
            if (!source.isFile) return@mapIndexed page
            if (target.exists()) {
                // The page's own file is already at its new name (a scene saved
                // from a snapshot read before a renumber points at the old one):
                // just point the scene at it instead of leaving the stale name
                // in project.json forever (1.536).
                if (target.absolutePath == source.absolutePath || PageNames.matchesPage(target.name, page.id)) {
                    changed = true
                    return@mapIndexed page.copy(imageFile = wanted)
                }
                return@mapIndexed page
            }
            if (!runCatching { source.renameTo(target) }.getOrDefault(false)) return@mapIndexed page
            changed = true
            page.copy(imageFile = wanted)
        }
        return if (changed) project.copy(pages = pages) else project
    }

    /**
     * Renames the folder when the project name changed; the folder *is* the name.
     *
     * An existing folder keeps its name unless the user typed a new one, so a
     * project that already collides with another group is not renamed behind
     * the user's back. A *new* name is made unique among the entries in its
     * parent folder (1.572), so renaming into a name a sibling already holds
     * gets " (2)" rather than a second identical row; a project in another
     * group or a group's child does not block it.
     */
    private fun ensureFolderName(project: Project): File {
        val dir = directory(project.id)
        val desired = safeName(project.name)
        if (dir.name == desired) return dir
        val parent = dir.parentFile ?: root()
        val unique = uniqueProjectFolderName(parent, desired, except = dir, excludingDirs = listOf(dir))
        val target = uniqueFolder(parent, unique, dir)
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
        return trashRootPath().apply { mkdirs() }
    }

    /** Where deleted instructions profiles wait: `Trash/Instructions`. */
    fun instructionTrashRoot(): File {
        ensureTrashLayout()
        return instructionTrashRootPath().apply { mkdirs() }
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
     * same storage, which they do; the copy is only a fallback. Returns the
     * moved folder, or null when nothing moved, for the result row's Undo
     * (1.551).
     */
    fun delete(project: Project, onProgress: (Float) -> Unit = {}): File? {
        if (project.id in deleting) return null
        // Resolve the real folder before the deleting mark: directory() uses
        // that mark to refuse creating a folder for a project already in Trash.
        val dir = directory(project.id)
        if (!deleting.add(project.id)) return null
        onProgress(0.05f)
        return try {
            synchronized(this) {
                val stamp = SimpleDateFormat("yyMMdd-HHmmss", Locale.US).format(Date())
                var target = File(trashRoot(), "${dir.name} $stamp")
                var index = 2
                while (target.exists()) {
                    target = File(trashRoot(), "${dir.name} $stamp ($index)")
                    index++
                }
                if (!runCatching { dir.renameTo(target) }.getOrDefault(false)) {
                    onProgress(0.4f)
                    if (!runCatching { dir.copyRecursively(target, overwrite = true) }.getOrDefault(false)) {
                        error("Could not move the folder for **${literalText(project.name)}** into the **Recycle bin**. Check free space and try again.")
                    }
                    onProgress(0.75f)
                    if (!dir.deleteRecursively()) error("Could not remove the original folder for **${literalText(project.name)}** after copying it to the **Recycle bin**. Delete it from phone storage by hand.")
                }
                onProgress(0.9f)
                folders.remove(project.id)
                imageCache.evictAll()
                target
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
    fun deleteGroup(group: ProjectGroup, onProgress: (Float) -> Unit = {}) {
        val dir = groupDirectory(group.name) ?: return
        val children = childProjects(dir)
        val marked = ArrayList<String>()
        for (project in children) {
            if (deleting.add(project.id)) marked += project.id
        }
        onProgress(0.05f)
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
                onProgress(0.85f)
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
    fun restore(trashed: Trashed, onProgress: (Float) -> Unit = {}): Boolean {
        if (!trashed.folder.isDirectory) return false
        if (trashed.isGroup) return restoreGroupFolder(trashed.folder, trashed.name, onProgress)
        // A folder whose scene cannot be read is not a project to put back;
        // moving it would leave an unsavable project and block its id.
        onProgress(0.1f)
        val restored = read(trashed.folder) ?: return false
        val target = File(
            root(),
            uniqueProjectFolderName(
                root(),
                trashed.name,
                except = trashed.folder,
                excludingDirs = listOf(trashed.folder),
            ),
        )
        if (!moveFolder(trashed.folder, target)) return false
        onProgress(0.7f)
        imageCache.evictAll()
        deleting.remove(restored.id)
        folders[restored.id] = target
        if (restored.name != target.name) {
            writeScene(target, restored.copy(name = target.name))
            if (!HistoryStore(this).reassignProject(target, restored.id, restored.id, target.name)) {
                PipelineLog.line("history: could not rewrite entries for ${target.name}; history dropped")
            }
        }
        onProgress(0.9f)
        // Restoring is using it: put it back at the top of a last-used list.
        touch(restored.id)
        return true
    }

    /** Deletes one folder tree, reporting the share of files removed. */
    private fun deleteTree(root: File, onProgress: (Float) -> Unit = {}): Boolean {
        val files = root.walkTopDown().filter { it.isFile }.toList()
        val total = files.size
        if (total == 0) return root.deleteRecursively()
        files.forEachIndexed { index, file ->
            file.delete()
            onProgress(0.9f * (index + 1) / total)
        }
        var ok = true
        root.walkBottomUp().filter { it.isDirectory }.toList().forEach {
            if (!it.delete()) ok = false
        }
        return ok
    }

    /** Deletes one trashed folder for good. */
    fun forget(trashed: Trashed, onProgress: (Float) -> Unit = {}): Boolean {
        onProgress(0.05f)
        val ok = deleteTree(trashed.folder, onProgress)
        if (ok) onProgress(0.95f)
        return ok
    }

    /** Empties `Trash/Projects` for good. Returns how many folders could not be removed. */
    fun emptyTrash(onProgress: (Float) -> Unit = {}): Int {
        val folders = trashRoot().listFiles()?.filter { it.isDirectory } ?: return 0
        if (folders.isEmpty()) return 0
        var failed = 0
        folders.forEachIndexed { index, dir ->
            val ok = deleteTree(dir) { inner ->
                onProgress((index + inner) / folders.size)
            }
            if (!ok) failed++
            onProgress((index + 1f) / folders.size * 0.95f)
        }
        return failed
    }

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
     * folder after the move, exactly as the trash does. Returns the moved
     * folder, or null when nothing moved, for the result row's Undo (1.551).
     */
    fun archive(project: Project, onProgress: (Float) -> Unit = {}): File? {
        if (project.id in deleting) return null
        val dir = directory(project.id)
        if (!deleting.add(project.id)) return null
        onProgress(0.05f)
        return try {
            synchronized(this) {
                val stamp = SimpleDateFormat("yyMMdd-HHmmss", Locale.US).format(Date())
                var target = File(archivedRoot(), "${dir.name} $stamp")
                var index = 2
                while (target.exists()) {
                    target = File(archivedRoot(), "${dir.name} $stamp ($index)")
                    index++
                }
                if (!runCatching { dir.renameTo(target) }.getOrDefault(false)) {
                    onProgress(0.4f)
                    if (!runCatching { dir.copyRecursively(target, overwrite = true) }
                            .getOrDefault(false)
                    ) {
                        error("Could not move the folder for **${literalText(project.name)}** into **Archived**. Check free space and try again.")
                    }
                    onProgress(0.75f)
                    if (!dir.deleteRecursively()) error("Could not remove the original folder for **${literalText(project.name)}** after copying it to **Archived**. Delete it from phone storage by hand.")
                }
                onProgress(0.9f)
                folders.remove(project.id)
                imageCache.evictAll()
                target
            }
        } catch (error: Throwable) {
            // The move failed; the original folder may still be usable.
            deleting.remove(project.id)
            throw error
        }
    }

    /** Moves a whole group and its contents into `Archived/`, as one entry. */
    fun archiveGroup(group: ProjectGroup, onProgress: (Float) -> Unit = {}) {
        val dir = groupDirectory(group.name) ?: return
        val children = childProjects(dir)
        val marked = ArrayList<String>()
        for (project in children) {
            if (deleting.add(project.id)) marked += project.id
        }
        onProgress(0.05f)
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
                onProgress(0.8f)
                // Every child is archived now; old per-child move-in stamps no
                // longer describe this archive (1.492).
                runCatching {
                    writeGroupMeta(target, readGroupMeta(target).copy(childArchivedAt = emptyMap()))
                }.onFailure { error ->
                    PipelineLog.line("archived group ${group.name}: could not reset child archive dates: ${error.message}")
                }
                onProgress(0.9f)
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
    fun clearHistoryFiles(onProgress: (Float) -> Unit = {}): Int {
        val roots = listOf(
            root(),
            archivedRoot(),
            trashRoot(),
            File(context.filesDir, "projects"),
            File(context.filesDir, ARCHIVED),
            File(File(context.filesDir, TRASH), PROJECTS),
            File(context.filesDir, TRASH),
        ).distinctBy { it.absolutePath }
        // Collect first so the bar can count the real folders as they go.
        val targets = ArrayList<File>()
        var unreadable = false
        for (parent in roots) {
            if (!parent.isDirectory) continue
            val children = parent.listFiles()
            if (children == null) {
                unreadable = true
                continue
            }
            children.forEach { dir ->
                if (!dir.isDirectory) return@forEach
                if (isProjectFolder(dir)) {
                    File(dir, HistoryStore.FOLDER).takeIf { it.isDirectory }?.let(targets::add)
                } else {
                    // One group level: clear each contained project's history.
                    dir.listFiles()?.filter { it.isDirectory && isProjectFolder(it) }?.forEach { child ->
                        File(child, HistoryStore.FOLDER).takeIf { it.isDirectory }?.let(targets::add)
                    }
                }
            }
        }
        if (targets.isEmpty()) return if (unreadable) -1 else 0
        var removed = 0
        var failed = unreadable
        targets.forEachIndexed { index, history ->
            if (history.deleteRecursively()) removed++ else failed = true
            onProgress(0.95f * (index + 1) / targets.size)
        }
        return if (failed) -1 else removed
    }

    /**
     * Moves a folder back to Projects under a unique name and registers every
     * contained project. Group metadata keeps the actual restored folder name;
     * a child renamed to avoid a clash has its scene and saved history renamed
     * too (1.552).
     */
    private fun restoreGroupFolder(
        folder: File,
        originalName: String,
        onProgress: (Float) -> Unit = {},
    ): Boolean {
        onProgress(0.1f)
        val target = File(
            root(),
            uniqueProjectFolderName(
                root(),
                originalName,
                except = folder,
                excludingDirs = listOf(folder),
            ),
        )
        if (!moveFolder(folder, target)) return false
        onProgress(0.5f)
        val children = target.listFiles()?.filter { it.isDirectory && isProjectFolder(it) }.orEmpty()
        val now = System.currentTimeMillis()
        for ((index, child) in children.withIndex()) {
            val project = read(child) ?: continue
            deleting.remove(project.id)
            val newName = uniqueProjectFolderName(
                target,
                project.name,
                except = child,
                excludingDirs = listOf(child),
            )
            val dest = if (newName == child.name) {
                child
            } else {
                val moved = File(target, newName)
                if (!moveFolder(child, moved)) continue
                moved
            }
            folders[project.id] = dest
            if (project.name != dest.name) {
                writeScene(dest, project.copy(name = dest.name))
                if (!HistoryStore(this).reassignProject(dest, project.id, project.id, dest.name)) {
                    PipelineLog.line("history: could not rewrite entries for ${dest.name}; history dropped")
                }
            }
            onProgress(0.5f + 0.35f * (index + 1) / children.size)
        }
        val meta = readGroupMeta(target)
        writeGroupMeta(target, meta.copy(lastUsedAt = now))
        imageCache.evictAll()
        onProgress(0.95f)
        return true
    }

    /** Puts an archived folder back under Projects, unique-named like a create. */
    fun restoreArchived(entry: Archived, onProgress: (Float) -> Unit = {}): Boolean {
        if (!entry.folder.isDirectory) return false
        if (entry.isGroup) return restoreGroupFolder(entry.folder, entry.name, onProgress)
        onProgress(0.1f)
        val restored = read(entry.folder) ?: return false
        val target = File(
            root(),
            uniqueProjectFolderName(
                root(),
                entry.name,
                except = entry.folder,
                excludingDirs = listOf(entry.folder),
            ),
        )
        if (!moveFolder(entry.folder, target)) return false
        onProgress(0.7f)
        imageCache.evictAll()
        deleting.remove(restored.id)
        folders[restored.id] = target
        if (restored.name != target.name) {
            writeScene(target, restored.copy(name = target.name))
            if (!HistoryStore(this).reassignProject(target, restored.id, restored.id, target.name)) {
                PipelineLog.line("history: could not rewrite entries for ${target.name}; history dropped")
            }
        }
        onProgress(0.9f)
        // Restoring is using it: put it back at the top of a last-used list.
        touch(restored.id)
        return true
    }

    /**
     * The artwork file for [page].
     *
     * `imageFile` is tried first. When it is not there - a scene written before
     * 1.529, or an undo snapshot that recorded a name from before a renumber -
     * the page is found by its **id** instead (1.529), which is the part that
     * never changes: every `PageNames` shape for the same page resolves, e.g.
     * `0003-pg-a1b2c3d4.png` and `pg-a1b2c3d4.png`. Falling back this way is
     * what lets a renumber be a plain rename without rewriting the undo history
     * that points at the old names.
     */
    fun pageFile(projectId: String, page: Page): File {
        val dir = directory(projectId)
        val named = File(dir, "pages/${page.imageFile}")
        if (named.isFile) return named
        val byId = File(dir, "pages").listFiles()
            ?.firstOrNull { it.isFile && PageNames.matchesPage(it.name, page.id) }
        return byId ?: named
    }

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
     * Deletes cleanup overlays, masks, page images and textbox files no current
     * page or stored undo history refers to any more (1.543 added page images).
     * Legacy root `.txt` backups are not deleted here; they stay as user data
     * unless a save finds one byte-identical to a live profile (1.546).
     * Hidden replacement files left by a killed replacement are resolved on
     * open: staging files are deleted, and a `.replace-backup-*` file is
     * restored when the scene still has the old image revision or removed once
     * the scene saved the new one (1.551, 1.552).
     *
     * Replaced overlays stay on disk so undo can point back at them; once the
     * project is closed (history cleared) those files are only taking space.
     * Called when a project is opened, before any editing.
     *
     * [keepCleanup], [keepMask] and [keepPages] are the names a stored undo
     * history still points at: with persistence on, those files are *not*
     * orphans, and deleting one would make the first undo after reopening fail
     * or paint over the page with a missing file.
     */
    fun sweep(
        project: Project,
        keepCleanup: Set<String> = emptySet(),
        keepMask: Set<String> = emptySet(),
        keepPages: Set<String> = emptySet(),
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
        // Page images: keep every current page's image (any PageNames shape for
        // its id) and every name a stored history entry still points at. A
        // deleted page's image is removed once no history needs it (1.543).
        val keepImages = HashSet(keepPages)
        val pageIds = HashSet<String>()
        for (page in project.pages) {
            keepImages += page.imageFile
            pageIds += page.id
        }
        val pagesDir = File(dir, "pages")
        pagesDir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            // Hidden replacement staging/backup files left by a killed
            // replacement are not page names (1.551). A staging file is
            // discarded; a backup holds the old bytes of a same-name target, so
            // it is restored when the scene still has the old image revision and
            // removed only once the scene saved the replacement (1.552).
            if (file.name.startsWith(".replace-") && file.name.endsWith(".tmp")) {
                if (file.name.startsWith(".replace-backup-")) {
                    resolveReplacementBackup(pagesDir, file, project)
                } else {
                    file.delete()
                }
                return@forEach
            }
            val pageId = PageNames.pageIdOf(file.name) ?: return@forEach
            if (file.name in keepImages || pageId in pageIds) return@forEach
            file.delete()
        }
        // A textbox file is named by its page id; one no page answers to is
        // litter from a deleted page (1.533). History snapshots carry their
        // text inline, so nothing else needs it kept.
        val currentIds = project.pages.mapTo(HashSet()) { it.id }
        File(dir, SceneSplit.TEXTBOXES).listFiles()?.forEach { file ->
            if (file.isFile && file.extension.equals("json", ignoreCase = true) &&
                file.nameWithoutExtension !in currentIds
            ) {
                file.delete()
            }
        }
    }

    /**
     * Resolves a `.replace-backup-<pageId>-<newRevision>-<nano>-<target>.tmp`
     * left by a killed replacement (1.552). When the scene still carries an
     * older image revision for that page the backup is the old artwork, so it
     * is moved back over the target; once the scene has the new revision the
     * backup is obsolete and deleted. A name that does not match a current page
     * is left alone rather than risking the wrong file.
     */
    private fun resolveReplacementBackup(pagesDir: File, backup: File, project: Project) {
        val prefix = ".replace-backup-"
        for (page in project.pages) {
            val start = "$prefix${page.id}-"
            if (!backup.name.startsWith(start)) continue
            val rest = backup.name.removePrefix(start).removeSuffix(".tmp")
            val revision = rest.substringBefore('-').toIntOrNull() ?: return
            val targetName = rest.substringAfter('-', "").substringAfter('-', "")
            if (!SceneFiles.isSafe(targetName)) return
            if (page.imageRevision >= revision) {
                backup.delete()
            } else {
                val target = File(pagesDir, targetName)
                runCatching {
                    Files.move(backup.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }.onFailure {
                    PipelineLog.line("replace image: could not restore ${target.name}: ${it.message}")
                }
            }
            return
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

    /**
     * The file a page's artwork is written to, named with its order (1.536):
     * `pages/0003-pg-a1b2c3d4.png`. [position] is the page's 1-based place in
     * the project; the page id is kept, because overlays and masks are named
     * after it.
     */
    fun newPageFile(
        projectId: String,
        pageId: String,
        extension: String,
        position: Int,
    ): File {
        val dir = writeDir(projectId, "pages")
        return File(dir, PageNames.pageImageName(position, pageId, extension))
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
        val key = "page:${projectId}:${page.id}:${page.imageFile}:${page.imageRevision}:" +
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

        /** The longest project folder name, matching `safeName`'s cap (1.528). */
        private const val MAX_PROJECT_NAME = 60

        /** The stamp a trash entry's name ends with (1.222). */
        private val TRASH_STAMP = Regex("""(\d{6}-\d{6})(?: \(\d+\))?$""")

        /** A scene bigger than this is corrupt or hostile; do not read it. */
        private const val MAX_SCENE_BYTES = 32L * 1024 * 1024

        /** The profile a fresh install starts in, and the one the old file became. */
        const val DEFAULT_INSTRUCTION_PROFILE = SceneSplit.DEFAULT_PROFILE
    }
}
