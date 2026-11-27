package lemon.mtl.data

import java.net.HttpURLConnection
import java.net.URL

sealed interface UpdateResult {
    data class Available(val latest: String, val downloadUrl: String) : UpdateResult

    /** No tagged release, or the running build is the newest. */
    data object Current : UpdateResult

    data object Failed : UpdateResult
}

data class UpdateState(
    val checking: Boolean = false,
    val available: UpdateResult.Available? = null,
    /** Only set by a check the user asked for: "Up to date." / "Could not check." */
    val status: String? = null,
)

/**
 * GitHub's newest release, read without a JSON parser or an API token.
 *
 * `releases/latest` answers with a redirect to the release tag; with redirects
 * disabled the tag is the last segment of `Location`. That endpoint already
 * skips drafts and prereleases, and the HTML route has no API rate limit. A
 * repository with no releases redirects to `/releases` instead, which counts
 * as "nothing newer".
 *
 * The check sends nothing about the device: just one GET of a public URL.
 */
object UpdateChecker {

    const val REPO = "finnuen/LemonMTL"
    const val DOWNLOAD_URL = "https://github.com/$REPO/releases/latest"

    private const val TIMEOUT_MS = 5_000
    private val VERSION = Regex("^v?\\d+(\\.\\d+)*$")

    fun check(current: String): UpdateResult {
        val tag = try {
            latestTag()
        } catch (error: Exception) {
            return UpdateResult.Failed
        } ?: return UpdateResult.Current
        return if (isNewer(tag, current)) {
            UpdateResult.Available(tag.removePrefix("v"), DOWNLOAD_URL)
        } else {
            UpdateResult.Current
        }
    }

    private fun latestTag(): String? {
        val connection = URL(DOWNLOAD_URL).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.requestMethod = "GET"
        return try {
            val code = connection.responseCode
            val location = connection.getHeaderField("Location").orEmpty()
            if (code !in 300..399 || location.isBlank()) {
                throw IllegalStateException("release redirect missing")
            }
            val target = location.trimEnd('/')
            // No tagged release yet: /releases, not /releases/tag/x.y.
            if (target.endsWith("/releases")) return null
            if (!target.contains("/releases/tag/")) {
                // A private repo or a login wall is not "up to date".
                throw IllegalStateException("unexpected release redirect")
            }
            target.substringAfterLast('/').takeIf { VERSION.matches(it) }
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Numeric compare, so 1.10 is newer than 1.9 and a leading `v` is ignored.
     * A missing part counts as zero: 1.0.1 is newer than 1.0.
     */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = parts(candidate)
        val b = parts(current)
        for (index in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrElse(index) { 0 }
            val right = b.getOrElse(index) { 0 }
            if (left != right) return left > right
        }
        return false
    }

    private fun parts(version: String): List<Int> =
        version.trim().removePrefix("v").substringBefore('-').split('.')
            .map { it.toIntOrNull() ?: 0 }
}
