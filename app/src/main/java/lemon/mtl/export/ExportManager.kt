package lemon.mtl.export

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import lemon.mtl.ai.PipelineLog
import lemon.mtl.data.HistoryCodec
import lemon.mtl.data.HistoryStore
import lemon.mtl.data.ProjectRepository
import lemon.mtl.data.moveIntoPlace
import lemon.mtl.domain.HistoryEntry
import lemon.mtl.domain.HistorySnapshot
import lemon.mtl.domain.combineGuidance
import lemon.mtl.domain.literalText
import lemon.mtl.data.SettingsRepository
import lemon.mtl.model.GuidanceSource
import lemon.mtl.model.Page
import lemon.mtl.model.Project
import lemon.mtl.model.Scope
import lemon.mtl.model.languages
import lemon.mtl.render.PageRenderer
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Writes rendered pages and project archives.
 *
 * Everything lands under `Lemon MTL/Exports/`, one folder per format:
 *
 * ```
 * Exports/Images/<project>/001_01.png
 * Exports/Comic Archive/<project>.cbz
 * Exports/Koharu desktop/<project>.khr
 * Exports/Lemon MTL project/<project>.zip
 * Exports/OCR texts/<project>.csv          (<group> -- <project>.csv in a group)
 * ```
 *
 * so an export always has the same predictable address, and the app's own tree
 * holds both what went in and what came out. A folder chosen in the sheet is a
 * persisted SAF tree and receives the same shape inside it. Re-exporting
 * replaces yesterday's file instead of leaving `name (1).png` behind.
 *
 * The writes are plain files: with all-files access they go straight into
 * `Lemon MTL/`, and without it into the private stand-in the project list uses,
 * so the two never disagree about where the storage root is.
 */
