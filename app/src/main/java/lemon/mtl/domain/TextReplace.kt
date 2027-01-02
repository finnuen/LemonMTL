package lemon.mtl.domain

import lemon.mtl.model.Page
import lemon.mtl.model.Project

/** Which text fields a Find & replace searches. */
enum class ReplaceScope {
    SOURCE,
    TRANSLATION,
    BOTH;

    val includesSource: Boolean get() = this == SOURCE || this == BOTH
    val includesTranslation: Boolean get() = this == TRANSLATION || this == BOTH
}

/**
 * One literal find-and-replace over a string, with the number of matches
 * replaced. The search is plain text, not a regular expression, so `$` and
 * `\` in a name or a translation are taken literally.
 *
 * With [wordOnly], a match must sit between non-letter/non-digit characters
 * (spaces, symbols or the string's ends), so replacing `M` leaves `Member`
 * alone.
 */
fun replaceOccurrences(
    text: String,
    find: String,
    replace: String,
    ignoreCase: Boolean,
    wordOnly: Boolean = false,
): ReplaceResult {
    if (find.isEmpty() || text.isEmpty()) return ReplaceResult(text, 0)
    val out = StringBuilder(text.length)
    var cursor = 0
    var search = 0
    var count = 0
    while (true) {
        val at = text.indexOf(find, search, ignoreCase)
        if (at < 0) break
        val end = at + find.length
        if (wordOnly) {
            val leftBoundary = at == 0 || !text[at - 1].isLetterOrDigit()
            val rightBoundary = end >= text.length || !text[end].isLetterOrDigit()
            if (!leftBoundary || !rightBoundary) {
                search = at + 1
                continue
            }
        }
        out.append(text, cursor, at)
        out.append(replace)
        cursor = end
        search = end
        count++
    }
    if (count == 0) return ReplaceResult(text, 0)
    out.append(text, cursor, text.length)
    return ReplaceResult(out.toString(), count)
}

data class ReplaceResult(val text: String, val count: Int)

data class ProjectReplaceResult(val project: Project, val replaced: Int)

/**
 * Applies one Find & replace to every page of [project]. [trim] is called only
 * on pages whose translation actually changed, with the IDs of those layers,
 * so source-only and same-text replacements leave frames alone. The default
 * trim is a no-op for pure tests and pre-scans.
 */
fun replaceProjectText(
    project: Project,
    find: String,
    replace: String,
    caseSensitive: Boolean,
    scope: ReplaceScope = ReplaceScope.BOTH,
    wordOnly: Boolean = false,
    trim: (Page, Set<String>) -> Page = { page, _ -> page },
): ProjectReplaceResult {
    if (find.isEmpty()) return ProjectReplaceResult(project, 0)
    var total = 0
    val pages = project.pages.map { page ->
        var pageChanged = false
        val changedIds = HashSet<String>()
        val text = page.text.map { layer ->
            val source = if (scope.includesSource) {
                replaceOccurrences(
                    layer.source, find, replace,
                    ignoreCase = !caseSensitive, wordOnly = wordOnly,
                )
            } else {
                ReplaceResult(layer.source, 0)
            }
            val translation = if (scope.includesTranslation) {
                replaceOccurrences(
                    layer.translation, find, replace,
                    ignoreCase = !caseSensitive, wordOnly = wordOnly,
                )
            } else {
                ReplaceResult(layer.translation, 0)
            }
            if (source.count == 0 && translation.count == 0) {
                layer
            } else {
                total += source.count + translation.count
                pageChanged = true
                val translationChanged =
                    translation.count > 0 && translation.text != layer.translation
                if (translationChanged && translation.text.isNotBlank()) changedIds += layer.id
                layer.copy(
                    source = source.text,
                    translation = translation.text,
                    breakText = if (translationChanged) "" else layer.breakText,
                    breakLines = if (translationChanged) emptyList() else layer.breakLines,
                    breakParagraphEnds = if (translationChanged) emptyList() else layer.breakParagraphEnds,
                    breakSize = if (translationChanged) 0f else layer.breakSize,
                )
            }
        }
        if (!pageChanged) {
            page
        } else {
            val replaced = page.copy(text = text)
            if (changedIds.isEmpty()) replaced else trim(replaced, changedIds)
        }
    }
    return ProjectReplaceResult(if (total == 0) project else project.copy(pages = pages), total)
}