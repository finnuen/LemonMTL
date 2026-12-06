package lemon.mtl.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * The update APK, downloaded into the app's own tree with resume.
 *
 * The file is named after the version (`LemonMTL_1.160.apk`) so a finished
 * download is recognised without asking GitHub again, and a newer release does
 * not overwrite the one the user already has. A transfer writes
 * `<name>.part` and only renames it when the byte count matches; a cancelled or
 * killed download leaves the part behind, and the next attempt asks for the
 * missing bytes with `Range` instead of starting over.
 *
 * GitHub redirects to its CDN; the size comes from the release API when it was
 * readable, otherwise from the response. A transfer that ends short is an error
 * rather than a file the installer would reject.
 */
object UpdateDownloader {

    private const val TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    fun fileFor(dir: File, version: String): File = File(dir, "LemonMTL_$version.apk")

    /** The finished APK for [version], when one is on disk at [expected] bytes. */
    fun complete(dir: File, version: String, expected: Long): File? {
        val file = fileFor(dir, version)
        if (!file.isFile) return null
        if (expected > 0 && file.length() != expected) return null
        return file
    }

    /**
     * Downloads [version] into [dir], resuming from a part left by an earlier
     * attempt. [onProgress] is the share of the whole APK, resumed bytes
     * included.
     */
    suspend fun download(
        dir: File,
        version: String,
        url: String,
        expected: Long = 0,
        onProgress: (Float) -> Unit = {},
    ): File {
        dir.mkdirs()
        val target = fileFor(dir, version)
        val part = File(dir, target.name + ".part")
        // A run killed between the last byte and the rename left a full part.
        if (expected > 0 && part.length() == expected) {
            moveIntoPlace(part, target)
            prune(dir, target)
            onProgress(1f)
            return target
        }
        var range = if (part.isFile) part.length() else 0L
        var restarted = false
        while (true) {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = true
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("User-Agent", "LemonMTL")
            try {
                if (range > 0) connection.setRequestProperty("Range", "bytes=$range-")
                val code = connection.responseCode
                // 416: the range is past the end of the file the URL serves.
                if (code == 416 && !restarted) {
                    // The part is longer than the file the URL serves (a rebuilt
                    // asset under the same tag): fetch the whole thing once.
                    part.delete()
                    range = 0
                    restarted = true
                    continue
                }
                if (code !in 200..299) throw IllegalStateException("GitHub answered $code")
                val append = code == HttpURLConnection.HTTP_PARTIAL && range > 0
                val start = if (append) range else 0L
                if (!append) part.delete()
                val length = connection.contentLengthLong
                val total = when {
                    expected > 0 -> expected
                    length > 0 -> start + length
                    else -> 0L
                }
                var copied = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(part, append).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            // A cancelled job leaves the part; the next attempt
                            // resumes at this byte instead of starting over.
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            if (total > 0) {
                                onProgress(((start + copied).toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
                val size = part.length()
                if (total > 0 && size != total) {
                    throw IllegalStateException("The download stopped at $size of $total bytes.")
                }
                moveIntoPlace(part, target)
                prune(dir, target)
                onProgress(1f)
                return target
            } finally {
                connection.disconnect()
            }
        }
    }

    /** Keeps only the APK for the version just downloaded. */
    private fun prune(dir: File, keep: File) {
        dir.listFiles()?.forEach { file ->
            val name = file.name
            if (file == keep) return@forEach
            val oldApk = name.startsWith("LemonMTL_") && name.endsWith(".apk")
            val oldPart = name.startsWith("LemonMTL_") && name.endsWith(".apk.part")
            if (oldApk || oldPart) file.delete()
        }
    }
}
