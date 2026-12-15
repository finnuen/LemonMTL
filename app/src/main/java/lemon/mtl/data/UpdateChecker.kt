package lemon.mtl.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

sealed interface UpdateResult {
    data class Available(
        val latest: String,
        /** The release page, for the browser. */
        val downloadUrl: String,
        /** The release body in Markdown; empty when the API could not be read. */
        val notes: String = "",
        /** The APK asset; the latest-download URL when the API names no asset. */
        val assetUrl: String = "",
        /** The asset's size in bytes, 0 when the API could not be read. */
        val assetSize: Long = 0,
    ) : UpdateResult

    /** No tagged release, or the running build is the newest. */
    data object Current : UpdateResult

    data object Failed : UpdateResult
}

data class UpdateState(
    val checking: Boolean = false,
    val available: UpdateResult.Available? = null,
    /** Only set by a check the user asked for: "Up to date." / "Could not check for updates." */
    val status: String? = null,
    /** 0..1 while the update APK downloads, null otherwise. */
    val downloadProgress: Float? = null,
    /** The APK for [available] is already on disk, complete. */
    val downloaded: Boolean = false,
    /** A download failure or the install-permission line, under the buttons. */
    val notice: String? = null,
)

/**
 * GitHub's newest release, read without an API token.
 *
 * `releases/latest` answers with a redirect to the release tag; with redirects
 * disabled the tag is the last segment of `Location`. That endpoint already
 * skips drafts and prereleases, and the HTML route has no API rate limit.
 * A repository with no releases redirects to `/releases` instead, which counts
 * as "nothing newer".
 *
 * The notes and the APK URL are a second request to the release API, made only
 * when a newer tag exists. The check sends nothing about the device: two GETs
 * of public URLs, one of them only on a version that has an update.
 */
object UpdateChecker {

    const val REPO = "finnuen/LemonMTL"
    const val DOWNLOAD_URL = "https://github.com/$REPO/releases/latest"
    const val APK_URL = "https://github.com/$REPO/releases/latest/download/LemonMTL.apk"

    private const val API_URL = "https://api.github.com/repos/$REPO/releases/latest"
    private const val LIST_URL = "https://api.github.com/repos/$REPO/releases?per_page=100"
    /** How many missed releases the update window lists; the page has the rest. */
    private const val NOTES_LIMIT = 10
    private const val APK_ASSET = "LemonMTL.apk"
    private const val TIMEOUT_MS = 5_000
    private const val API_TIMEOUT_MS = 10_000
    private val VERSION = Regex("^v?\\d+(\\.\\d+)*$")
    private val json = Json { ignoreUnknownKeys = true }

    fun check(current: String): UpdateResult {
        val tag = try {
            latestTag()
        } catch (error: Exception) {
            return UpdateResult.Failed
        } ?: return UpdateResult.Current
        return if (isNewer(tag, current)) {
            release(tag.removePrefix("v"), current)
        } else {
            UpdateResult.Current
        }
    }

    /**
     * The newest release, with the notes of every release the running build
     * missed.
     *
     * The list is read in one request so a user who skipped 1.162-1.164 still
     * sees what changed there; each release keeps its own bullets. When the
     * list cannot be read, the single latest release is the fallback, and a
     * failure of both is not a failed check: the tag already proved an update
     * exists, so the modal shows the release page with no notes.
     */
    private fun release(tag: String, current: String): UpdateResult.Available =
        runCatching { releaseList(current, tag) }.getOrNull() ?: releaseLatest(tag)

    private fun releaseList(current: String, tag: String): UpdateResult.Available {
        val connection = URL(LIST_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = API_TIMEOUT_MS
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "LemonMTL")
        return try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("release API answered $code")
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            parseReleases(body, current, tag)
        } finally {
            connection.disconnect()
        }
    }

    private fun releaseLatest(tag: String): UpdateResult.Available {
        val connection = URL(API_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = API_TIMEOUT_MS
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "LemonMTL")
        return try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("release API answered $code")
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            parseRelease(body, tag)
        } catch (error: Exception) {
            UpdateResult.Available(tag, DOWNLOAD_URL, notes = "", assetUrl = APK_URL)
        } finally {
            connection.disconnect()
        }
    }

    /** The API reply, separated from the network so a JVM test can read it. */
    fun parseRelease(body: String, tag: String): UpdateResult.Available {
        val release = json.decodeFromString<ReleaseJson>(body)
        val asset = release.assets.firstOrNull { it.name == APK_ASSET }
        return UpdateResult.Available(
            latest = release.tagName.removePrefix("v").ifBlank { tag },
            downloadUrl = release.htmlUrl.ifBlank { DOWNLOAD_URL },
            notes = release.body,
            assetUrl = asset?.browserDownloadUrl?.ifBlank { APK_URL } ?: APK_URL,
            assetSize = asset?.size ?: 0,
        )
    }

    /**
     * The release list: every published release newer than [current], newest
     * first, joined for the update window.
     *
     * Each release keeps its own bullets under a bold version line, because the
     * window renders only bullets (`MarkdownText(bulletsOnly = true)`) - a
     * heading or a horizontal rule would not show. A single missed release
     * omits the line, so one update looks exactly as it did before.
     */
    fun parseReleases(body: String, current: String, tag: String, limit: Int = NOTES_LIMIT): UpdateResult.Available {
        val releases = json.decodeFromString<List<ReleaseJson>>(body)
        val newer = releases
            .filter { !it.draft && !it.prerelease }
            .mapNotNull { release ->
                val version = release.tagName.removePrefix("v")
                if (!VERSION.matches(version)) null else version to release
            }
            .filter { (version, _) -> isNewer(version, current) }
            .sortedWith(Comparator { a, b ->
                when {
                    isNewer(a.first, b.first) -> -1
                    isNewer(b.first, a.first) -> 1
                    else -> 0
                }
            })
        if (newer.isEmpty()) throw IllegalStateException("the release list has nothing newer")
        val latest = tag.takeIf { candidate -> newer.any { it.first == candidate } } ?: newer.first().first
        val top = (newer.firstOrNull { it.first == latest } ?: newer.first()).second
        val asset = top.assets.firstOrNull { it.name == APK_ASSET }
        val shown = newer.take(limit)
        val notes = buildString {
            shown.forEachIndexed { index, (version, release) ->
                if (shown.size > 1) append("- **$version**\n\n")
                append(release.body.trim())
                if (index != shown.lastIndex) append("\n\n")
            }
            if (newer.size > shown.size) {
                append("\n\n- **${newer.size - shown.size} older releases**\n")
                append("  Open the release page to read them.")
            }
        }
        return UpdateResult.Available(
            latest = latest,
            downloadUrl = top.htmlUrl.ifBlank { DOWNLOAD_URL },
            notes = notes,
            assetUrl = asset?.browserDownloadUrl?.ifBlank { APK_URL } ?: APK_URL,
            assetSize = asset?.size ?: 0,
        )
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

@Serializable
private data class ReleaseJson(
    @SerialName("tag_name") val tagName: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<AssetJson> = emptyList(),
    val draft: Boolean = false,
    val prerelease: Boolean = false,
)

@Serializable
private data class AssetJson(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0,
)
