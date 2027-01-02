package lemon.mtl.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import lemon.mtl.ai.PipelineLog
import lemon.mtl.model.Project
import lemon.mtl.model.TextLayer
import java.io.File
import java.nio.file.Files
import java.util.Locale

/**
 * Format 2 of a project folder: the scene is split into separate files
 * (accepted in 1.532, first written in 1.533).
 *
 * Format 1 kept everything in one `project.json`, which for a 32-page chapter
 * is ~370 KB - 72 % of it text boxes - and `savePage` reads and re-encodes the
 * whole thing on every stage of every page. Format 2 moves the parts that grow
 * with the work out of the scene:
 *
 *     project.json                  id, name, dates, languages, run choices, page meta
 *     textboxes/<pageId>.json       one page's TextLayer list
 *     Instructions/<profile>.txt    literal backup copy of a profile the project uses
 *     Instructions/.profile-slots.json  slots (always written, even when blank, 1.551/1.552)
 *
 * Two things follow. The scene stays small, so writing it is cheap. And a
 * corrupt file costs only its own part: a textbox file that fails to parse
 * empties that one page, not the chapter; a missing profile backup simply
 * restores nothing. A save removes stale textbox and dropped-backup files only
 * after `project.json` is written, and leaves unrelated user `.txt` files in
 * the project's `Instructions/` folder in place (1.551).
 *
 * The page **id** names the textbox file, never its position, so moving a page
 * does not touch them. Every reader accepts format 1 as well, so an older
 * project opens unchanged and is written as format 2 the next time it is saved.
 *
 * The profiles in `Lemon MTL/Instructions/` stay the live source of truth
 * (1.534): a project that names profiles keeps a literal copy of each one in
 * its own folder on every save. When a named profile file is missing from
 * `Instructions/` on open (a copied folder, or a file removed outside the app),
 * the backup is copied back into `Instructions/` and used normally (1.540).
 * Settings-following chapters have no named primary profile and keep following
 * Settings; no Settings profile is backed up.
 */
object SceneSplit {

    /** The `format` value on disk once a project is split. */
    const val FORMAT = 2

    /** The folder holding one `<pageId>.json` per page. */
    const val TEXTBOXES = "textboxes"

    /** The folder holding the project's literal profile backups, named like the live one. */
    const val INSTRUCTIONS = "Instructions"

    /** Small manifest naming the profile slots a project used, read when project.json is lost (1.551). */
    const val PROFILE_MANIFEST = ".profile-slots.json"

    /** A textbox side file larger than this is refused instead of being read into memory (1.551). */
    const val MAX_TEXTBOX_BYTES = 8 * 1024 * 1024

    /** A scene larger than this is not read when looking up the previous profile backups. */
    private const val MAX_SCENE_BYTES = 32 * 1024 * 1024

    /** The longest profile file name base, matching `Instructions/` (1.229). */
    const val MAX_PROFILE_NAME = 60

    /** The profile a fresh install starts in; matches `Instructions/Default.txt`. */
    const val DEFAULT_PROFILE = "Default"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    /** The textbox file of one page. [pageId] must be a bare id (1.551). */
    fun textBoxFile(dir: File, pageId: String): File {
        require(SceneFiles.isSafePageId(pageId)) { "unsafe page id" }
        return File(File(dir, TEXTBOXES), "$pageId.json")
    }

    fun encodeTextBoxes(text: List<TextLayer>): String =
        json.encodeToString(ListSerializer(TextLayer.serializer()), text)

    /**
     * One page's text layers, or null when the file is absent or unreadable.
     *
     * An unreadable file is logged and treated as an empty page: one truncated
     * textbox file must not hide the rest of the chapter.
     */
    fun readTextBoxes(dir: File, pageId: String): List<TextLayer>? {
        if (!SceneFiles.isSafePageId(pageId)) {
            PipelineLog.line("textboxes: unsafe page id $pageId refused")
            return null
        }
        val file = textBoxFile(dir, pageId)
        if (!file.isFile) return null
        if (file.length() > MAX_TEXTBOX_BYTES) {
            PipelineLog.line("textboxes: ${file.name} is too large (${file.length()} bytes), ignored")
            return null
        }
        return runCatching {
            json.decodeFromString(
                ListSerializer(TextLayer.serializer()),
                file.readText().removePrefix("\uFEFF"),
            )
        }.getOrElse {
            PipelineLog.line("textboxes: ${file.name} unreadable, ${pageId} has no text")
            null
        }
    }

