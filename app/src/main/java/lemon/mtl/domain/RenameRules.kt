package lemon.mtl.domain

/** One row the advanced renamer can change: a group (by name) or a project (by id). */
data class RenameTarget(val name: String, val projectId: String? = null)

/**
 * The advanced renamer's rules (1.513), applied in a fixed order: the base
 * (kept or cleared), find & replace, removed words, prefix and suffix,
 * numbering, then an exact CSV override that wins over all of them.
 *
 * It is pure, so the whole rule stack is JVM-tested and the window can show the
 * exact result before anything is renamed.
 */
data class RenameRules(
    val keepOriginal: Boolean = true,
    val find: String = "",
    val replace: String = "",
    val caseSensitive: Boolean = true,
    /** Words removed wherever they appear; spaces, commas or semicolons separate them. */
    val removeWords: String = "",
    val prefix: String = "",
    val suffix: String = "",
    val numbering: Boolean = false,
    val numberStart: Int = 1,
    val numberStep: Int = 1,
    val numberPadding: Int = 3,
    val numberBefore: Boolean = false,
    /** Exact old name -> new name, from an imported CSV; a blank means "skip". */
    val overrides: Map<String, String> = emptyMap(),
) {
    /** The new name for the [index]th target, or null when it would be blank. */
    fun apply(index: Int, target: RenameTarget): String? {
        overrides[target.name]?.let { return it.trim().ifBlank { null } }
        var name = if (keepOriginal) target.name else ""
        if (find.isNotEmpty()) {
            name = if (caseSensitive) {
                name.replace(find, replace)
            } else {
                name.replace(find, replace, ignoreCase = true)
            }
        }
        for (word in removeWords.split(' ', ',', ';').filter { it.isNotBlank() }) {
            name = name.replace(word, "", ignoreCase = true)
        }
        name = prefix + name.trim() + suffix
        if (numbering) {
            val number = (numberStart + index * numberStep)
                .toString()
                .padStart(numberPadding.coerceIn(1, 8), '0')
            name = if (numberBefore) "$number $name" else "$name $number"
        }
        return name.trim().ifBlank { null }
    }

    /** Every target with its new name, or null where it would vanish. */
    fun plan(targets: List<RenameTarget>): List<Pair<RenameTarget, String?>> =
        targets.mapIndexed { index, target -> target to apply(index, target) }
}
