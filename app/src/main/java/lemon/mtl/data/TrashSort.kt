package lemon.mtl.data

import lemon.mtl.data.ProjectRepository.Trashed
import lemon.mtl.data.ProjectRepository.TrashedInstruction
import lemon.mtl.domain.NaturalOrder

/**
 * How the project Recycle bin orders its entries: deletion time, name, page
 * count and the translated mark, mirroring [ArchiveSort].
 */
enum class TrashSort(val label: String) {
    NEWEST_DELETED("Newest deleted"),
    OLDEST_DELETED("Oldest deleted"),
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
    fun sorted(entries: List<Trashed>): List<Trashed> {
        val ordered = sortedInOrder(entries)
        return ordered.filter { it.isGroup } + ordered.filter { !it.isGroup }
    }

    private fun sortedInOrder(entries: List<Trashed>): List<Trashed> = when (this) {
        NEWEST_DELETED -> entries.sortedWith(
            compareByDescending<Trashed> { it.deletedAt }.thenBy { NaturalOrder.key(it.name) },
        )
        OLDEST_DELETED -> entries.sortedWith(
            compareBy<Trashed> { it.deletedAt }.thenBy { NaturalOrder.key(it.name) },
        )
        NAME_ASC -> entries.sortedBy { NaturalOrder.key(it.name) }
        NAME_DESC -> entries.sortedByDescending { NaturalOrder.key(it.name) }
        PAGES_DESC -> entries.sortedWith(
            compareByDescending<Trashed> { it.pages }.thenBy { NaturalOrder.key(it.name) },
        )
        PAGES_ASC -> entries.sortedWith(
            compareBy<Trashed> { it.pages }.thenBy { NaturalOrder.key(it.name) },
        )
        TRANSLATED_FIRST -> entries.sortedWith(
            compareByDescending<Trashed> { it.translated }.thenBy { NaturalOrder.key(it.name) },
        )
        TRANSLATED_LAST -> entries.sortedWith(
            compareBy<Trashed> { it.translated }.thenBy { NaturalOrder.key(it.name) },
        )
    }
}

/** How the instruction-profile Recycle bin orders its deleted files. */
enum class InstructionTrashSort(val label: String) {
    NEWEST_DELETED("Newest deleted"),
    OLDEST_DELETED("Oldest deleted"),
    NAME_ASC("A \u2192 Z"),
    NAME_DESC("Z \u2192 A"),
    WORDS_DESC("Most words"),
    WORDS_ASC("Fewest words"),
    ;

    fun sorted(entries: List<TrashedInstruction>): List<TrashedInstruction> = when (this) {
        NEWEST_DELETED -> entries.sortedWith(
            compareByDescending<TrashedInstruction> { it.deletedAt }
                .thenBy { NaturalOrder.key(it.name) },
        )
        OLDEST_DELETED -> entries.sortedWith(
            compareBy<TrashedInstruction> { it.deletedAt }.thenBy { NaturalOrder.key(it.name) },
        )
        NAME_ASC -> entries.sortedBy { NaturalOrder.key(it.name) }
        NAME_DESC -> entries.sortedByDescending { NaturalOrder.key(it.name) }
        WORDS_DESC -> entries.sortedWith(
            compareByDescending<TrashedInstruction> { it.words }.thenBy { NaturalOrder.key(it.name) },
        )
        WORDS_ASC -> entries.sortedWith(
            compareBy<TrashedInstruction> { it.words }.thenBy { NaturalOrder.key(it.name) },
        )
    }
}
