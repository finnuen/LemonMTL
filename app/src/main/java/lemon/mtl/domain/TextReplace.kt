package lemon.mtl.domain

/**
 * One literal find-and-replace over a string, with the number of matches
 * replaced. The search is plain text, not a regular expression, so `$` and
 * `\` in a name or a translation are taken literally.
 */
fun replaceOccurrences(
    text: String,
    find: String,
    replace: String,
    ignoreCase: Boolean,
): ReplaceResult {
    if (find.isEmpty() || text.isEmpty()) return ReplaceResult(text, 0)
    val out = StringBuilder(text.length)
    var start = 0
    var count = 0
    while (true) {
        val at = text.indexOf(find, start, ignoreCase)
        if (at < 0) break
        out.append(text, start, at)
        out.append(replace)
        start = at + find.length
        count++
    }
    if (count == 0) return ReplaceResult(text, 0)
    out.append(text, start, text.length)
    return ReplaceResult(out.toString(), count)
}

data class ReplaceResult(val text: String, val count: Int)