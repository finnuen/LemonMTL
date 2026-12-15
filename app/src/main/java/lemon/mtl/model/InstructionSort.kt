package lemon.mtl.model

import lemon.mtl.domain.NaturalOrder

/**
 * How the instructions-profile window orders its list (1.370; creation orders
 * added in 1.414). The list is names, sizes and creation times; missing times
 * sort after known ones in both creation directions.
 */
enum class InstructionSort(val label: String) {
    NAME_ASC("A \u2192 Z"),
    NAME_DESC("Z \u2192 A"),
    WORDS_DESC("Most words"),
    WORDS_ASC("Least words"),
    NEWEST("Newest created"),
    OLDEST("Oldest created"),
    ;

    fun sorted(
        profiles: List<String>,
        words: Map<String, Int>,
        created: Map<String, Long> = emptyMap(),
    ): List<String> = when (this) {
        NAME_ASC -> profiles.sortedBy { NaturalOrder.key(it) }
        NAME_DESC -> profiles.sortedByDescending { NaturalOrder.key(it) }
        WORDS_DESC -> profiles.sortedWith(
            compareByDescending<String> { words[it] ?: 0 }.thenBy { NaturalOrder.key(it) },
        )
        WORDS_ASC -> profiles.sortedWith(
            compareBy<String> { words[it] ?: 0 }.thenBy { NaturalOrder.key(it) },
        )
        NEWEST -> profiles.sortedWith(
            compareByDescending<String> { created[it] ?: Long.MIN_VALUE }.thenBy { NaturalOrder.key(it) },
        )
        OLDEST -> profiles.sortedWith(
            compareBy<String> { created[it] ?: Long.MAX_VALUE }.thenBy { NaturalOrder.key(it) },
        )
    }
}
