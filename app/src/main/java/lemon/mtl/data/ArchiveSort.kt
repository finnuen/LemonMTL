package lemon.mtl.data

import lemon.mtl.data.ProjectRepository.Archived
import lemon.mtl.domain.NaturalOrder

/**
 * How the Archived window orders its entries (1.368): the project list's
 * orders with "Last archived" in place of "Last open" — an archived project's
 * open stamp means nothing here — plus "Translated first". The default keeps
 * the window's old order, newest archived first.
 */
enum class ArchiveSort(val label: String) {
    NEWEST("Newest created"),
    OLDEST("Oldest created"),
    LAST_ARCHIVED("Last archived"),
    NAME_ASC("A \u2192 Z"),
    NAME_DESC("Z \u2192 A"),
    PAGES_DESC("Most pages"),
    PAGES_ASC("Fewest pages"),
    TRANSLATED_FIRST("Translated first"),
    TRANSLATED_LAST("Translated last"),
    ;

    /** [entries] in this order; a tie sorts A → Z by name. */
    /**
     * [entries] in this order, groups first: a group entry always sits above
     * the projects at the same level, as it does in the project list (1.526).
     */
    fun sorted(entries: List<Archived>): List<Archived> {
        val ordered = sortedInOrder(entries)
        return ordered.filter { it.isGroup } + ordered.filter { !it.isGroup }
    }

    private fun sortedInOrder(entries: List<Archived>): List<Archived> = when (this) {
        NEWEST -> entries.sortedWith(
            compareByDescending<Archived> { it.createdAt }.thenBy { NaturalOrder.key(it.name) },
        )
        OLDEST -> entries.sortedWith(
            compareBy<Archived> { it.createdAt }.thenBy { NaturalOrder.key(it.name) },
        )
        LAST_ARCHIVED -> entries.sortedWith(
            compareByDescending<Archived> { it.archivedAt }.thenBy { NaturalOrder.key(it.name) },
        )
        NAME_ASC -> entries.sortedBy { NaturalOrder.key(it.name) }
        NAME_DESC -> entries.sortedByDescending { NaturalOrder.key(it.name) }
        PAGES_DESC -> entries.sortedWith(
            compareByDescending<Archived> { it.pages }.thenBy { NaturalOrder.key(it.name) },
        )
        PAGES_ASC -> entries.sortedWith(
            compareBy<Archived> { it.pages }.thenBy { NaturalOrder.key(it.name) },
        )
        TRANSLATED_FIRST -> entries.sortedWith(
            compareByDescending<Archived> { it.translated }.thenBy { NaturalOrder.key(it.name) },
        )
        TRANSLATED_LAST -> entries.sortedWith(
            compareBy<Archived> { it.translated }.thenBy { NaturalOrder.key(it.name) },
        )
    }
}
