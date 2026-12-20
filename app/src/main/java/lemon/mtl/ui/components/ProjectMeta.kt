package lemon.mtl.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The two lines under a project's name in the Archived and Recycle bin windows:
 * its page count, language and *Translated* mark, then when it got there.
 *
 *    15 pages · English · Translated
 *    archived 2026-12-05 23:00
 *
 * The count and the mark share one annotated string so the mark keeps the
 * primary colour it has in the project list; the date sits on its own line, so
 * a long date never pushes the mark into the row menu. The first line stays on
 * one line so a long language cannot outgrow the row height the parent
 * reserves (1.445). [verb] is "archived" or "deleted".
 */
@Composable
fun ProjectMeta(
    pages: Int,
    language: String,
    verb: String,
    at: Long,
    translated: Boolean,
    /** False hides the date line, e.g. when Archived is not sorted by date (1.379). */
    showDate: Boolean = true,
    /** A group entry shows its project count instead of a page count (1.480). */
    isGroup: Boolean = false,
    projectCount: Int = 0,
) {
    val colors = LocalLemon.current
    val date = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    Column {
        Text(
            buildAnnotatedString {
                if (isGroup) {
                    append(pluralize(projectCount, "project"))
                } else {
                    append(pluralize(pages, "page"))
                }
                if (language.isNotBlank()) {
                    append(" · ")
                    append(language)
                }
                if (translated) {
                    withStyle(SpanStyle(color = colors.primary)) { append(" · Translated") }
                }
            },
            style = LemonType.tiny,
            color = colors.mutedForeground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // The parent reserves the date line's height when this is hidden, so the
        // visible lines can centre under the row number (1.393).
        if (showDate) {
            Text(
                "$verb ${date.format(Date(at))}",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
        }
    }
}
