package lemon.mtl.model

import java.net.URLEncoder

/**
 * One URL path with each segment encoded.
 *
 * Spaces become `%20`, not `+`: Hugging Face reads a `+` as a literal plus and
 * answers 404. The model index and the font library both build URLs from
 * manifest names, so the rule lives here once instead of in a private copy in
 * each of them.
 */
internal fun encodeUrlPath(path: String): String =
    path.split('/').joinToString("/") { part ->
        URLEncoder.encode(part, "UTF-8").replace("+", "%20")
    }
