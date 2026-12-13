package lemon.mtl.domain

/**
 * The text a run, a `.csv` export and a project zip send when a chapter uses two
 * guidance profiles: the primary, a blank line, a rule, a blank line, the
 * second. Two profiles is the ceiling (1.329), so one rule is enough.
 */
const val GUIDANCE_SEPARATOR = "\n\n---\n\n"

/**
 * Joins a chapter's primary guidance with a second profile's text (1.329).
 *
 * The files themselves are never merged: this is the one place the two become
 * one string, so a profile edited in either file is what the next run sends.
 * A blank or missing second text adds no rule at all, and so does a second text
 * equal to the first - a chapter that names the same profile twice is a chapter
 * using one.
 *
 * Trailing newlines are dropped so a file that ends with one does not put an
 * empty line above the rule; the rest of the text is kept exactly as typed.
 */
fun combineGuidance(first: String, second: String?): String {
    val primary = first.trimEnd('\n', '\r')
    val extra = second.orEmpty().trimEnd('\n', '\r')
    return when {
        extra.isBlank() -> primary
        primary.isBlank() -> extra
        primary == extra -> primary
        else -> primary + GUIDANCE_SEPARATOR + extra
    }
}