class ExportManager(
    private val context: Context,
    private val projects: ProjectRepository,
    private val settings: SettingsRepository,
    /**
     * Reads one guidance profile for an export: its text, or null when the file
     * is missing. An unreadable file falls back to the cached text or to the
     * supplied scene copy, matching what a run uses (1.400).
     */
    private val profileForExport: (String, String) -> String? = { name, _ ->
        projects.readInstructions(name)
    },
) {

    /** Profiles an export restored into `Instructions/`, for the VM to reload (1.543). */
    private val restoredProfiles = java.util.Collections.synchronizedSet(HashSet<String>())

    /** Returns and clears the profiles restored by the last export. */
    fun takeRestoredProfiles(): Set<String> = synchronized(restoredProfiles) {
        val copy = restoredProfiles.toSet()
        restoredProfiles.clear()
        copy
    }

    suspend fun export(
        project: Project,
        pages: List<Page>,
        format: ExportFormat,
        imageFormat: ExportImageFormat = ExportImageFormat.PNG,
        quality: Int = 90,
        history: HistorySnapshot = HistorySnapshot(),
        /** Output folder/file base; a batch passes a unique name for duplicate projects (1.480). */
        exportName: String = project.name,
        /** The project's group: its exports land under the group's folder (1.507). */
        group: String? = null,
        /** False for a read-only preview export: read backups without writing `Instructions/` (1.551). */
        restoreProfiles: Boolean = true,
        onProgress: (Float) -> Unit = {},
    ): ExportSummary = withContext(Dispatchers.IO) {
        require(pages.isNotEmpty()) { "There are no pages to export." }
        val q = quality.coerceIn(MIN_EXPORT_QUALITY, 100)
        val written = ArrayList<String>()
        val usedNames = HashSet<String>()
        val outputName = safeFolderName(exportName)
        when (format) {
            ExportFormat.IMAGES -> pages.forEachIndexed { index, page ->
                onProgress(index.toFloat() / pages.size)
                val bitmap = render(project, page)
                val name = uniqueExportName(imageName(index, page, imageFormat.extension), usedNames)
                writeBitmap(bitmap, format, outputName, name, imageFormat, q, group)
                bitmap.recycle()
                written += name
            }

            ExportFormat.CBZ -> {
                val asZip = settings.exportArchiveAsZip
                val name = "${outputName}.${if (asZip) "zip" else "cbz"}"
                writeStream(format, name, if (asZip) ZIP_MIME else CBZ_MIME, group) { output ->
                    writeCbz(project, pages, output, imageFormat, q, onProgress)
                }
                written += name
            }

            ExportFormat.KOHARU -> {
                val name = "${outputName}.khr"
                writeStream(format, name, KOHARU_MIME, group) { output ->
                    // The pair the run used, not the raw defaults of an old scene
                    // (1.199).
                    val (source, target) = languagesOf(project)
                    val named = project.copy(sourceLanguage = source, targetLanguage = target)
                    KoharuProjectWriter.write(context, projects, settings, named, pages, output)
                }
                written += name
            }

            ExportFormat.CSV -> {
                val name = "${outputName}.csv"
                writeStream(format, name, "text/csv", group) { output ->
                    // A BOM keeps spreadsheets from guessing a legacy encoding;
                    // the importer strips it.
                    output.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                    // The guidance the project actually translates with (1.194).
                    val guidance = guidanceOf(project, restoreProfiles).text
                    val (source, target) = languagesOf(project)
                    val named = project.copy(sourceLanguage = source, targetLanguage = target)
                    output.write(TranslationCsv.write(named, pages, guidance, outputName).toByteArray(Charsets.UTF_8))
                }
                written += name
            }

            ExportFormat.ZIP -> {
                val name = "${outputName}.zip"
                writeStream(format, name, ZIP_MIME, group) { output ->
                    // Only the pages this archive carries: a snapshot of a page
                    // left out would import with no artwork under it.
                    writeProjectArchive(
                        project,
                        pages,
                        output,
                        history.within(pages.mapTo(HashSet()) { it.id }),
                        restoreProfiles,
                    )
                }
                written += name
            }
        }
        onProgress(1f)
        ExportSummary(
            count = pages.size,
            destination = ExportLocation.describe(
                settings.exportTreeUri,
                format,
                // Images land in a folder, the rest are one file: name it.
                if (format == ExportFormat.IMAGES) outputName else written.last(),
                group,
            ),
            files = written,
        )
    }

    // ---- rendering ---------------------------------------------------------

    private fun render(project: Project, page: Page): Bitmap {
        val source = projects.pageBitmap(project.id, page)
        val cleanup = projects.cleanupBitmap(project.id, page)
        return PageRenderer.render(
            context = context,
            project = project,
            page = page,
            source = source,
            cleanup = cleanup,
            fontStack = settings.fonts(),
            // One source of truth: the same defaults the canvas uses, so an
            // export cannot disagree with the preview.
            defaults = settings.textDefaults(),
        ).bitmap
    }

    private fun writeCbz(
        project: Project,
        pages: List<Page>,
        output: OutputStream,
        imageFormat: ExportImageFormat,
        quality: Int,
        onProgress: (Float) -> Unit,
    ) {
        ZipOutputStream(output.buffered()).use { zip ->
            val used = HashSet<String>()
            for ((index, page) in pages.withIndex()) {
                onProgress(index.toFloat() / pages.size)
                val bitmap = render(project, page)
                zip.putNextEntry(
                    ZipEntry(uniqueExportName(imageName(index, page, imageFormat.extension), used)),
                )
                bitmap.compress(compressFormat(imageFormat), quality, zip)
                zip.closeEntry()
                bitmap.recycle()
            }
        }
    }

    /**
     * The language pair the project runs with, resolved by the model's single
     * rule (1.199): a chapter the sheet chose a pair for keeps it, and a scene
     * from before that follows Settings, as it did on 1.163. The exports name
     * the pair the run used.
     */
    private fun languagesOf(project: Project): Pair<String, String> =
        project.languages(settings.sourceLanguage, settings.targetLanguage)

    /**
     * The guidance a project translates with, resolved by the same rule the
     * sheet shows and the pipeline runs (1.194): its own profile while the file
     * is there, the text it typed itself, or Settings' active profile. A
     * deleted profile therefore cannot leave an export quoting guidance the
     * chapter no longer runs with.
     */
    private data class Guidance(
        val text: String,
        /** The primary profile's name when one holds the text. */
        val profile: String?,
        /** The second profile's name, when the chapter uses two (1.329). */
        val second: String?,
        val source: GuidanceSource,
    )

    private fun guidanceOf(project: Project, restoreProfiles: Boolean = true): Guidance {
        // A closed project exported from the list may name a profile whose
        // live file is gone; its literal backup in the project folder is put
        // back into Instructions/ first (1.540), exactly as opening it does.
        // Remember what was restored so the view model can reload its cache
        // after the export (1.543). A preview export must not write the live
        // folder; it reads the backup only for this export's guidance (1.551).
        if (restoreProfiles) {
            val restored = projects.restoreProfileBackups(project)
            if (restored.restored.isNotEmpty()) restoredProfiles.addAll(restored.restored)
        }
        fun profileText(name: String, fallback: String): String? =
            profileForExport(name, fallback)
                ?: if (!restoreProfiles) projects.readProfileBackup(project, name) else null
        val ref = project.run.instructionsProfile
        val fileText = if (ref.isBlank()) {
            null
        } else {
            profileText(ref, project.instructions)
        }
        // A provisional primary name resolves which second slot is distinct
        // before the source is known. A missing primary is `None` (1.573), not
        // Settings' active profile.
        val provisionalPrimary = when {
            fileText != null -> ref
            ref.isNotBlank() -> ""
            project.run.instructionsChosen -> ""
            else -> settings.instructionProfile
        }
        val secondCandidate = project.run.instructionsProfile2
            .takeIf { it.isNotBlank() && it != provisionalPrimary }
        val secondText = secondCandidate?.let { profileText(it, "") }
        val source = project.run.guidanceSource(profileKnown = fileText != null)
        // The second slot is a name too; a file that is gone is not named and
        // not sent, so the chapter exports what it still runs with (1.329). A
        // legacy chapter still following Settings is named by Settings' active
        // profile, so the comparison is against that name, not the empty stored
        // one (1.332).
        val second = if (secondText != null) secondCandidate else null
        val primary = when (source) {
            GuidanceSource.PROFILE -> fileText.orEmpty()
            GuidanceSource.OWN -> project.instructions
            GuidanceSource.NONE -> ""
            GuidanceSource.SETTINGS -> settings.instructions
        }
        return Guidance(
            text = combineGuidance(primary, secondText),
            profile = if (source == GuidanceSource.PROFILE) ref else null,
            second = second,
            source = source,
        )
    }

    /**
     * A restore archive, not a reading copy: the scene JSON plus every file the
     * scene points at. Only the pages being exported are included, so the scope
     * in the sheet means the same thing for all three formats.
     */
    /**
     * The project as one file. [history] is written in when the sheets asked
     * for it: the entry files a `history/` folder would hold, plus the cleanup
     * overlays and masks those older snapshots point at - they are no longer
     * any page's current state, and without them the first undo after an
     * import would paint over a page with a missing file.
     */
    /**
     * The scene as a project archive writes it: the pair and the guidance, and
     * never the chapter's stage ticks, scope or page ticks. Those are local to the phone
     * (1.212/1.218), so the exported `run` keeps the same three fields 1.211
     * wrote.
     */
    private fun archiveScene(json: Json, project: Project): String {
        val encoded = json.encodeToString(Project.serializer(), project)
        val scene = json.parseToJsonElement(encoded).jsonObject
        val run = scene["run"]?.jsonObject ?: return encoded
        val trimmed = JsonObject(run - "stages" - "stagesChosen" - "scope" - "selectedPages")
        return json.encodeToString(JsonObject.serializer(), JsonObject(scene + ("run" to trimmed)))
    }

    private fun writeProjectArchive(
        project: Project,
        pages: List<Page>,
        output: OutputStream,
        history: HistorySnapshot,
        restoreProfiles: Boolean = true,
    ) {
        val json = Json { prettyPrint = true; encodeDefaults = true }
        // The archive carries the pair and the guidance the run used, both
        // marked chosen, so an imported chapter keeps them rather than
        // resolving them against the next device's Settings (1.199, 1.209).
        // The guidance has to be written into the scene: the notes beside the
        // scene are a record and are never read back.
        val (source, target) = languagesOf(project)
        val guidance = guidanceOf(project, restoreProfiles)
        val pinned = guidance.text.isNotBlank()
        val archive = project.copy(
            pages = pages,
            sourceLanguage = source,
            targetLanguage = target,
            // The archive is one self-contained file (1.533): the scene JSON
            // carries the text boxes and the guidance inline, the pre-1.533
            // layout, so an importer (of this or an older build) reads it in
            // one decode. The split layout is only how a project sits on disk.
            format = 1,
            instructions = if (pinned) guidance.text else project.instructions,
            run = project.run.copy(
                languagesChosen = true,
                instructionsChosen = if (pinned) true else project.run.instructionsChosen,
                instructionsProfile = if (pinned) "" else project.run.instructionsProfile,
                // The joined text is pinned into the scene, so the archive does
                // not carry a second name that may not exist on the next phone
                // (1.329).
                instructionsProfile2 = if (pinned) "" else project.run.instructionsProfile2,
            ),
        )
        val written = HashSet<String>()
        ZipOutputStream(output.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("project.json"))
            zip.write(archiveScene(json, archive).toByteArray())
            zip.closeEntry()
            written += "project.json"

            // The guidance and the languages this project runs with, as readable
            // notes beside the scene (1.188). The scene now also carries the
            // resolved guidance (1.209), so an import keeps it; these files say
            // where it came from.
            writeRunNotes(zip, project, pages.size, written, restoreProfiles)

            for (page in pages) {
                val source = projects.pageFile(project.id, page)
                // A project deleted or changed during a list export used to
                // skip the page and still report success, leaving an archive
                // that was quietly incomplete.
                if (!source.isFile) {
                    throw IllegalStateException(
                        "The file for page **${literalText(page.label)}** is missing; the project changed during " +
                            "the export. Try the export again.",
                    )
                }
                zipEntry(zip, "pages/${source.name}", source, written)
                projects.cleanupFile(project.id, page)?.takeIf { it.isFile }
                    ?.let { zipEntry(zip, "cleanup/${it.name}", it, written) }
                projects.maskFile(project.id, page)?.takeIf { it.isFile }
                    ?.let { zipEntry(zip, "masks/${it.name}", it, written) }
            }

            if (!history.isEmpty) writeHistory(zip, archive, history, written)
        }
    }

    /**
     * The guidance and the languages the exported project runs with, written
     * beside the scene as plain text (1.188).
     *
     * The file is named after the instructions profile in force - `Default.txt`
     * - unless the project wrote guidance of its own, which is `project.txt`
     * then, because the profile's text is not what the project used. `export.txt`
     * names the languages and says where the guidance came from. Both sit at the
     * archive root: the importer takes only `pages/`, `cleanup/`, `masks/` and
     * `history/`, so they are a record for whoever opens the zip, never a second
     * source the app has to reconcile.
     */
    private fun writeRunNotes(
        zip: ZipOutputStream,
        project: Project,
        pageCount: Int,
        written: MutableSet<String>,
        restoreProfiles: Boolean = true,
    ) {
        val guidance = guidanceOf(project, restoreProfiles)
        val settingsProfile = settings.instructionProfile.ifBlank { "none" }
        // A project whose guidance lives in a profile (an imported chapter,
        // 1.189) files it under that name; one holding its own text is named for
        // what it is, and one following Settings for the profile it follows.
        // Two profiles are one joined note, named for what it is (1.329).
        val base = when {
            guidance.second != null -> "project"
            guidance.source == GuidanceSource.PROFILE -> safeFolderName(guidance.profile.orEmpty())
            guidance.source == GuidanceSource.OWN -> "project"
            guidance.source == GuidanceSource.NONE -> "none"
            else -> safeFolderName(settingsProfile)
        }
        val guidanceName = when {
            guidance.text.isBlank() -> null
            // A profile called "export" would collide with the notes file.
            "$base.txt" == NOTES_ENTRY -> "$base-instructions.txt"
            else -> "$base.txt"
        }
        if (guidanceName != null && written.add(guidanceName)) {
            zip.putNextEntry(ZipEntry(guidanceName))
            zip.write(guidance.text.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        val primaryName = when (guidance.source) {
            GuidanceSource.PROFILE -> guidance.profile.orEmpty()
            GuidanceSource.OWN -> "this project's own"
            GuidanceSource.NONE -> "none"
            GuidanceSource.SETTINGS -> settingsProfile
        }
        val instructions = when {
            guidanceName == null -> "none"
            guidance.second != null -> "$primaryName and ${guidance.second}, see $guidanceName"
            guidance.source == GuidanceSource.PROFILE -> "$primaryName, see $guidanceName"
            guidance.source == GuidanceSource.OWN -> "this project's own, see $guidanceName"
            guidance.source == GuidanceSource.NONE -> "none, see $guidanceName"
            else -> "$settingsProfile, see $guidanceName"
        }
        val notes = buildString {
            appendLine("Project: ${project.name}")
            val (source, target) = languagesOf(project)
            appendLine("Languages: $source → $target")
            appendLine("Instructions: $instructions")
            appendLine("Pages: $pageCount")
        }
        if (written.add(NOTES_ENTRY)) {
            zip.putNextEntry(ZipEntry(NOTES_ENTRY))
            zip.write(notes.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }

    /**
     * Writes the history folder as the archive carries it: both stacks, the
     * current-scene snapshot (`index.current`, 1.552), and the overlay/mask
     * files the entries point at. [project] is the exported scene, not the live
     * project, so the snapshot matches the archive's `project.json`.
     */
    private fun writeHistory(
        zip: ZipOutputStream,
        project: Project,
        history: HistorySnapshot,
        written: MutableSet<String>,
    ) {
        val undo = history.undo.map { putHistoryEntry(zip, it, written) }
        val redo = history.redo.map { putHistoryEntry(zip, it, written) }
        val current = putHistoryEntry(zip, HistoryEntry(project, emptyList()), written)
        zip.putNextEntry(ZipEntry(historyIndexName()))
        zip.write(HistoryCodec.encodeIndex(undo, redo, current))
        zip.closeEntry()

        val dir = projects.directory(project.id)
        for (entry in history.undo + history.redo) {
            for (page in entry.project.pages) {
                page.cleanupFile?.let { name ->
                    val file = File(dir, "cleanup/$name")
                    if (file.isFile) zipEntry(zip, "cleanup/$name", file, written)
                }
                page.maskFile?.let { name ->
                    val file = File(dir, "masks/$name")
                    if (file.isFile) zipEntry(zip, "masks/$name", file, written)
                }
            }
        }
    }

    /** The stack index inside the archive, in the shape an imported folder reads. */
    private fun historyIndexName(): String = "$HISTORY_FOLDER/${HistoryCodec.INDEX}"


    private fun putHistoryEntry(
        zip: ZipOutputStream,
        entry: HistoryEntry,
        written: MutableSet<String>,
    ): String {
        // The archive carries the chapter's pair and guidance, never its local
        // stage ticks, scope or page ticks (1.212/1.218/1.221). Undo/redo keeps
        // the live run in memory anyway, so the cleanup leaves the scene's
        // behavior unchanged.
        val archived = entry.copy(
            project = entry.project.copy(
                run = entry.project.run.copy(
                    stages = emptyList(),
                    stagesChosen = false,
                    scope = Scope.PAGE.name,
                    selectedPages = emptyList(),
                ),
            ),
        )
        val bytes = HistoryCodec.encode(archived)
        val name = HistoryCodec.name(bytes)
        val path = "$HISTORY_FOLDER/$name"
        if (written.add(path)) {
            zip.putNextEntry(ZipEntry(path))
            zip.write(bytes)
            zip.closeEntry()
        }
        return name
    }

    private fun zipEntry(
        zip: ZipOutputStream,
        name: String,
        file: File,
        written: MutableSet<String>,
    ) {
        if (!written.add(name)) return
        zip.putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(zip) }
        zip.closeEntry()
    }

    // ---- destinations ------------------------------------------------------

    /**
     * `<storage>/Exports/<format>/`. Images get a folder per project inside it;
     * every other format is one file named after the project.
     */
    private fun formatFolder(format: ExportFormat): File =
        File(File(projects.storageRoot(), EXPORTS), format.folder).apply { mkdirs() }

    private fun imageFolder(format: ExportFormat, group: String?, projectName: String): File =
        File(groupFolder(format, group), safeFolderName(projectName)).apply { mkdirs() }

    /**
     * The folder a format's exports land in, with the project's group under it
     * when there is one: `Exports/Images/<group>/`, or `Exports/Images/`.
     */
    private fun groupFolder(format: ExportFormat, group: String?): File {
        val parent = formatFolder(format)
        return if (group.isNullOrBlank()) {
            parent
        } else {
            File(parent, safeFolderName(group)).apply { mkdirs() }
        }
    }

    private fun writeBitmap(
        bitmap: Bitmap,
        format: ExportFormat,
        projectName: String,
        name: String,
        imageFormat: ExportImageFormat,
        quality: Int,
        group: String?,
    ) {
        val compress = compressFormat(imageFormat)
        if (settings.exportTreeUri.isNotBlank()) {
            val folder = treeFolder(
                exportFolderPath(format.folder, group?.let(::safeFolderName), safeFolderName(projectName)),
            )
            writeTreeDocument(folder, name, imageFormat.mime) { output ->
                check(bitmap.compress(compress, quality, output)) {
                    "Could not encode **${literalText(name)}**. Try another image format and export again."
                }
            }
            return
        }
        File(imageFolder(format, group, projectName), name).let { target ->
            writeFileAtomically(target) { output ->
                // A false here used to leave a 0-byte file and report success.
                check(bitmap.compress(compress, quality, output)) {
                    "Could not encode **${literalText(name)}**. Try another image format and export again."
                }
            }
        }
    }

    private fun writeStream(
        format: ExportFormat,
        name: String,
        mime: String,
        group: String?,
        body: (OutputStream) -> Unit,
    ) {
        if (settings.exportTreeUri.isNotBlank()) {
            val folder = treeFolder(exportFolderPath(format.folder, group?.let(::safeFolderName)))
            val document = writeTreeDocument(folder, name, mime, body)
            // The provider is a query, not a File: a provider that fails to
            // answer must not turn a written export into a reported failure.
            val size = runCatching { document.length() }.getOrDefault(0L)
            val mtime = runCatching { document.lastModified() }.getOrDefault(0L)
            PipelineLog.line(
                "export: ${document.name ?: name}, $size bytes, " +
                    "mtime $mtime (chosen folder)",
            )
            return
        }
        File(groupFolder(format, group), name).let { target ->
            writeFileAtomically(target, body)
            PipelineLog.line(
                "export: ${target.name}, ${target.length()} bytes, " +
                    "mtime ${target.lastModified()}",
            )
        }
    }

    /**
     * Writes [name] inside a chosen folder, reusing an existing document.
     *
     * `createFile` cannot replace a taken name - it appends " (1)" - and
     * deleting first left a window with no file at all, so a crash mid-write
     * lost the previous export. Opening the existing document with "wt"
     * truncates it in place: the name stays exactly the same, the provider sees
     * a write and updates its modified time, and the old archive is only gone
     * once the new bytes have replaced it byte for byte.
     *
     * A provider that refuses the "wt" mode (some cloud providers do) falls
     * back to the old delete-then-create, so the export still lands under the
     * same name instead of failing outright.
     */
    private fun writeTreeDocument(
        folder: DocumentFile,
        name: String,
        mime: String,
        body: (OutputStream) -> Unit,
    ): DocumentFile {
        val existing = folder.findFile(name)
        val target = existing
            ?: folder.createFile(mime, name)
            ?: throw IllegalStateException(
                "Could not create **${literalText(name)}** in the export folder. Check that the folder is " +
                    "writable and try again.",
            )
        val direct = runCatching {
            context.contentResolver.openOutputStream(target.uri, "wt")
        }.getOrNull()
        if (direct != null) {
            direct.use(body)
            return target
        }
        if (existing != null && !existing.delete()) {
            throw IllegalStateException(
                "Could not replace **${literalText(name)}** in the export folder. Check that the folder is " +
                    "writable and try again.",
            )
        }
        val fresh = folder.createFile(mime, name)
            ?: throw IllegalStateException(
                "Could not create **${literalText(name)}** in the export folder. Check that the folder is " +
                    "writable and try again.",
            )
        context.contentResolver.openOutputStream(fresh.uri)?.use(body)
            ?: throw IllegalStateException(
                "Could not write **${literalText(name)}** to the export folder. Check free space and folder " +
                    "permission, then try again.",
            )
        return fresh
    }

    /**
     * Writes through a `.part` beside the destination and renames it when the
     * body succeeds. A failure mid-archive then leaves no truncated file under
     * the real name, which a user could mistake for a good export.
     *
     * The rename carries the temp's timestamps, but the modified date is how a
     * user tells one export from yesterday's; it is stamped explicitly so no
     * filesystem or cached listing can leave the old number behind.
     */
    private fun writeFileAtomically(target: File, body: (OutputStream) -> Unit) {
        val temp = File(target.parentFile, target.name + ".part")
        try {
            temp.outputStream().use(body)
            moveIntoPlace(temp, target)
            target.setLastModified(System.currentTimeMillis())
        } catch (error: Throwable) {
            temp.delete()
            throw error
        }
    }

    /** Walks (creating what is missing) from the chosen tree to `path`. */
    private fun treeFolder(path: List<String>): DocumentFile {
        var folder = DocumentFile.fromTreeUri(context, Uri.parse(settings.exportTreeUri))
            ?: throw IllegalStateException(
                "The export folder is no longer available. Pick the folder again in the export " +
                    "sheet, or reset it to the default.",
            )
        // A saved tree can outlive its permission (a reinstall revokes the
        // persistable grant); failing with the real reason beats "could not
        // create the folder".
        if (!folder.canRead() || !folder.canWrite()) {
            throw IllegalStateException(
                "The chosen export folder can no longer be used. Pick the folder again in the " +
                    "export sheet, or reset it to the default.",
            )
        }
        for (name in path) {
            folder = folder.findFile(name)?.takeIf { it.isDirectory }
                ?: folder.createDirectory(name)
                ?: throw IllegalStateException(
                    "Could not create the **${literalText(name)}** folder in the export folder. Check that the " +
                        "folder is writable and try again.",
                )
        }
        return folder
    }

    private fun imageName(index: Int, page: Page, extension: String): String =
        exportImageName(
            index = index,
            label = page.label,
            extension = extension,
            keepOriginalName = !settings.removeOriginalName,
            digits = settings.exportNameDigits,
        )

    private fun compressFormat(format: ExportImageFormat): Bitmap.CompressFormat = when (format) {
        ExportImageFormat.PNG -> Bitmap.CompressFormat.PNG
        ExportImageFormat.JPEG -> Bitmap.CompressFormat.JPEG
        // WEBP_LOSSY arrived in API 30; the deprecated WEBP still writes a real
        // WebP container on 26-29.
        ExportImageFormat.WEBP ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
    }

    private companion object {
        const val EXPORTS = "Exports"

        /** The project archive's note file: languages and where the guidance came from. */
        const val NOTES_ENTRY = "export.txt"

        /** The folder a project folder keeps its undo history in. */
        const val HISTORY_FOLDER = HistoryStore.FOLDER
        const val CBZ_MIME = "application/vnd.comicbook+zip"
        const val ZIP_MIME = "application/zip"
        const val KOHARU_MIME = "application/octet-stream"
    }
}
