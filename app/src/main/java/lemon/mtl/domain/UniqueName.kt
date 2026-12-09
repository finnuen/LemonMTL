package lemon.mtl.domain

/**
 * A name free for the taking, starting from [base] (1.229).
 *
 * A name another entry already holds gets ` (2)`, ` (3)` …; the suffix has to
 * fit inside [maxLength], or the caller would truncate it away and the
 * "unique" name would collide with the very one it is avoiding (a 60-character
 * profile name was the case that showed it). The comparison is
 * case-insensitive, like the folder names on the phone.
 */
fun uniqueName(base: String, taken: Collection<String>, maxLength: Int): String {
    val clean = base.take(maxLength)
    val lowered = taken.mapTo(HashSet()) { it.lowercase() }
    if (clean.lowercase() !in lowered) return clean
    var index = 2
    while (true) {
        val suffix = " ($index)"
        val stem = clean.take((maxLength - suffix.length).coerceAtLeast(1))
        val candidate = stem + suffix
        if (candidate.lowercase() !in lowered) return candidate
        index++
    }
}