    /**
     * The cleaned file base of a profile, the same rule `Instructions/` uses
     * to name its files (1.189): invalid characters become `_`, surrounding
     * spaces and trailing dots are dropped, a blank name becomes `Default`, and
     * the name fits the filesystem's limit.
     */
    fun profileName(profile: String): String =
        profile.trim()
            .map { if (it in "<>:\"/\\|?*" || it.isISOControl()) '_' else it }
            .joinToString("")
            .trim()
            .trimEnd('.')
            .ifBlank { DEFAULT_PROFILE }
            .take(MAX_PROFILE_NAME)

    /** A profile's file name, `.txt` included, in `Instructions/` and backups alike. */
    fun profileFileName(profile: String): String = "${profileName(profile)}.txt"

    /**
     * The profiles a project names in its scene, in order: its own primary
     * profile when it has one, then its second profile when distinct. A
     * Settings-following chapter names no primary, so the active Settings
     * profile is deliberately absent - it has no backup to restore.
     */
    fun backupProfileNames(project: Project): List<String> {
        val names = ArrayList<String>(2)
        val seen = HashSet<String>()
        for (raw in listOf(project.run.instructionsProfile, project.run.instructionsProfile2)) {
            val name = raw.trim()
            if (name.isEmpty()) continue
            if (seen.add(profileFileName(name).lowercase(Locale.ROOT))) names += name
        }
        return names
    }

    /** The file names of the backups [project] keeps in its `Instructions/` folder. */
    fun backupProfileFileNames(project: Project): Set<String> =
        backupProfileNames(project).mapTo(HashSet()) { profileFileName(it) }

    /** A profile's literal backup file inside a project's `Instructions/` folder. */
    fun backupProfileFile(dir: File, profile: String): File =
        File(File(dir, INSTRUCTIONS), profileFileName(profile))

    /** A 1.540-1.541 backup that sat in the project root before the folder moved. */
    private fun legacyBackupProfileFile(dir: File, profile: String): File =
        File(dir, profileFileName(profile))

    /** Reads a profile backup without copying it into the live `Instructions/` folder (1.551). */
    fun readProfileBackup(dir: File, profile: String): String? {
        val file = backupProfileFile(dir, profile).takeIf { it.isFile }
            ?: legacyBackupProfileFile(dir, profile).takeIf { it.isFile }
            ?: return null
        return runCatching { file.readText().removePrefix("\uFEFF") }.getOrNull()
    }

    /** The profile slots a project used, saved beside its backups for pages-only recovery (1.551). */
    data class ProfileSlots(
        val primary: String = "",
        val secondary: String = "",
        val instructionsChosen: Boolean = false,
        val autoSecondaryDeclined: Boolean = false,
    )

    @Serializable
    private data class ProfileManifest(
        val version: Int = 1,
        val primary: String = "",
        val secondary: String = "",
        val instructionsChosen: Boolean = false,
        val autoSecondaryDeclined: Boolean = false,
    )

    /**
     * Reads the profile-slot manifest from `<project>/Instructions/` (1.551).
     * New folders always have a manifest, including one with blank slots and a
     * marker that no slots are named (1.552). Only older folders without a
     * manifest fall back to the backup file names, one slot per `.txt`; the
     * fallback cannot know which slot came first.
     */
    fun readProfileSlots(dir: File): ProfileSlots? {
        val manifest = File(File(dir, INSTRUCTIONS), PROFILE_MANIFEST)
        if (manifest.isFile) {
            if (manifest.length() > 64 * 1024) return null
            val decoded = runCatching {
                json.decodeFromString(ProfileManifest.serializer(), manifest.readText().removePrefix("\uFEFF"))
            }.getOrNull() ?: return null
            if (decoded.version != 1) return null
            return ProfileSlots(
                decoded.primary.trim(),
                decoded.secondary.trim(),
                decoded.instructionsChosen,
                decoded.autoSecondaryDeclined,
            )
        }
        val files = File(dir, INSTRUCTIONS).listFiles()
            ?.filter { it.isFile && it.extension.equals("txt", ignoreCase = true) }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            .orEmpty()
        if (files.isEmpty()) return null
        return ProfileSlots(
            primary = files.first().nameWithoutExtension,
            secondary = files.getOrNull(1)?.nameWithoutExtension.orEmpty(),
        )
    }

