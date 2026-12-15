package lemon.mtl.model

import lemon.mtl.domain.NaturalOrder

/**
 * How the custom-font list is ordered (1.373, `Newly added` 1.414): the old
 * favourites-first order is kept as a choice, the two name directions are
 * explicit, and the newest import comes first.
 */
enum class FontSort(val label: String) {
    FAVOURITES("Favourites first"),
    NAME_ASC("A \u2192 Z"),
    NAME_DESC("Z \u2192 A"),
    NEWLY_ADDED("Newly added"),
    ;

    fun sorted(fonts: List<LocalFont>, favourites: Set<String>): List<LocalFont> = when (this) {
        FAVOURITES -> fonts.sortedWith(
            compareBy({ if (it.id in favourites) 0 else 1 }, { NaturalOrder.key(it.label) }),
        )
        NAME_ASC -> fonts.sortedBy { NaturalOrder.key(it.label) }
        NAME_DESC -> fonts.sortedByDescending { NaturalOrder.key(it.label) }
        NEWLY_ADDED -> fonts.asReversed()
    }
}
