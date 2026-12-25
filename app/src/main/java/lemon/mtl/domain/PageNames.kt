package lemon.mtl.domain

/**
 * The names page image files carry (1.529, reshaped 1.531, `pg-` restored 1.536).
 *
 * A page is `<0000>-<page id>.<ext>` - `0003-pg-a1b2c3d4.png` for page id
 * `pg-a1b2c3d4` - so the order of a chapter is readable off the file names. That
 * matters when the scene is lost: without it a rebuild can only sort
 * `pg-a1b2c3d4`, `pg-9f8e7d6c` by name, which is random, and a recovered
 * chapter came back shuffled. With it the order is in the folder.
 *
 * The page **id** is unchanged by this: it is what cleanup overlays, masks and
 * history snapshots are named and keyed by, so renumbering renames the image
 * and leaves that id alone. The full id stays in the image name too (1.536),
 * matching the sidecar files that already carry it:
 *
 *     pg-a1b2c3d4.png             every build before 1.529
 *     pg-0003-pg-a1b2c3d4.png     1.529 only
 *     0003-a1b2c3d4.png           1.531-1.535
 *     0003-pg-a1b2c3d4.png        1.536 onward
 *
 * All four shapes are read, so nothing already written is orphaned; the next
 * save rewrites the name in the new shape.
 */
object PageNames {

    /** Digits in the order prefix: four, so a 9,999-page scan still sorts. */
    const val DIGITS = 4

    /** The prefix every page id starts with (`newId("pg")`). */
    const val PREFIX = "pg-"

    /**
     * The file name a page at 1-based [position] should have (1.536).
     *
     * `0003-pg-a1b2c3d4.png` for id `pg-a1b2c3d4`: the order in front, then the
     * full page id the cleanup overlay and mask files also carry.
     */
    fun pageImageName(position: Int, pageId: String, extension: String): String {
        val number = position.coerceAtLeast(1).toString().padStart(DIGITS, '0')
        val id = if (pageId.startsWith(PREFIX)) pageId else "$PREFIX$pageId"
        return "$number-$id.$extension"
    }

    /**
     * The page id inside a file name, for any shape; null when it is not a page
     * file.
     *
     * The body of an id is `UUID.take(8)` - 8 hex characters - and that is what
     * tells a page file from any other image: a pre-1.529 adopted folder keeps
     * its original names, and `123-cover.jpg` must not read as page 123 with id
     * `pg-cover`.
     */
    fun pageIdOf(fileName: String): String? {
        val stem = fileName.substringBeforeLast('.', fileName)
        // Numbered shapes: `0003-pg-a1b2c3d4` and `0003-a1b2c3d4`.
        parseNumbered(stem)?.let { return it.id }
        if (!stem.startsWith(PREFIX)) return null
        val rest = stem.removePrefix(PREFIX)
        // 1.529 shape: `pg-0003-pg-a1b2c3d4`.
        parseLegacyNumbered(rest)?.let { return it.id }
        // Legacy shape: `pg-a1b2c3d4`, the whole stem is the id.
        return "pg-$rest".takeIf { isHexBody(rest) }
    }

    /** The 1-based position a file name claims, or null when it carries none. */
    fun positionOf(fileName: String): Int? {
        val stem = fileName.substringBeforeLast('.', fileName)
        parseNumbered(stem)?.let { return it.position }
        if (!stem.startsWith(PREFIX)) return null
        return parseLegacyNumbered(stem.removePrefix(PREFIX))?.position
    }

    /**
     * True when [fileName] is the image of page [pageId], in any shape.
     *
     * This is how a page file is found when the scene's `imageFile` is stale:
     * an undo snapshot recorded before a renumber still names the old file, and
     * a project written by an older build has no number at all.
     */
    fun matchesPage(fileName: String, pageId: String): Boolean = pageIdOf(fileName) == pageId

    private data class Numbered(val position: Int, val id: String)

    /** `<digits>-<full id>` or `<digits>-<8 hex>` -> its position and the full page id. */
    private fun parseNumbered(stem: String): Numbered? {
        val (digits, after) = splitNumber(stem) ?: return null
        // 1.536 shape: `0003-pg-a1b2c3d4`, the whole page id follows the number.
        if (after.startsWith(PREFIX)) {
            val body = after.removePrefix(PREFIX)
            if (!isHexBody(body)) return null
            return Numbered(digits, "pg-$body")
        }
        // 1.531-1.535 shape: `0003-a1b2c3d4`, the id's own `pg-` dropped.
        if (!isHexBody(after)) return null
        return Numbered(digits, "pg-$after")
    }

    /** `0003-pg-a1b2c3d4` -> the 1.529 shape's position and id. */
    private fun parseLegacyNumbered(rest: String): Numbered? {
        val (digits, after) = splitNumber(rest) ?: return null
        if (!after.startsWith(PREFIX)) return null
        val body = after.removePrefix(PREFIX)
        if (!isHexBody(body)) return null
        return Numbered(digits, "pg-$body")
    }

    /** Splits `<digits>-<rest>` into the positive integer and what follows. */
    private fun splitNumber(stem: String): Pair<Int, String>? {
        val digits = stem.takeWhile { it.isDigit() }
        if (digits.isEmpty() || stem.getOrNull(digits.length) != '-') return null
        val position = digits.toIntOrNull()?.takeIf { it > 0 } ?: return null
        return position to stem.substring(digits.length + 1)
    }

    /** A `newId("pg")` body: `UUID.take(8)`. */
    private fun isHexBody(body: String): Boolean =
        body.length == HEX_LENGTH && body.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }

    private const val HEX_LENGTH = 8
}
