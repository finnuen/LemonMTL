package lemon.mtl.domain

import lemon.mtl.model.Languages

/**
 * Group description language: one distinct target language keeps its full
 * name; several use their uppercase BCP-47 tags in sorted order (1.480).
 */
fun groupLanguageSummary(languages: Collection<String>): String {
    val distinct = languages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    if (distinct.isEmpty()) return ""
    if (distinct.size == 1) return distinct.single()
    return distinct.map { Languages.tag(it).uppercase() }.sorted().joinToString(", ")
}
