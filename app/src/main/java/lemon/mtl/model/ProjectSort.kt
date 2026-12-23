package lemon.mtl.model

import lemon.mtl.domain.NaturalOrder

/**
 * How the project list is ordered. Newest first is what a fresh install shows,
 * because the last project is usually the one being worked on; the rest are a
 * deliberate choice and persist in `project_sort`. Last open is an option, not
 * the default: opening a project reorders the list under the user's finger.
 */
enum class ProjectSort(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    LAST_OPEN("Last open"),
    NAME_ASC("A \u2192 Z"),
    NAME_DESC("Z \u2192 A"),
    PAGES_DESC("Most pages"),
    PAGES_ASC("Fewest pages"),
    TRANSLATED_FIRST("Translated first"),
    TRANSLATED_LAST("Translated last"),
    ;

    /** [projects] in this order; a tie sorts A → Z by name. */
    fun sorted(projects: List<Project>): List<Project> = when (this) {
        // A scene written before the stamp existed falls back to its creation
        // time, so an old project is not dumped at the bottom.
        LAST_OPEN -> projects.sortedWith(
            compareByDescending<Project> {
                if (it.lastUsedAt > 0) it.lastUsedAt else it.createdAt
            }.thenBy { NaturalOrder.key(it.name) },
        )

        NEWEST -> projects.sortedWith(
            compareByDescending<Project> { it.createdAt }.thenBy { NaturalOrder.key(it.name) },
        )
        OLDEST -> projects.sortedWith(
            compareBy<Project> { it.createdAt }.thenBy { NaturalOrder.key(it.name) },
        )
        NAME_ASC -> projects.sortedBy { NaturalOrder.key(it.name) }
        NAME_DESC -> projects.sortedByDescending { NaturalOrder.key(it.name) }
        PAGES_DESC -> projects.sortedWith(
            compareByDescending<Project> { it.pages.size }.thenBy { NaturalOrder.key(it.name) },
        )
        PAGES_ASC -> projects.sortedWith(
            compareBy<Project> { it.pages.size }.thenBy { NaturalOrder.key(it.name) },
        )

        TRANSLATED_FIRST -> projects.sortedWith(
            compareByDescending<Project> { it.translated }.thenBy { NaturalOrder.key(it.name) },
        )
        TRANSLATED_LAST -> projects.sortedWith(
            compareBy<Project> { it.translated }.thenBy { NaturalOrder.key(it.name) },
        )
    }
}
