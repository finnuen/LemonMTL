package lemon.mtl.domain

/**
 * The profile whose name starts a project's name, for the automatic secondary
 * instructions profile setting.
 *
 * The match is case-insensitive and must end at a word boundary: profile
 * `sekai` matches `sekai 44 english` but not `sekai44`. When several profiles
 * match, the longest one wins, so `sekai 44` beats `sekai`. The primary profile
 * is never chosen again as the secondary.
 */
fun matchingSecondaryProfile(
    projectName: String,
    profiles: List<String>,
    primary: String = "",
): String? {
    val name = projectName.trim()
    if (name.isEmpty()) return null
    val lowerName = name.lowercase()
    return profiles
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.equals(primary.trim(), ignoreCase = true) }
        .filter { profile ->
            val lower = profile.lowercase()
            lowerName.startsWith(lower) &&
                (lowerName.length == lower.length || !lowerName[lower.length].isLetterOrDigit())
        }
        .sortedWith(
            compareByDescending<String> { it.length }
                .thenBy { it.lowercase() },
        )
        .firstOrNull()
}
