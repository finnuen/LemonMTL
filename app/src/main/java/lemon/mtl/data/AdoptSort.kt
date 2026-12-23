package lemon.mtl.data

import lemon.mtl.data.ProjectRepository.Adoptable
import lemon.mtl.domain.NaturalOrder

/**
 * How the Adopt window orders the folders waiting in `Projects/` (1.513): the
 * name orders, how many pages each would bring in, and the folder's own
 * modified time. A folder's name becomes its project name, so A → Z is the
 * default, like the other windows' name-first lists.
 */
enum class AdoptSort(val label: String) {
    NAME_ASC("A \u2192 Z"),
    NAME_DESC("Z \u2192 A"),
    PAGES_DESC("Most pages"),
    PAGES_ASC("Fewest pages"),
    NEWEST("Newest modified"),
    OLDEST("Oldest modified"),
    ;

    fun sorted(entries: List<Adoptable>): List<Adoptable> = when (this) {
        NAME_ASC -> entries.sortedBy { NaturalOrder.key(it.name) }
        NAME_DESC -> entries.sortedByDescending { NaturalOrder.key(it.name) }
        PAGES_DESC -> entries.sortedWith(
            compareByDescending<Adoptable> { it.pages }.thenBy { NaturalOrder.key(it.name) },
        )
        PAGES_ASC -> entries.sortedWith(
            compareBy<Adoptable> { it.pages }.thenBy { NaturalOrder.key(it.name) },
        )
        NEWEST -> entries.sortedWith(
            compareByDescending<Adoptable> { it.folder.lastModified() }
                .thenBy { NaturalOrder.key(it.name) },
        )
        OLDEST -> entries.sortedWith(
            compareBy<Adoptable> { it.folder.lastModified() }
                .thenBy { NaturalOrder.key(it.name) },
        )
    }
}
