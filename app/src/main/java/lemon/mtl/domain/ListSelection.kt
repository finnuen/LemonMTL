package lemon.mtl.domain

/**
 * Shared selection helpers for the sorted checkbox lists (1.388): keeps the
 * tick set from acting on names that are no longer on screen, and reports how
 * many rows a typed range actually added.
 */
object ListSelection {

    /** Keeps only ticks whose id still exists in [ids]. */
    fun existing(ticks: Set<String>, ids: Collection<String>): Set<String> =
        ticks.filterTo(HashSet()) { it in ids }

    /**
     * Adds rows at 1-based [positions] from [ordered] to [current]. Returns the
     * new tick set and how many rows were not already ticked.
     */
    fun addRange(
        current: Set<String>,
        ordered: List<String>,
        positions: Set<Int>,
    ): Pair<Set<String>, Int> {
        val chosen = ordered.filterIndexed { index, _ -> index + 1 in positions }
        val added = chosen.count { it !in current }
        return (current + chosen).toSet() to added
    }
}
