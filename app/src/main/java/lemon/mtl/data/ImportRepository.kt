package lemon.mtl.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.serialization.json.Json
import lemon.mtl.ai.PipelineLog
import lemon.mtl.domain.NaturalOrder
import lemon.mtl.export.CsvImportMode
import lemon.mtl.export.TranslationCsv
import lemon.mtl.model.Page
import lemon.mtl.model.Project
import lemon.mtl.model.Scope
import lemon.mtl.model.TextDefaults
import lemon.mtl.model.newId
import lemon.mtl.render.TextFit
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Imports images, ZIP/CBZ page archives, project archives and translation CSVs.
 *
 * A ZIP is a *project* archive when it carries a `project.json`; its pages,
 * cleanup and masks are restored from the scene file, so page order and layer
 * data survive and a mask is never mistaken for a page. Any other ZIP is a page
 * archive, ordered naturally by file name.
 */
class ImportRepository(
    private val context: Context,
    private val projects: ProjectRepository,
) {

    data class ImportResult(val project: Project, val added: Int, val skipped: Int)

    /**
     * A picked replacement image read once during confirmation preparation
     * (1.550). [source] is a cache copy of the bytes when the pick was valid;
     * [size] is null and [source] is null when the file could not be read,
     * decoded as an image or was not complete.
     */
    data class PickedReplacement(
        val fileName: String,
        val size: Pair<Int, Int>?,
        val source: File?,
    ) {
        val readable: Boolean get() = size != null && source != null
    }

    /**
     * A replacement image validated and staged beside its target, not yet
     * placed under the final name (1.550). [oldFile] is the existing page image
     * when it lives at a different path; when the target path is the old image's
     * path, the old bytes stay in place until [installPageImage] backs them up.
     */
    data class ReplacedPageImage(
        val page: Page,
        val stagedFile: File,
        val targetFile: File,
        val oldFile: File?,
    )

    /** A staged image placed at its final path; [backupFile] holds the previous bytes for rollback (1.550). */
    data class InstalledPageImage(val item: ReplacedPageImage, val backupFile: File?)

    private data class WrittenPageImage(val file: File, val width: Int, val height: Int)

    private data class EncodedPageImage(
        val bytes: ByteArray,
        val extension: String,
        val width: Int,
        val height: Int,
    )

    private val imageExtensions = SceneFiles.IMAGE_EXTENSIONS
    private val json = Json { ignoreUnknownKeys = true }
    private val koharu = KoharuImport(context, projects)

    fun displayName(uri: Uri): String {
        val resolver = context.contentResolver
        val name = runCatching {
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
        }.getOrNull()
        return name ?: uri.lastPathSegment ?: "page"
    }

    fun isCsv(uri: Uri): Boolean = displayName(uri).endsWith(".csv", ignoreCase = true)

    fun isKoharu(uri: Uri): Boolean = koharu.isKoharu(uri)

    fun isArchive(uri: Uri): Boolean {
        val name = displayName(uri).lowercase()
        return name.endsWith(".zip") || name.endsWith(".cbz")
    }

    // ---- translations ------------------------------------------------------

    /**
     * Applies a chatbot's CSV to the project; null when it held no usable rows.
     *
     * Only boxes that received a non-blank translation are auto-trimmed to
     * their text (1.431), with the same fonts and text defaults the editor
     * uses; untouched boxes keep whatever frame they had.
     */
    fun importCsv(
        project: Project,
        uri: Uri,
        fontStack: List<String>,
        defaults: TextDefaults,
        mode: CsvImportMode = CsvImportMode.OVERWRITE,
    ): TranslationCsv.ApplyResult? {
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                readLimited(input, MAX_CSV_BYTES)?.toString(Charsets.UTF_8)
            }
        }.getOrNull() ?: return null
        val rows = TranslationCsv.parse(text)
        if (rows.isEmpty()) return null
        val result = TranslationCsv.apply(project, rows, mode)
        val trimmed = result.project.copy(
            pages = result.project.pages.map { page ->
                val ids = result.affected[page.id] ?: return@map page
                TextFit.tighten(context, page, ids, fontStack, defaults)
            },
        )
        val finalResult = result.copy(project = trimmed)
        projects.save(finalResult.project)
        return finalResult
    }

    // ---- project archive ---------------------------------------------------

    /** Reads the scene file out of a project archive without extracting anything. */
    fun peekProject(uri: Uri): Project? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name == "project.json") {
                        val bytes = readLimited(zip, MAX_SCENE_BYTES) ?: return@use null
                        val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
                        return@use runCatching {
                            json.decodeFromString(Project.serializer(), text)
                        }.getOrNull()
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
                null
            }
        }
    }.getOrNull()

    /**
     * Extracts a project archive into `Lemon MTL/<name>/` and returns the scene.
     * Only the files the scene references are written; page order comes from
     * the JSON, never from the order of entries in the archive.
     */
    fun importProject(uri: Uri, groupName: String? = null, instructionProfile: String = ""): Project? {
        if (koharu.isKoharu(uri)) return koharu.import(uri, groupName, instructionProfile)
        val parsed = peekProject(uri) ?: return null
        // The scene comes from the archive, so its file names are untrusted:
        // `../` in a page name would escape the project folder.
        val unsafe = parsed.pages.any { page ->
            !SceneFiles.isSafePageId(page.id) ||
                !SceneFiles.isSafe(page.imageFile) ||
                page.cleanupFile?.let { !SceneFiles.isSafe(it) } == true ||
                page.maskFile?.let { !SceneFiles.isSafe(it) } == true
        }
        if (unsafe) return null
        // Only an archive that carries chosen, non-blank guidance files a
        // profile, so only then does the project folder avoid existing profile
        // names and keep the pair sharing one name (1.571).
        val carriesGuidance = parsed.run.instructionsChosen && parsed.instructions.isNotBlank()
        val dir = projects.newFolder(parsed.name, groupName = groupName, avoidProfiles = carriesGuidance)
        // A project archive must not reuse the source project's id: two projects
        // sharing an id break list keys and folder lookup. Page and layer ids
        // are internal to the project and can stay.
        val scene = parsed.copy(
            id = lemon.mtl.model.newId("p"),
            name = if (dir.name != parsed.name) dir.name else parsed.name,
            // A zip carries the pair and the guidance, never the stage ticks,
            // scope or page ticks: those are local to the phone that exported it
            // (1.212/1.218/1.221). A scene from 1.181-1.209 may still name them;
            // they are dropped here. An archive with no guidance of its own pins
            // the current Settings profile once (1.573; blank is `None`), while
            // an archive carrying guidance keeps it for `fileImportedGuidance` to
            // file as a project-named profile.
            instructions = if (carriesGuidance) parsed.instructions else "",
            run = parsed.run.copy(
                stages = emptyList(),
                stagesChosen = false,
                scope = Scope.PAGE.name,
                selectedPages = emptyList(),
                instructionsChosen = if (carriesGuidance) parsed.run.instructionsChosen else true,
                instructionsProfile = if (carriesGuidance) {
                    parsed.run.instructionsProfile
                } else {
                    instructionProfile
                },
            ),
            // An imported project was used now, whatever stamp the archive
            // carried; otherwise "last used" would put a fresh import below
            // projects the archive's author touched months ago.
            lastUsedAt = System.currentTimeMillis(),
            // A scene claims its page size and the canvas allocates that much:
            // a hand-made archive asking for 60,000 px would take gigabytes on
            // open. Read() clamps the same way; an import must not skip it.
            pages = parsed.pages.map { page ->
                val width = SceneFiles.clampEdge(page.width)
                val height = SceneFiles.clampEdge(page.height)
                if (width == page.width && height == page.height) page
                else page.copy(width = width, height = height)
            },
        )
        projects.register(scene, dir)

        val wanted = HashSet<String>()
        for (page in scene.pages) {
            wanted += "pages/${page.imageFile}"
            page.cleanupFile?.let { wanted += "cleanup/$it" }
            page.maskFile?.let { wanted += "masks/$it" }
        }
        val requiredPages = scene.pages.map { "pages/${it.imageFile}" }.toSet()
        val historyFiles = HashSet<String>()
        var structureBytes = 0L

        val failed = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(BufferedInputStream(input)).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        // History travels beside the scene, and the page images,
                        // overlays and masks *its* snapshots point at are no page's
                        // current state: those folders are taken whole and pruned
                        // below, once the entries say what is really referenced.
                        val history = name.startsWith("$HISTORY/")
                        val take = !entry.isDirectory &&
                            (name in wanted || history || isSceneFolder(name))
                        if (take) {
                            val limit = if (history) MAX_HISTORY_ENTRY_BYTES else MAX_ARCHIVE_ENTRY_BYTES
                            // Entries are untrusted: never write outside the
                            // project folder, and never unroll a giant entry.
                            if (inside(dir, name) && (entry.size < 0 || entry.size <= limit)) {
                                val target = File(dir, name)
                                target.parentFile?.mkdirs()
                                val copied = target.outputStream().use { output ->
                                    copyLimited(zip, output, limit)
                                }
                                structureBytes += if (copied) target.length() else 0L
                                if (!copied) {
                                    target.delete()
                                } else if (history) {
                                    historyFiles += name.removePrefix("$HISTORY/")
                                    wanted.remove(name)
                                } else if (SceneFiles.isCompleteImage(target)) {
                                    // A truncated entry is not the page it claims
                                    // to be; it stays "missing" and the import
                                    // fails by name.
                                    wanted.remove(name)
                                } else {
                                    target.delete()
                                }
                            }
                        }
                        if (structureBytes > MAX_STRUCTURE_BYTES) error("archive is too large")
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            }
        }.isFailure

        // A page without its image is a broken import, not a blank page.
        if (failed || requiredPages.any { it in wanted }) {
            projects.discard(dir)
            return null
        }

        val adopted = adoptHistory(dir, scene, historyFiles)
        pruneArchive(dir, scene, adopted)
        projects.save(scene)
        return scene
    }

    /**
     * The files an imported undo history still points at. Everything else the
     * archive carried for it is dropped.
     */
    private data class AdoptedHistory(
        val cleanup: Set<String> = emptySet(),
        val masks: Set<String> = emptySet(),
        val pages: Set<String> = emptySet(),
    )

    /**
     * Reads the undo history an archive carried, and rewrites it for this copy.
     *
     * A snapshot holds the *old* project id and name, and the id is internal:
     * restored unchanged it would point the app at a project that does not
     * exist. Each entry is decoded and re-encoded under the new id, which also
     * checks it, and the files it references are reported so that the import
     * keeps them. The archive's current-scene snapshot (`index.current`, 1.552)
     * is rewritten too, so recovery is not one edit behind.
     *
     * Anything unreadable drops the whole history - a stack with a hole undoes a
     * state the user never had - and the import itself still succeeds.
     */
    private fun adoptHistory(dir: File, scene: Project, names: Set<String>): AdoptedHistory? {
        val folder = File(dir, HISTORY)
        val indexFile = File(folder, HistoryCodec.INDEX)
        if (names.isEmpty() || !indexFile.isFile) {
            folder.deleteRecursively()
            return null
        }
        return runCatching {
            val index = HistoryCodec.decodeIndex(indexFile.readBytes()) ?: error("unreadable index")

            fun rewriteOne(name: String): String {
                if (name !in names) error("$name is missing")
                val entry = HistoryCodec.decode(File(folder, name).readBytes())
                    ?: error("$name is unreadable")
                val bytes = HistoryCodec.encode(
                    entry.copy(
                        project = entry.project.copy(
                            id = scene.id,
                            name = scene.name,
                            // A history entry is local state: an archive may
                            // carry an older build's stage ticks, scope or page
                            // ticks, but they are not this phone's and are
                            // dropped with the scene's.
                            run = entry.project.run.copy(
                                stages = emptyList(),
                                stagesChosen = false,
                                scope = Scope.PAGE.name,
                                selectedPages = emptyList(),
                            ),
                        ),
                    ),
                )
                val rewritten = HistoryCodec.name(bytes)
                File(folder, rewritten).writeBytes(bytes)
                return rewritten
            }

            val undo = index.undo.takeLast(MAX_HISTORY_ENTRIES).map(::rewriteOne)
            val redo = index.redo.takeLast(MAX_HISTORY_ENTRIES).map(::rewriteOne)
            val current = index.current?.let(::rewriteOne)
            indexFile.writeBytes(HistoryCodec.encodeIndex(undo, redo, current))

            val cleanup = HashSet<String>()
            val masks = HashSet<String>()
            val pages = HashSet<String>()
            val kept = undo + redo + listOfNotNull(current)
            for (name in kept) {
                val entry = HistoryCodec.decode(File(folder, name).readBytes()) ?: continue
                for (page in entry.project.pages) {
                    pages += page.imageFile
                    page.cleanupFile?.let { cleanup += it }
                    page.maskFile?.let { masks += it }
                }
            }
            // The files the rewrite replaced are not referenced any more.
            folder.listFiles()?.forEach { file ->
                if (file.isFile && file.name != HistoryCodec.INDEX &&
                    file.name !in kept
                ) {
                    file.delete()
                }
            }
            AdoptedHistory(cleanup, masks, pages)
        }.getOrElse { error ->
            PipelineLog.line("import: the undo history was dropped (${error.message})")
            folder.deleteRecursively()
            null
        }
    }

    /** Drops the overlays, masks and page images nothing refers to any more. */
    private fun pruneArchive(dir: File, scene: Project, history: AdoptedHistory?) {
        val keepCleanup = HashSet(history?.cleanup.orEmpty())
        val keepMask = HashSet(history?.masks.orEmpty())
        val keepPages = HashSet(history?.pages.orEmpty())
        scene.pages.forEach { page ->
            keepPages += page.imageFile
            page.cleanupFile?.let { keepCleanup += it }
            page.maskFile?.let { keepMask += it }
        }
        File(dir, "cleanup").listFiles()?.forEach { if (it.isFile && it.name !in keepCleanup) it.delete() }
        File(dir, "masks").listFiles()?.forEach { if (it.isFile && it.name !in keepMask) it.delete() }
        File(dir, "pages").listFiles()?.forEach { if (it.isFile && it.name !in keepPages) it.delete() }
    }

    /** A folder an import may carry: artwork, overlays, masks and history. */
    private fun isSceneFolder(name: String): Boolean =
        name.startsWith("pages/") || name.startsWith("cleanup/") ||
            name.startsWith("masks/") || name.startsWith("$HISTORY/")

    // ---- page images -------------------------------------------------------

    suspend fun import(project: Project, uris: List<Uri>): ImportResult {
        // A picked batch arrives in the picker's order, which is the file
        // system's rather than the chapter's: "10" can come before "2". Sort
        // the names naturally, as an archive's entries already are (1.337),
        // so an import lands in reading order whatever the picker did.
        val ordered = uris.sortedBy { NaturalOrder.key(displayName(it)) }
        val pages = project.pages.toMutableList()
        var added = 0
        var skipped = 0
        for (uri in ordered) {
            val name = displayName(uri)
            val extension = name.substringAfterLast('.', "").lowercase()
            if (extension in setOf("zip", "cbz")) {
                // A project archive must never be unrolled into pages.
                if (peekProject(uri) != null) {
                    skipped++
                    continue
                }
                val (archiveAdded, archiveSkipped) = importArchive(project, uri, pages)
                added += archiveAdded
                skipped += archiveSkipped
                if (archiveAdded == 0 && archiveSkipped == 0) skipped++
                continue
            }
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { readLimited(it, MAX_IMAGE_BYTES) }
            }.getOrNull()
            if (bytes == null) {
                skipped++
                continue
            }
            val page = createPage(project.id, name, bytes, pages.size + 1)
            if (page != null) {
                pages += page
                added++
            } else {
                skipped++
            }
        }
        val updated = project.copy(pages = pages)
        projects.save(updated)
        return ImportResult(updated, added, skipped)
    }

    /**
     * A page archive is spooled to cache files and decoded one page at a time,
     * instead of holding the whole chapter in memory. Names are sorted
     * naturally before decoding so page order still comes from the archive.
     */
    private fun importArchive(project: Project, uri: Uri, pages: MutableList<Page>): Pair<Int, Int> {
        val spool = File(context.cacheDir, "import-${System.currentTimeMillis()}").apply { mkdirs() }
        val entries = mutableListOf<Pair<String, File>>()
        var added = 0
        var skipped = 0
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(BufferedInputStream(input)).use { zip ->
                    var entry = zip.nextEntry
                    var total = 0L
                    while (entry != null) {
                        val name = entry.name
                        val extension = name.substringAfterLast('.', "").lowercase()
                        if (!entry.isDirectory && extension in imageExtensions && !name.startsWith("__MACOSX")) {
                            val file = File(spool, "page-${entries.size + skipped}")
                            val copied = file.outputStream().use { output ->
                                copyLimited(zip, output, MAX_IMAGE_BYTES.toLong())
                            }
                            if (copied) {
                                total += file.length()
                                if (total <= MAX_ARCHIVE_BYTES) {
                                    entries += name.substringAfterLast('/') to file
                                } else {
                                    file.delete()
                                    skipped++
                                }
                            } else {
                                file.delete()
                                skipped++
                            }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            }
            entries.sortedBy { NaturalOrder.key(it.first) }.forEach { (name, file) ->
                val bytes = file.inputStream().use { readLimited(it, MAX_IMAGE_BYTES) }
                if (bytes != null) {
                    val page = createPage(project.id, name, bytes, pages.size + 1)
                    if (page != null) {
                        pages += page
                        added++
                    } else {
                        skipped++
                    }
                } else {
                    skipped++
                }
                file.delete()
            }
        } finally {
            spool.deleteRecursively()
        }
        return added to skipped
    }

    /**
     * Reads one picked replacement image once, checks it is a complete image
     * with readable bounds (same 3000 px cap as import) and keeps a cache copy
     * for the confirmed replacement. An unreadable or incomplete pick comes
     * back with [PickedReplacement.readable] false so the caller can refuse it
     * before opening the confirmation (1.550).
     */
    fun prepareReplacementPick(uri: Uri): PickedReplacement {
        val name = displayName(uri)
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { readLimited(it, MAX_IMAGE_BYTES) }
        }.getOrNull() ?: return PickedReplacement(name, null, null)
        if (!SceneFiles.isCompleteImage(bytes)) return PickedReplacement(name, null, null)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return PickedReplacement(name, null, null)
        val dir = File(context.cacheDir, "replace-picks").apply { mkdirs() }
        pruneReplacementCache()
        val source = File(dir, "pick-${System.nanoTime()}.img")
        val written = runCatching { source.writeBytes(bytes) }.isSuccess
        if (!written) {
            source.delete()
            return PickedReplacement(name, null, null)
        }
        return PickedReplacement(name, outputSize(bounds.outWidth, bounds.outHeight), source)
    }

    /** Removes cached replacement picks older than a day; safe to call at startup (1.551). */
    fun pruneReplacementCache() {
        val dir = File(context.cacheDir, "replace-picks")
        if (!dir.isDirectory) return
        val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) file.delete()
        }
    }

    /** Removes a cached pick after cancel, failure or a committed replacement (1.550). */
    fun discardReplacementPick(pick: PickedReplacement) {
        pick.source?.delete()
    }

    /**
     * Replaces the artwork of [page] with the staged bytes read from [source],
     * keeping its id, label, text boxes, translations, cleanup and masks. The
     * image is validated and decoded now, but only written to a staged file
     * beside the page folder's final name; [installPageImage] places it and
     * keeps the old bytes for rollback until the caller commits (1.547, 1.550).
     */
    fun replacePageImage(
        projectId: String,
        page: Page,
        position: Int,
        name: String,
        source: File,
    ): ReplacedPageImage? {
        val bytes = runCatching {
            source.inputStream().use { readLimited(it, MAX_IMAGE_BYTES) }
        }.getOrNull() ?: return null
        val encoded = encodePageImage(name, bytes) ?: return null
        val target = projects.newPageFile(projectId, page.id, encoded.extension, position)
        val parent = target.parentFile ?: return null
        val staged = File(parent, ".replace-${page.id}-${System.nanoTime()}.tmp")
        val written = runCatching { staged.writeBytes(encoded.bytes) }.isSuccess
        if (!written) {
            staged.delete()
            return null
        }
        val old = projects.pageFile(projectId, page)
        return ReplacedPageImage(
            page = page.copy(
                imageFile = target.name,
                width = encoded.width,
                height = encoded.height,
                imageRevision = page.imageRevision + 1,
            ),
            stagedFile = staged,
            targetFile = target,
            oldFile = old.takeIf { it.isFile && it.absolutePath != target.absolutePath },
        )
    }

    /**
     * Moves one staged replacement into place, copying any file already at the
     * target to a hidden backup so [rollbackPageImage] can restore it. The
     * backup name carries the new image revision and target file name so
     * `ProjectRepository.sweep` can restore the old bytes when the scene never
     * saved the replacement, or delete them once it did (1.552). Returns null
     * after cleaning up if the target cannot be written (1.550).
     */
    fun installPageImage(item: ReplacedPageImage): InstalledPageImage? {
        val target = item.targetFile
        val backup = if (target.isFile) {
            val file = File(
                target.parentFile,
                ".replace-backup-${item.page.id}-${item.page.imageRevision}-${System.nanoTime()}-${target.name}.tmp",
            )
            if (copyFile(target, file)) {
                file
            } else {
                file.delete()
                item.stagedFile.delete()
                return null
            }
        } else {
            null
        }
        val moved = runCatching { moveIntoPlace(item.stagedFile, target) }.isSuccess
        if (!moved) {
            if (backup != null) runCatching { moveIntoPlace(backup, target) }
            item.stagedFile.delete()
            return null
        }
        return InstalledPageImage(item, backup)
    }

    /** Puts the previous image back, or removes the new file when the target was new (1.550). */
    fun rollbackPageImage(installed: InstalledPageImage) {
        val target = installed.item.targetFile
        val backup = installed.backupFile
        if (backup != null) {
            runCatching { moveIntoPlace(backup, target) }.onFailure { error ->
                PipelineLog.line("replace image: could not restore ${target.name}: ${error.message}")
            }
        } else {
            runCatching { target.delete() }
        }
        installed.item.stagedFile.delete()
    }

    /** Drops the backup and any old image file once the scene and history are saved (1.550). */
    fun commitPageImage(installed: InstalledPageImage) {
        installed.backupFile?.let { backup -> runCatching { backup.delete() } }
        installed.item.oldFile?.let { old ->
            if (old.absolutePath != installed.item.targetFile.absolutePath) {
                runCatching { old.delete() }
            }
        }
    }

    /** Removes a staged file when the replacement is abandoned before installing it (1.550). */
    fun discardStagedPageImage(item: ReplacedPageImage) {
        item.stagedFile.delete()
    }

    private fun copyFile(source: File, target: File): Boolean = runCatching {
        source.inputStream().use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
    }.isSuccess

    /** Final page dimensions after the same 3000 px cap import applies. */
    private fun outputSize(width: Int, height: Int): Pair<Int, Int> {
        val longest = maxOf(width, height)
        if (longest <= MAX_EDGE) return width to height
        val scale = MAX_EDGE.toFloat() / longest
        return (width * scale).toInt().coerceAtLeast(1) to (height * scale).toInt().coerceAtLeast(1)
    }

    private fun createPage(projectId: String, name: String, bytes: ByteArray, index: Int): Page? {
        val pageId = newId("pg")
        val label = name.substringBeforeLast('.').ifBlank { "Page $index" }
        val written = writePageImage(projectId, pageId, index, name, bytes) ?: return null
        return Page(
            id = pageId,
            label = label,
            imageFile = written.file.name,
            width = written.width,
            height = written.height,
        )
    }

    /**
     * Validates, decodes (downsampling an oversized source once) and writes one
     * page image under [pageId] at [position], returning the written file and
     * its final size. Shared by new-page import and in-place replacement.
     */
    private fun writePageImage(
        projectId: String,
        pageId: String,
        position: Int,
        name: String,
        bytes: ByteArray,
    ): WrittenPageImage? {
        val encoded = encodePageImage(name, bytes) ?: return null
        val file = projects.newPageFile(projectId, pageId, encoded.extension, position)
        replaceFile(file, encoded.bytes)
        return WrittenPageImage(file, encoded.width, encoded.height)
    }

    /**
     * Checks the image is complete, decodes its bounds and downsamples an
     * oversized source once. Shared by page import and replacement staging
     * (1.550).
     */
    private fun encodePageImage(name: String, bytes: ByteArray): EncodedPageImage? {
        // A stream that ended early still decodes, with the missing rows black.
        // Skipping it is honest; a cropped page on the canvas is not.
        if (!SceneFiles.isCompleteImage(bytes)) {
            PipelineLog.line("import: $name is incomplete, skipped")
            return null
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= MAX_EDGE) {
            return EncodedPageImage(
                bytes = bytes,
                extension = extensionFor(name, bounds),
                width = bounds.outWidth,
                height = bounds.outHeight,
            )
        }

        // Oversized source: downsample once so a phone can hold the page and
        // its cleanup overlay in memory together.
        val sample = BitmapFactory.Options().apply {
            inSampleSize = SceneFiles.sampleSize(bounds.outWidth, bounds.outHeight, MAX_EDGE)
        }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, sample) ?: return null
        val scaled = if (maxOf(bitmap.width, bitmap.height) > MAX_EDGE) {
            val scale = MAX_EDGE.toFloat() / maxOf(bitmap.width, bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }
        val encoded = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 95, encoded)
        val width = scaled.width
        val height = scaled.height
        if (scaled !== bitmap) bitmap.recycle()
        scaled.recycle()
        return EncodedPageImage(encoded.toByteArray(), "jpg", width, height)
    }

    private fun extensionFor(name: String, bounds: BitmapFactory.Options): String {
        val fromName = name.substringAfterLast('.', "").lowercase()
        if (fromName in imageExtensions) return fromName
        return when (bounds.outMimeType) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            else -> "jpg"
        }
    }


    private fun readLimited(input: InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun copyLimited(input: InputStream, output: OutputStream, limit: Long): Boolean {
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return true
            total += read
            if (total > limit) return false
            output.write(buffer, 0, read)
        }
    }

    /** True when [name] resolves inside [base]; a zip entry may say `../`. */
    private fun inside(base: File, name: String): Boolean = runCatching {
        val root = base.canonicalFile
        val target = File(base, name).canonicalFile
        target.path.startsWith(root.path + File.separator)
    }.getOrDefault(false)

    private companion object {
        /** The history folder inside a project, and its entry prefix in an archive. */
        const val HISTORY = HistoryStore.FOLDER

        /** Longest edge kept for a page; koharu has no cap, a phone needs one. */
        const val MAX_EDGE = 3000

        /** A scene file is small; anything larger is not a project.json. */
        const val MAX_SCENE_BYTES = 1_000_000
        const val MAX_CSV_BYTES = 10 * 1024 * 1024

        /** Decoded page images are held in memory, so keep them sane. */
        const val MAX_IMAGE_BYTES = 60 * 1024 * 1024
        const val MAX_ARCHIVE_BYTES = 256L * 1024 * 1024

        /** Project-archive pages are streamed to disk, so this can be larger. */
        const val MAX_ARCHIVE_ENTRY_BYTES = 200L * 1024 * 1024

        /** Everything an archive puts in pages/, cleanup/, masks/ and history/. */
        const val MAX_STRUCTURE_BYTES = 512L * 1024 * 1024

        /** One gzipped history entry; ours are a few hundred kilobytes at most. */
        const val MAX_HISTORY_ENTRY_BYTES = 4L * 1024 * 1024

        /** The most steps an imported archive may carry, whatever its index says. */
        const val MAX_HISTORY_ENTRIES = 64
    }
}
