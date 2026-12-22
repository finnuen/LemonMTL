package lemon.mtl.domain

/**
 * "1 page", "2 pages" — the app never shows "2 page(s)".
 *
 * The default plural is the singular plus an "s"; pass one where English
 * disagrees ("text box" -> "text boxes").
 */
fun pluralize(count: Int, singular: String, plural: String = singular + "s"): String =
    "$count ${if (count == 1) singular else plural}"

/**
 * What a ticked set of rows is called, by what it holds: `group`/`groups` when
 * every row is a group, `project`/`projects` when none is, and `entry`/`entries`
 * only when both kinds are present.
 *
 * The project list, the Archived window, the Recycle bin and their `Select…`
 * dialogs all name a selection with this one rule, so a group ticked in the
 * archive reads as a group and not as an anonymous entry.
 */
fun selectionNoun(groups: Int, projects: Int): Pair<String, String> = when {
    groups > 0 && projects > 0 -> "entry" to "entries"
    groups > 0 -> "group" to "groups"
    else -> "project" to "projects"
}
