package lemon.mtl.model

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * The model catalogue: every detection, OCR and inpainting graph the app can
 * run, all downloaded from Hugging Face.
 *
 * A *model* is a group of files (Hayai is a prefill graph, a decode graph, a
 * tokenizer and a position table; the others are one graph). The user picks one
 * model per stage in Settings → Pipeline, and only that model is downloaded.
 * The manifest (`assets/models_remote.json`) names the repository and the exact
 * file, sizes and SHA-256; nothing is bundled in the APK any more.
 *
 * Files land in `Lemon MTL/Models/<model id>/` with their own names, so two
 * quantisations of the same family cannot overwrite each other and switching
 * models never deletes the one already downloaded.
 */
object ModelLibrary {

    data class FileEntry(val path: String, val bytes: Long, val sha256: String)

    data class ModelSpec(
        val id: String,
        val stage: String,
        val display: String,
        val repo: String,
        /** How the engine should read it: `rfdetr`, `hayai`, `lama` or `aot`. */
        val kind: String,
        val files: List<FileEntry>,
    ) {
        val bytes: Long get() = files.sumOf { it.bytes }
    }

    @Serializable
    private data class Manifest(
        val version: Int = 2,
        val base: String = "",
        val models: List<Row> = emptyList(),
    )

    @Serializable
    private data class Row(
        val id: String = "",
        val stage: String = "",
        val display: String = "",
        val repo: String = "",
        val kind: String = "",
        val files: List<FileRow> = emptyList(),
    )

    @Serializable
    private data class FileRow(
        val path: String = "",
        val bytes: Long = 0,
        val sha256: String = "",
    )

    private const val INDEX = "models_remote.json"

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var loaded = false

    @Volatile
    private var dir: File? = null

    private var base = ""
    private var models: List<ModelSpec> = emptyList()

    private val _revision = MutableStateFlow(0)

