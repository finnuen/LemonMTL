package lemon.mtl.data

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The update APK, fetched once into the app's cache.
 *
 * The release asset is about 106 MB, so the modal shows the share of bytes
 * received. GitHub redirects the download to its CDN; the length comes from the
 * response, and a transfer that ends short is an error rather than a file the
 * installer would reject.
 */
object UpdateDownloader {

    private const val TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    fun download(
        context: Context,
        url: String,
        onProgress: (Float) -> Unit = {},
    ): File {
        val folder = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(folder, "LemonMTL.apk")
        val part = File(folder, "LemonMTL.apk.part")
        part.delete()
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = true
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.setRequestProperty("User-Agent", "LemonMTL")
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("GitHub answered $code")
            val expected = connection.contentLengthLong
            connection.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        if (expected > 0) {
                            onProgress((copied.toFloat() / expected).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            val size = part.length()
            if (expected > 0 && size != expected) {
                throw IllegalStateException("The download stopped at $size of $expected bytes.")
            }
            target.delete()
            if (!part.renameTo(target)) throw IllegalStateException("Could not keep the downloaded file.")
            onProgress(1f)
            return target
        } finally {
            connection.disconnect()
        }
    }
}
