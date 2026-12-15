package lemon.mtl.model

import android.content.Context
import android.graphics.BitmapFactory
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
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * The font library: the faces koharu desktop itself downloads, mirrored from
 * `mayocream/fonts` to `huggingface.co/datasets/finnuen/lemon-mtl-fonts`.
 *
 * Nothing is bundled but the index (`assets/font_catalog.json`, names and sizes
 * only — 1,019 faces, 100 KB). A face is fetched the first time it is used and
 * kept in `Lemon MTL/Fonts/`, so a project keeps working offline once its fonts
 * have arrived. The picker draws a face from the dataset's own `.webp` preview,
 * rendered in that face, so browsing the library costs a few kilobytes rather
 * than the 2.8 GB the whole set weighs.
 *
 * The eighteen faces this app used to ship keep the ids projects already store
 * (`CCWildWords`, `Adobe Heiti Std`, …); [Fonts.REMOTE] names their file, and
 * every other face is `hf:<file name>`.
 */
object FontLibrary {

    /** Library ids are `hf:<file name>`; the old bundled ids have their own. */
    const val PREFIX = "hf:"

    private const val INDEX = "font_catalog.json"
    /** Primary mirror, then the upstream collection if the mirror fails (1.389). */
    private val BASES = listOf(
        "https://huggingface.co/datasets/finnuen/lemon-mtl-fonts/resolve/main/",
        "https://huggingface.co/datasets/mayocream/fonts/resolve/main/",
    )

    /** One face: the file in the dataset, its name, and what it covers. */
    data class Entry(
        val id: String,
        val file: String,
        val name: String,
        val family: String,
        val bytes: Long,
        val sha256: String,
        val cjk: Boolean,
    )

    @Serializable
    private data class Catalog(val fonts: List<Row> = emptyList())

    @Serializable
    private data class Row(
        val file: String = "",
        val name: String = "",
        val family: String = "",
        val bytes: Long = 0,
        val sha: String = "",
        val cjk: Boolean = false,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val _revision = MutableStateFlow(0)

    /** Bumped when a face lands on disk, so what was drawn without it redraws. */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    @Volatile
    private var loaded = false

    @Volatile
    private var fontsDir: File? = null

    private var entries: List<Entry> = emptyList()
    private var byId: Map<String, Entry> = emptyMap()
    private var byFile: Map<String, Entry> = emptyMap()
    private val previewing = Collections.synchronizedSet(HashSet<String>())
    /** One monitor per face, so two callers wait on one download. */
    private val locks = ConcurrentHashMap<String, Any>()

    /** Files whose bytes were checked in this process, by id and length/mtime. */
    private val verified = ConcurrentHashMap<String, Pair<Long, Long>>()

    /** Reads the index once; re-pointing the folder (a storage grant) is fine. */
    fun init(context: Context, dir: File) {
        fontsDir = dir
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val catalog = runCatching {
                context.assets.open(INDEX).bufferedReader().use { it.readText() }
            }.mapCatching { json.decodeFromString(Catalog.serializer(), it) }.getOrNull()
            val list = ArrayList<Entry>(catalog?.fonts?.size ?: 0)
            if (catalog != null) {
                for (row in catalog.fonts) {
                    if (row.file.isBlank()) continue
                    list += Entry(
                        id = Fonts.REMOTE.entries.firstOrNull { it.value == row.file }?.key
                            ?: (PREFIX + row.file),
                        file = row.file,
                        name = row.name.ifBlank { row.file.substringBeforeLast('.') },
                        family = row.family,
                        bytes = row.bytes,
                        sha256 = row.sha,
                        cjk = row.cjk,
                    )
                }
            }
            entries = list
            byId = list.associateBy { it.id }
            byFile = list.associateBy { it.file }
            loaded = true
        }
    }

    fun all(): List<Entry> = entries

    fun get(id: String): Entry? = byId[id]

    fun isLibrary(id: String): Boolean = byId.containsKey(id)

    fun label(id: String): String? = byId[id]?.name

    fun totalBytes(): Long = entries.sumOf { it.bytes }

    /**
     * Names matching [query], favourites already pulled to the front by the
     * caller. A blank query is the library in its own order.
     */
    fun search(query: String, limit: Int = 60): List<Entry> {
        val text = query.trim()
        if (text.isEmpty()) return entries.take(limit)
        val lower = text.lowercase()
        val out = ArrayList<Entry>(limit)
        for (entry in entries) {
            if (entry.name.lowercase().contains(lower) ||
                entry.family.lowercase().contains(lower) ||
                entry.file.lowercase().contains(lower)
            ) {
                out += entry
                if (out.size >= limit) break
            }
        }
        return out
    }

    /** The downloaded file for [id], or null when it has not arrived yet. */
    fun fileFor(id: String): File? {
        val entry = byId[id] ?: return null
        val dir = fontsDir ?: return null
        val file = File(dir, fileName(entry))
        return file.takeIf { it.isFile }
    }

    /** True when [id] is on disk and its length/hash was checked this process. */
    fun isVerified(id: String): Boolean {
        val entry = byId[id] ?: return false
        val dir = fontsDir ?: return false
        val file = File(dir, fileName(entry))
        if (!file.isFile) return false
        if (entry.bytes > 0 && file.length() != entry.bytes) return false
        return verified[id] == (file.length() to file.lastModified())
    }