    /** Bumped when a file lands, so anything waiting on it can refresh. */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    /**
     * Reads the catalogue once and points the downloads at [modelsDir].
     * [baseOverride] exists for tests: a debug build can point the same code at
     * a local server with `-PmodelBaseUrl=http://10.0.2.2:8080/`.
     */
    fun init(context: Context, modelsDir: File, baseOverride: String = "") {
        dir = modelsDir
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val manifest = runCatching {
                        context.assets.open(INDEX).bufferedReader().use { it.readText() }
                    }.mapCatching { json.decodeFromString(Manifest.serializer(), it) }.getOrNull()
                    base = baseOverride.ifBlank { manifest?.base.orEmpty() }
                    models = manifest?.models.orEmpty().map { row ->
                        ModelSpec(
                            id = row.id,
                            stage = row.stage.lowercase(),
                            display = row.display,
                            repo = row.repo,
                            kind = row.kind,
                            files = row.files.map { FileEntry(it.path, it.bytes, it.sha256) },
                        )
                    }.filter { it.id.isNotBlank() && it.files.isNotEmpty() }
                    loaded = true
                }
            }
        } else if (baseOverride.isNotBlank() && base != baseOverride) {
            base = baseOverride
        }
        sweep()
    }

    fun all(): List<ModelSpec> = models

    fun forStage(stage: String): List<ModelSpec> = models.filter { it.stage == stage }

    fun spec(id: String): ModelSpec? = models.firstOrNull { it.id == id }

    /** The three selected models, in detection/OCR/inpainting order. */
    fun selected(detection: String, ocr: String, inpainting: String): List<ModelSpec> =
        listOfNotNull(spec(detection), spec(ocr), spec(inpainting))

    /** The selected model for one stage, or null when the saved id is unknown. */
    fun selectedFor(stage: String, detection: String, ocr: String, inpainting: String): ModelSpec? =
        when (stage) {
            "detection" -> spec(detection)
            "ocr" -> spec(ocr)
            "inpainting" -> spec(inpainting)
            else -> null
        }

    /** The downloaded file for one entry of [spec], or null when it is absent/incomplete. */
    fun file(spec: ModelSpec, entry: FileEntry): File? {
        val folder = dir ?: return null
        val target = File(folder, "${spec.id}/${entry.path.substringAfterLast('/')}")
        return target.takeIf { it.isFile && it.length() == entry.bytes }
    }

    /** Convenience for an engine: the only/looked-up file by its base name. */
    fun fileNamed(spec: ModelSpec, fragment: String): File? {
        val entry = spec.files.firstOrNull { it.path.contains(fragment, ignoreCase = true) } ?: return null
        return file(spec, entry)
    }

    fun missing(spec: ModelSpec): List<FileEntry> =
        spec.files.filter { file(spec, it) == null }

    fun hasAll(spec: ModelSpec): Boolean = missing(spec).isEmpty()

    fun missingModels(specs: List<ModelSpec>): List<ModelSpec> = specs.filterNot(::hasAll)

    fun missingBytes(specs: List<ModelSpec>): Long =
        specs.sumOf { spec -> missing(spec).sumOf { it.bytes } }

    /**
     * Downloads the missing files of [specs] in order, verifying size and hash,
     * reporting one overall fraction through [onProgress]. Blocking: call on an
     * IO thread. Returns false when the network, a hash or [isCancelled] stopped it.
     */
    fun ensureAll(
        specs: List<ModelSpec>,
        isCancelled: () -> Boolean = { false },
        onProgress: (String, Float) -> Unit = { _, _ -> },
    ): Boolean {
        val folder = dir ?: return false
        val wanted = specs.flatMap { spec -> missing(spec).map { spec to it } }
        if (wanted.isEmpty()) return true
        if (base.isBlank()) return false
        val total = wanted.sumOf { it.second.bytes }.coerceAtLeast(1)
        var done = 0L
        for ((spec, entry) in wanted) {
            if (isCancelled()) return false
            val modelFolder = File(folder, spec.id).apply { mkdirs() }
            val name = entry.path.substringAfterLast('/')
            val target = File(modelFolder, name)
            val part = File(modelFolder, "$name.part")
            var lastReport = -1L
            val ok = fetch(url(spec, entry), part) { written ->
                if (isCancelled()) return@fetch false
                val fraction = (done + written).toFloat() / total
                if ((fraction * 100).toLong() != lastReport) {
                    lastReport = (fraction * 100).toLong()
                    onProgress(spec.display, fraction.coerceIn(0f, 1f))
                }
                true
            }
            if (!ok) {
                part.delete()
                return false
            }
            if (part.length() != entry.bytes || !matchesSha256(part, entry.sha256)) {
                part.delete()
                return false
            }
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.delete()
                return false
            }
            done += entry.bytes
            onProgress(spec.display, (done.toFloat() / total).coerceIn(0f, 1f))
            _revision.update { it + 1 }
        }
        return true
    }

    /** The full Hugging Face URL for one catalogue file. */
    private fun url(spec: ModelSpec, entry: FileEntry): String =
        base.trimEnd('/') + "/" + spec.repo + "/resolve/main/" + encodePath(entry.path)

    private fun fetch(
        url: String,
        target: File,
        onChunk: (Long) -> Boolean,
    ): Boolean = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            // A 600 MB graph on a slow line is minutes, not seconds.
            readTimeout = 300_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "*/*")
        }
        try {
            if (connection.responseCode !in 200..299) return false
            var read = 0L
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        read += count
                        if (!onChunk(read)) return false
                    }
                }
            }
            target.length() > 0
        } finally {
            connection.disconnect()
        }
    }.getOrDefault(false)

    private fun matchesSha256(file: File, expected: String): Boolean = runCatching {
        // The short git blob ids for the small files are not SHA-256; only a
        // 64-hex value is a content hash this can check.
        if (expected.length != 64) return true
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }.equals(expected, ignoreCase = true)
    }.getOrDefault(false)

    /**
     * Copies models downloaded before the storage grant into the public folder.
     * Only files the catalogue still expects are moved; an old flat layout is
     * left alone. A file already in public storage is never overwritten.
     */
    fun migrateFrom(legacy: File) {
        val folder = dir ?: return
        if (legacy.absolutePath == folder.absolutePath) return
        legacy.listFiles()?.forEach { source ->
            if (!source.isDirectory) return@forEach
            val spec = spec(source.name) ?: return@forEach
            val target = File(folder, spec.id)
            spec.files.forEach { entry ->
                val name = entry.path.substringAfterLast('/')
                val from = File(source, name)
                val to = File(target, name)
                if (from.isFile && !to.exists()) {
                    target.mkdirs()
                    runCatching { from.copyTo(to, overwrite = false) }
                }
            }
        }
    }

    /**
     * Cleans up after earlier builds and abandoned downloads. Model folders are
     * kept (the user may switch back); a `.part` or a file no longer in the
     * catalogue is removed. The root of the models folder held the old TFLite
     * graphs; those are gone and are swept so the 700 MB they occupied returns.
     */
    private fun sweep() {
        val folder = dir ?: return
        val known = models.associateBy { it.id }
        folder.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                val spec = known[child.name] ?: return@forEach
                val expected = spec.files.map { it.path.substringAfterLast('/') }.toSet()
                child.listFiles()?.forEach { file ->
                    if (file.name.endsWith(".part") || file.name !in expected) file.delete()
                }
            } else if (child.name.endsWith(".part") ||
                child.name.endsWith(".tflite") ||
                child.name.endsWith(".onnx")
            ) {
                // The root is only for the old single-file layout; nothing this
                // version reads lives there.
                child.delete()
            }
        }
    }

    /** "74 MB" for a model card and the download dialog. */
    fun sizeLabel(bytes: Long): String = when {
        bytes <= 0 -> "0 MB"
        bytes < 1024 * 1024 -> "${(bytes + 1023) / 1024} KB"
        else -> "${Math.round(bytes / 1048576.0)} MB"
    }

    /** Spaces and CJK encoded per segment; a `+` would be a literal plus to HF. */
    private fun encodePath(path: String): String =
        path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
}
