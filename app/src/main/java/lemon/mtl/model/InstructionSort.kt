package lemon.mtl.model

import lemon.mtl.domain.NaturalOrder

/**
 * How the instructions-profile window orders its list (1.370). Only four
 * orders: the two name directions and the two word-count directions; the list
 * is names and their sizes, so nothing else would mean much.
 */
enum class InstructionSort(val label: String) {
    NAME_ASC("A \u2192 Z"),
    NAME_DESC("Z \u2192 A"),
    WORDS_DESC("Most words"),
    WORDS_ASC("Least words"),
    ;

    fun sorted(profiles: List<String>, words: Map<String, Int>): List<String> = when (this) {
        NAME_ASC -> profiles.sortedBy { NaturalOrder.key(it) }
        NAME_DESC -> profiles.sortedByDescending { NaturalOrder.key(it) }
        WORDS_DESC -> profiles.sortedWith(
            compareByDescending<String> { words[it] ?: 0 }.thenBy { NaturalOrder.key(it) },
        )
        WORDS_ASC -> profiles.sortedWith(
            compareBy<String> { words[it] ?: 0 }.thenBy { NaturalOrder.key(it) },
        )
    }
}
