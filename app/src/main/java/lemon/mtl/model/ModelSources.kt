package lemon.mtl.model

import kotlinx.serialization.Serializable

/**
 * Resolves the download URLs for one model file: the primary source first, then
 * each fallback source in the order the manifest lists them.
 *
 * A source is a Hugging Face `repo` (with a `path` inside it when the local name
 * differs), a full `base` prefix for a mirror that is not Hugging Face (such as
 * ModelScope), or empty to use the manifest's shared base. Each candidate still
 * has to match the entry's size and SHA-256 before it is kept, so a fallback
 * list may only name byte-identical copies of the file.
 */
object ModelSources {

    @Serializable
    data class Source(
        val repo: String = "",
        val path: String = "",
        val base: String = "",
    )

    fun resolve(
        sharedBase: String,
        file: String,
        primary: Source,
        fallbacks: List<Source>,
    ): List<String> =
        (listOf(primary) + fallbacks)
            .mapNotNull { url(sharedBase, file, it) }
            .distinct()

    private fun url(sharedBase: String, file: String, source: Source): String? {
        val path = source.path.ifBlank { file }
        val encoded = encodeUrlPath(path)
        val raw = when {
            source.base.isNotBlank() -> source.base.trimEnd('/') + "/" + encoded
            source.repo.isNotBlank() ->
                "https://huggingface.co/" + source.repo.trim('/') + "/resolve/main/" + encoded
            sharedBase.isNotBlank() -> sharedBase.trimEnd('/') + "/" + encoded
            else -> return null
        }
        // `?download=true` is only for a `.json`: without it the resolve
        // endpoint answers 404 instead of the bytes. A binary is served straight
        // from the CDN, and the flag can itself 404 on a newly uploaded LFS file
        // (the Hayai mirror did), so it is not added there.
        return if (path.endsWith(".json", ignoreCase = true)) "$raw?download=true" else raw
    }
}