    /**
     * Downloads [id] if it is missing or short. Blocking: call on an IO thread.
     * Two callers asking for the same face wait on one download rather than
     * racing, and the bytes must match the hash in the index before they are
     * kept — a truncated or garbled file would otherwise be cached as the face
     * and fail to load silently.
     *
     * Returns the file, or null when the network, the dataset or the hash
     * failed. [onDownloadStart] runs once when a cached copy is missing or
     * corrupt and a network fetch is about to begin, so callers can show a
     * download entry only when bytes are actually fetched.
     */
    fun ensure(
        context: Context,
        id: String,
        onProgress: (Float) -> Unit = {},
        onDownloadStart: (() -> Unit)? = null,
    ): File? {
        val entry = byId[id] ?: return null
        val dir = fontsDir ?: return null
        val target = File(dir, fileName(entry))
        val lock = locks.getOrPut(id) { Any() }
        synchronized(lock) {
            // The other caller may have finished while this one waited. A
            // cached face is checked against the index's length and hash too,
            // so a same-size corrupt file is replaced rather than kept.
            if (target.isFile) {
                val intact = (entry.bytes <= 0 || target.length() == entry.bytes) &&
                    (entry.sha256.isBlank() || matchesSha256(target, entry.sha256))
                if (intact) {
                    verified[id] = target.length() to target.lastModified()
                    return target
                }
                // A corrupt cached file must not stay usable while a new copy
                // is fetched; remove it before the download starts.
                target.delete()
            }
            onDownloadStart?.invoke()
            dir.mkdirs()
            val part = File(dir, fileName(entry) + ".part")
            // A truncated or garbled face is validated per mirror, so a bad
            // response from the primary mirror falls back to the upstream copy
            // instead of failing outright (1.400).
            val valid = { file: File ->
                (entry.bytes <= 0 || file.length() == entry.bytes) &&
                    (entry.sha256.isBlank() || matchesSha256(file, entry.sha256))
            }
            if (!fetch(entry.file, part, onProgress = onProgress, validate = valid)) {
                part.delete()
                return null
            }
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.delete()
                return null
            }
            verified[id] = target.length() to target.lastModified()
            _revision.update { it + 1 }
            return target
        }
    }

    /** Compares a file with the index's SHA-256, streaming so a big face is fine. */
    private fun matchesSha256(file: File, expected: String): Boolean = runCatching {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }.equals(expected, ignoreCase = true)
    }.getOrDefault(false)

    /**
     * Deletes a downloaded face, freeing the space. The next use fetches it
     * again; layers that still store it draw in the system face until then.
     */
    fun remove(id: String): Boolean {
        val entry = byId[id] ?: return false
        val dir = fontsDir ?: return true
        val file = File(dir, fileName(entry))
        val gone = !file.exists() || file.delete()
        if (gone) {
            verified.remove(id)
            _revision.update { it + 1 }
        }
        return gone
    }

    /** "92 KB", "12 MB" — the size line the download activity shows. */
    fun sizeLabel(bytes: Long): String = when {
        bytes <= 0 -> "unknown size"
        bytes < 1024 * 1024 -> "${(bytes + 1023) / 1024} KB"
        else -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)
    }

    /**
     * The dataset's preview for [id], cached under `cacheDir`. The image is the
     * face's own name drawn in that face, which is how the picker shows a font
     * it has not downloaded.
     */
    fun preview(context: Context, id: String): File? {        val entry = byId[id] ?: return null
        val dir = File(context.cacheDir, "font-previews").apply { mkdirs() }
        val target = File(dir, entry.file + ".webp")
        if (target.isFile && target.length() > 0) return target
        if (!previewing.add(id)) return null
        try {
            if (!fetch(entry.file + ".webp", target, "previews/", validate = ::validPreview)) return null
            return target
        } finally {
            previewing.remove(id)
        }
    }

    private fun fetch(
        path: String,
        target: File,
        prefix: String = "",
        onProgress: (Float) -> Unit = {},
        validate: (File) -> Boolean = { it.length() > 0 },
    ): Boolean {
        val encoded = encodePath(path)
        val count = BASES.size
        for ((index, base) in BASES.withIndex()) {
            target.delete()
            val start = index.toFloat() / count
            val scale = 1f / count
            val report = { fraction: Float ->
                onProgress((start + fraction.coerceIn(0f, 1f) * scale).coerceIn(0f, 1f))
            }
            if (fetchFrom(base + prefix + encoded, target, report) && validate(target)) {
                onProgress(1f)
                return true
            }
            target.delete()
        }
        return false
    }

    /** A preview must decode as an image; an HTML error body is not kept. */
    private fun validPreview(file: File): Boolean = runCatching {
        if (!file.isFile || file.length() <= 0L) return@runCatching false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        bounds.outWidth > 0 && bounds.outHeight > 0
    }.getOrDefault(false)

    private fun fetchFrom(
        url: String,
        target: File,
        onProgress: (Float) -> Unit,
    ): Boolean = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 120_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "*/*")
        }
        try {
            if (connection.responseCode !in 200..299) return false
            val total = connection.contentLengthLong
            var read = 0L
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        read += count
                        if (total > 0) onProgress((read.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            // A CDN can end a transfer early without an error; do not keep it.
            if (total > 0 && read != total) return false
            target.length() > 0
        } finally {
            connection.disconnect()
        }
    }.getOrDefault(false)

    /** Spaces become `%20`, not `+`, which HF answers with a 404. */
    private fun encodePath(path: String): String =
        path.split('/').joinToString("/") { part ->
            URLEncoder.encode(part, "UTF-8").replace("+", "%20")
        }

    private fun fileName(entry: Entry): String = "hf-" + entry.file
}
