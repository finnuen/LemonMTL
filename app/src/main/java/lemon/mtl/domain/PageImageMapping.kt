package lemon.mtl.domain

/**
 * Maps picked replacement images to target pages (1.547).
 *
 * The picked files arrive already sorted by natural file name. A complete
 * page-id match wins first, then a complete unique page-label match, and
 * otherwise the images are assigned to the target pages in order. Count
 * mismatches are refused before any page is touched.
 */
object PageImageMapping {

    enum class Mode { PAGE_ID, LABEL, ORDER }

    data class Target(val id: String, val label: String, val position: Int)

    /** [order] has one entry per target: the index into the sorted picked names. */
    data class Mapping(val mode: Mode, val order: List<Int>)

    sealed class Result {
        data class Ready(val mapping: Mapping) : Result()
        data class Mismatch(val message: String) : Result()
    }

    fun plan(targets: List<Target>, sortedNames: List<String>): Result {
        if (targets.isEmpty()) return Result.Mismatch("There are no pages to replace.")
        if (sortedNames.isEmpty()) return Result.Mismatch("Pick at least one image.")
        if (sortedNames.size != targets.size) {
            return Result.Mismatch(
                "Pick one image for each of the ${targets.size} page(s); ${sortedNames.size} were picked.",
            )
        }

        val byId = sortedNames.indices.groupBy { PageNames.pageIdOf(sortedNames[it]) }
        if (byId.keys.none { it == null } && byId.size == targets.size &&
            targets.all { it.id in byId.keys }
        ) {
            return Result.Ready(
                Mapping(Mode.PAGE_ID, targets.map { target -> byId.getValue(target.id).single() }),
            )
        }

        val targetLabels = targets.map { it.label.trim().lowercase() }
        val fileStems = sortedNames.map { it.substringBeforeLast('.').trim().lowercase() }
        val targetByLabel = targetLabels.withIndex().associate { it.value to it.index }
        val fileByStem = fileStems.withIndex().associate { it.value to it.index }
        if (targetByLabel.size == targets.size && fileByStem.size == sortedNames.size &&
            targetLabels.all { it in fileByStem } && fileStems.all { it in targetByLabel }
        ) {
            return Result.Ready(
                Mapping(Mode.LABEL, targets.map { target -> fileByStem.getValue(target.label.trim().lowercase()) }),
            )
        }

        return Result.Ready(Mapping(Mode.ORDER, sortedNames.indices.toList()))
    }
}