    /** What copying a backup back into `Instructions/` did. */
    enum class RestoreResult {
        /** The live file was missing and the backup was copied into place. */
        RESTORED,

        /** A live file is already there; it is never overwritten. */
        LIVE_EXISTS,

        /** The project folder has no backup for this profile. */
        NO_BACKUP,

        /** The copy could not be written (storage error). */
        FAILED,
    }

    /**
     * Copies `<project>/Instructions/<profile>.txt` (or a legacy root backup
     * from 1.540-1.541) to [liveFile] when [liveFile] is absent.
     *
     * A live profile is never overwritten: the copy only fills a missing file,
     * so an edited profile in `Instructions/` stays the source of truth. The
     * bytes are copied verbatim through a unique sibling temp file, so a kill
     * or concurrent restore cannot leave a truncated live profile under the
     * real name (1.551).
     */
    fun restoreProfileBackup(projectDir: File, profile: String, liveFile: File): RestoreResult {
        if (liveFile.exists()) return RestoreResult.LIVE_EXISTS
        val backup = backupProfileFile(projectDir, profile).takeIf { it.isFile }
            ?: legacyBackupProfileFile(projectDir, profile).takeIf { it.isFile }
            ?: return RestoreResult.NO_BACKUP
        val parent = liveFile.parentFile ?: return RestoreResult.FAILED
        return runCatching {
            parent.mkdirs()
            // A unique temp file per restore keeps two callers from writing or
            // moving the same partial file (1.551).
            val temp = File.createTempFile("profile-restore-", ".tmp", parent)
            try {
                temp.writeBytes(backup.readBytes())
                val moved = runCatching { Files.move(temp.toPath(), liveFile.toPath()) }.isSuccess
                if (moved) {
                    RestoreResult.RESTORED
                } else {
                    temp.delete()
                    if (liveFile.exists()) RestoreResult.LIVE_EXISTS else RestoreResult.FAILED
                }
            } finally {
                if (temp.exists()) temp.delete()
            }
        }.getOrElse { error ->
            PipelineLog.line("profiles: could not restore $profile: ${error.message}")
            if (liveFile.exists()) RestoreResult.LIVE_EXISTS else RestoreResult.FAILED
        }
    }

    /**
     * The old combined snapshot (`<project name> profile.txt`) that builds
     * 1.534-1.539 kept beside the scene, read only to recover a project whose
     * `project.json` was lost. Only the exact snapshot named for [projectName]
     * is read; another old project's snapshot is not used as this project's
     * guidance (1.546). New backups are never read this way: without the scene
     * there is no profile name to attach them to.
     */
    fun readLegacySnapshot(dir: File, projectName: String): String? {
        val file = dir.listFiles()
            ?.firstOrNull {
                it.isFile && it.name.equals("$projectName profile.txt", ignoreCase = true)
            }
            ?: return null
        return runCatching {
            file.readText().removePrefix("\uFEFF")
        }.getOrElse {
            PipelineLog.line("snapshot: ${file.name} unreadable")
            null
        }
    }

    /**
     * Old combined own-guidance snapshot, only for a format-2 scene that stored
     * none inline. Reads only the exact `<project name> profile.txt` snapshot,
     * never an arbitrary `* profile.txt` from an older name (1.546).
     */
    private fun readLegacyOwnGuidance(dir: File, project: Project): String? {
        val backups = backupProfileFileNames(project).mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
        val wanted = "${project.name} profile.txt"
        if (wanted.lowercase(Locale.ROOT) in backups) return null
        val file = dir.listFiles()
            ?.firstOrNull { it.isFile && it.name.equals(wanted, ignoreCase = true) }
            ?: return null
        return runCatching {
            file.readText().removePrefix("\uFEFF")
        }.getOrElse {
            PipelineLog.line("guidance: ${file.name} unreadable")
            null
        }
    }

