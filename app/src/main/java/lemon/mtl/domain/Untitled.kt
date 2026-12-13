package lemon.mtl.domain

/**
 * The number an image import gets: `untitled N` only moves forward.
 *
 * Two sources meet: the stored counter (which survives a rename, a delete and a
 * reinstall through the settings mirror) and the names already on disk (which
 * survive a wiped install). The next number is past both, so a chapter can
 * never reuse a name that a project still has.
 */
object Untitled {

    private val pattern = Regex("^untitled (\\d+)$", RegexOption.IGNORE_CASE)

    fun highest(names: Collection<String>): Int = names
        .mapNotNull { name -> pattern.find(name.trim())?.groupValues?.get(1)?.toIntOrNull() }
        .maxOrNull() ?: 0

    fun next(stored: Int, names: Collection<String>): Int =
        maxOf(stored, highest(names)) + 1

    /**
     * The starting name for a new guidance profile when no project is open
     * (1.334): `untitled N` past both the stored counter and the profiles on
     * disk (1.335), the way a project import is named.
     */
    fun profileName(stored: Int, names: Collection<String>): String =
        "untitled ${next(stored, names)}"

    /** The `N` in `untitled N`, or null when the name is something else. */
    fun numberOf(name: String): Int? =
        pattern.find(name.trim())?.groupValues?.get(1)?.toIntOrNull()
}
