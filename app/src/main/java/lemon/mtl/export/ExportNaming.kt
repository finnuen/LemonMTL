package lemon.mtl.export

import lemon.mtl.domain.uniqueName

/** The smallest and largest prefix width Settings → Pipeline offers. */
const val MIN_EXPORT_DIGITS = 0
const val MAX_EXPORT_DIGITS = 4

/** The prefix width on a fresh install. */
const val DEFAULT_EXPORT_DIGITS = 3

/**
 * The file name one rendered page gets inside an export: `001_Chapter 1.jpg`,
 * or `001.jpg` when Settings → Pipeline drops the original name. The number is
 * the page's place in the export, so a selection or a moved page renumbers in
 * the order the file is written; [digits] sets how wide the number is padded.
 *
 * At zero digits there is no page number at all, and the file is named after
 * the page: `Chapter 1.jpg`. That is the one case where [keepOriginalName] has
 * nothing to remove, so the name is used whether or not it is on.
 */
fun exportImageName(
    index: Int,
    label: String,
    extension: String,
    keepOriginalName: Boolean,
    digits: Int = DEFAULT_EXPORT_DIGITS,
): String {
    val name = safeExportLabel(label)
    val width = digits.coerceIn(MIN_EXPORT_DIGITS, MAX_EXPORT_DIGITS)
    if (width == 0) return "$name.$extension"
    val number = (index + 1).toString().padStart(width, '0')
    return if (keepOriginalName) {
        "${number}_$name.$extension"
    } else {
        "$number.$extension"
    }
}

/**
 * [name] with `_2`, `_3` … added when an earlier page already used it, so two
 * pages with the same name cannot overwrite each other or make a ZIP entry
 * collide. Only page names can repeat; a numbered export is already unique.
 */
fun uniqueExportName(name: String, used: MutableSet<String>): String {
    if (used.add(name)) return name
    val dot = name.lastIndexOf('.')
    val base = if (dot > 0) name.substring(0, dot) else name
    val extension = if (dot > 0) name.substring(dot) else ""
    var number = 2
    while (true) {
        val candidate = "${base}_$number$extension"
        if (used.add(candidate)) return candidate
        number++
    }
}

/**
 * A page name with the characters Windows and Android refuse replaced, and a
 * blank one named `page`. A trailing dot is dropped: a file system reads it as
 * part of the extension.
 */
fun safeExportLabel(label: String): String {
    val trimmed = label.trim().trimEnd('.')
    val cleaned = trimmed.map { if (it in "<>:\"/\\|?*") '_' else it }.joinToString("")
    return cleaned.ifBlank { "page" }
}

/**
 * A unique output name for one exported project in a batch (1.480): projects
 * that would otherwise share a destination name (a CSV name collision after
 * the group prefix, or two chapters with the same name inside one group) get
 * ` (2)` before their extension/folder, just as a project folder does. The
 * caller keeps one used-name set per destination folder, because a grouped
 * export has its own folder (1.507). CSV grouped exports pass their
 * `<group> -- <project>` base through this helper after `csvProjectBaseName`
 * (1.486). The name is case-insensitive like the file systems the export lands
 * on.
 */
fun uniqueProjectExportName(name: String, used: MutableSet<String>): String {
    val chosen = uniqueName(safeExportLabel(name), used, 60)
    used += chosen
    return chosen
}

/**
 * A project or group name as a folder name: the characters Windows and Android
 * refuse become `_`, and a blank name becomes `Lemon MTL`.
 *
 * One rule for the export tree and for the key a batch dedupes its output names
 * by: two groups that differ only in such a character share a folder, so they
 * must share the dedupe key too (1.509).
 */
fun safeFolderName(name: String): String =
    name.map { if (it in "<>:\"/\\|?*") '_' else it }.joinToString("").ifBlank { "Lemon MTL" }

/**
 * The folder path one exported project is written under, inside the export
 * tree: the format's folder, the project's group when it has one, and - for
 * formats that write a folder of files per project - the project itself.
 *
 * The group is carried so `Projects/<group>/<project>` exports as
 * `Exports/<format>/<group>/<project>`, the same shape it is stored in. Names
 * arrive already sanitised by the caller; a blank group is no group.
 */
fun exportFolderPath(
    formatFolder: String,
    group: String?,
    projectFolder: String? = null,
): List<String> = buildList {
    add(formatFolder)
    if (!group.isNullOrBlank()) add(group)
    if (!projectFolder.isNullOrBlank()) add(projectFolder)
}