    /**
     * Fills a format-2 scene from its side files.
     *
     * Every page's text comes from disk; a file that is missing or corrupt
     * leaves that part empty and the rest intact. Guidance is loaded into the
     * scene only for unfiled own guidance (`instructionsChosen`, no profile);
     * profile-backed and Settings-following chapters resolve live profiles from
     * `Instructions/` instead, so a copy of the scene is never mistaken for a
     * profile's current text.
     */
    fun hydrate(dir: File, project: Project): Project {
        val pages = project.pages.map { page ->
            page.copy(text = readTextBoxes(dir, page.id) ?: emptyList())
        }
        val own = project.run.instructionsChosen && project.run.instructionsProfile.isBlank()
        val instructions = when {
            !own -> ""
            project.instructions.isNotBlank() -> project.instructions
            else -> readLegacyOwnGuidance(dir, project).orEmpty()
        }
        return project.copy(pages = pages, instructions = instructions)
    }

    /**
     * Writes [project] in format 2: one textbox file per page, the literal
     * profile backups in [backups], and a `project.json` carrying neither text
     * boxes nor (unless own guidance is unfiled) guidance (1.533, 1.540).
     *
     * [backups] maps a named profile (see [backupProfileNames]) to the live
     * profile file's bytes. A profile without an entry here keeps the backup it
     * already has: a missing or unreadable live profile must not erase the last
     * good copy. Backups live in the project's `Instructions/` folder; a `.txt`
     * named by the previous scene's profile slots but not by the new one is
     * removed, while an unrelated user `.txt` placed there is kept (1.551). A
     * 1.540-1.541 root backup is migrated there when absent, and the root copy
     * is removed only when the `Instructions/` copy exists with identical bytes
     * (1.544, 1.546). A differing root file is left in place as user data.
     *
     * A root `.txt` whose bytes equal a live profile ([liveProfiles]) is removed
     * as a duplicate old backup (1.545); a user file with different contents is
     * left alone even if its name matches a live profile. Every other root
     * `.txt` file is left in place - dropped-profile backups, old combined
     * `<project name> profile.txt` snapshots and user files alike (1.546). Own
     * guidance that no profile holds stays inline in `project.json` because it
     * has no other home.
     *
     * Side files are written before the scene, so a kill halfway leaves the
     * previous scene rather than a scene promising files that never landed.
     * Stale textbox and backup files are deleted only after the scene is
     * written (1.551), so a kill before that leaves the previous scene and its
     * files intact. Only files named by the previous scene's profile slots are
     * removed from `Instructions/`; a user `.txt` placed there is kept. A page
     * with no text has no file, a textbox file of a page that is gone is
     * removed, and unchanged files are not rewritten.
     */
    fun write(
        dir: File,
        project: Project,
        backups: Map<String, ByteArray> = emptyMap(),
        liveProfiles: Map<String, ByteArray> = emptyMap(),
    ) {
        val previousBackupFiles = runCatching {
            val old = File(dir, "project.json")
            if (old.isFile && old.length() <= MAX_SCENE_BYTES) {
                val scene = json.decodeFromString(
                    Project.serializer(),
                    old.readText().removePrefix("\uFEFF"),
                )
                backupProfileFileNames(scene).mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
            } else {
                emptySet()
            }
        }.getOrDefault(emptySet())

        val boxDir = File(dir, TEXTBOXES).apply { mkdirs() }
        val kept = HashSet<String>()
        val staleTextBoxes = ArrayList<File>()
        for (page in project.pages) {
            val file = textBoxFile(dir, page.id)
            kept += file.name
            if (page.text.isEmpty()) {
                if (file.isFile) staleTextBoxes += file
                continue
            }
            val encoded = encodeTextBoxes(page.text)
            if (file.isFile && runCatching { file.readText() == encoded }.getOrDefault(false)) continue
            replaceFile(file, encoded.toByteArray())
        }
        boxDir.listFiles()?.forEach { f ->
            if (f.isFile && f.name !in kept) staleTextBoxes += f
        }

        val names = backupProfileNames(project)
        val backupDir = File(dir, INSTRUCTIONS).apply { mkdirs() }
        val backupFiles = names.mapTo(HashSet()) { profileFileName(it).lowercase(Locale.ROOT) }
        // Migrate a 1.540-1.541 root backup into Instructions/ before writing
        // the live copy. A failed copy keeps the root file; the root copy is
        // removed only when the new backup exists with identical bytes (1.544,
        // 1.546) - a differing root file stays as user data.
        for (name in names) {
            val target = backupProfileFile(dir, name)
            val legacy = legacyBackupProfileFile(dir, name)
            if (!target.isFile && legacy.isFile) {
                runCatching { replaceFile(target, legacy.readBytes()) }
                    .onFailure { PipelineLog.line("backup: could not migrate ${legacy.name}: ${it.message}") }
            }
        }
        for (name in names) {
            val bytes = backups[name] ?: continue
            val target = backupProfileFile(dir, name)
            if (target.isFile && runCatching { target.readBytes().contentEquals(bytes) }.getOrDefault(false)) {
                continue
            }
            replaceFile(target, bytes)
        }
        for (name in names) {
            val legacy = legacyBackupProfileFile(dir, name)
            if (!legacy.isFile) continue
            val target = backupProfileFile(dir, name)
            val same = target.isFile && runCatching {
                target.readBytes().contentEquals(legacy.readBytes())
            }.getOrDefault(false)
            if (same) legacy.delete()
        }
        val staleBackups = ArrayList<File>()
        backupDir.listFiles()?.forEach { f ->
            if (f.isFile && f.extension.equals("txt", ignoreCase = true) &&
                f.name.lowercase(Locale.ROOT) !in backupFiles &&
                f.name.lowercase(Locale.ROOT) in previousBackupFiles
            ) {
                staleBackups += f
            }
        }
        // A root `.txt` byte-identical to a live profile is a duplicate old
        // backup (1.545). Everything else in the root is left in place (1.546):
        // dropped-profile backups, old combined snapshots and user files.
        val liveByFile = liveProfiles.entries.associate {
            profileFileName(it.key).lowercase(Locale.ROOT) to it.value
        }
        if (liveByFile.isNotEmpty()) {
            dir.listFiles()?.forEach { f ->
                if (!f.isFile) return@forEach
                val lower = f.name.lowercase(Locale.ROOT)
                if (lower in backupFiles) return@forEach
                val live = liveByFile[lower] ?: return@forEach
                if (runCatching { f.readBytes().contentEquals(live) }.getOrDefault(false)) {
                    f.delete()
                }
            }
        }

        // Record the slots beside the backups so pages-only recovery can
        // reattach them after project.json is lost (1.551). Always write it,
        // even with blank slots: a manifest's presence tells recovery not to
        // fall back to every `.txt` in Instructions/ (1.552).
        val manifestFile = File(backupDir, PROFILE_MANIFEST)
        val primary = project.run.instructionsProfile.trim()
        val secondary = project.run.instructionsProfile2.trim()
        val manifest = ProfileManifest(
            primary = primary,
            secondary = secondary,
            instructionsChosen = project.run.instructionsChosen,
            autoSecondaryDeclined = project.run.autoSecondaryDeclined,
        )
        val bytes = json.encodeToString(ProfileManifest.serializer(), manifest).toByteArray()
        if (!manifestFile.isFile || runCatching { manifestFile.readBytes().contentEquals(bytes) }.getOrDefault(false).not()) {
            runCatching { replaceFile(manifestFile, bytes) }
                .onFailure { PipelineLog.line("backup: could not write ${manifestFile.name}: ${it.message}") }
        }

        val own = project.run.instructionsChosen && project.run.instructionsProfile.isBlank()
        val stored = project.copy(
            format = FORMAT,
            instructions = if (own) project.instructions else "",
            pages = project.pages.map { it.copy(text = emptyList()) },
        )
        replaceFile(File(dir, "project.json"), json.encodeToString(Project.serializer(), stored).toByteArray())

        // Delete only once the new scene is in place, so a kill mid-save cannot
        // leave the previous scene referring to a removed side file (1.551).
        staleTextBoxes.forEach { runCatching { it.delete() } }
        staleBackups.forEach { runCatching { it.delete() } }
    }
}
