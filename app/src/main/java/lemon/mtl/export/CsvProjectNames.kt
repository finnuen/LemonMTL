package lemon.mtl.export

/**
 * The filename base a project's CSV export uses (1.486): a project inside a
 * group is prefixed by its group name and ` -- ` (`Title -- chapter 1`), while
 * a root project keeps its own name (`chapter 1`). Only CSV uses this prefix;
 * other formats keep their existing deduplicated output names. Double hyphen
 * avoids the ordinary space-boundary collision between `A`/`B C` and `A B`/`C`
 * (1.488); names that themselves contain ` -- ` remain an accepted edge case.
 */
fun csvProjectBaseName(projectName: String, groupName: String?): String =
    if (groupName.isNullOrBlank()) projectName else "$groupName -- $projectName"

/**
 * True when the project name derived from a CSV filename matches [projectName]
 * in [groupName] scope (1.486). At the root only the bare name matches. Inside
 * a group either the new prefixed `<group> -- <project>` name or the older bare
 * `<project>` name matches as a compatibility fallback; another group's prefix
 * does not. Both sides are compared with the same file-safe cleaning and
 * case-insensitively, matching [csvProjectBaseName] and the export writer.
 */
fun csvNameMatchesProject(
    csvProjectName: String,
    projectName: String,
    groupName: String?,
): Boolean {
    val wanted = normalizedCsvName(csvProjectName)
    if (wanted == normalizedCsvName(projectName)) return true
    if (groupName.isNullOrBlank()) return false
    return wanted == normalizedCsvName(csvProjectBaseName(projectName, groupName))
}

private fun normalizedCsvName(name: String): String =
    safeExportLabel(name)
        .map { if (it in "<>:\"/\\|?*") '_' else it }
        .joinToString("")
        .ifBlank { "page" }
        .lowercase()
