package lemon.mtl.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The one line under a project's name in the Archived and Recycle bin windows:
 * its page count, the *Translated* mark when it has one, then when it got
 * there.
 *
 * One annotated string rather than three Texts side by side, so a long line
 * wraps as a sentence instead of pushing the mark off the edge under the
 * Restore button. The mark keeps the primary colour it has in the project
 * list; [verb] is "archived" or "deleted".
 */
@Composable
fun ProjectMeta(pages: Int, verb: String, at: Long, translated: Boolean) {
    val colors = LocalLemon.current
    val date = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    Text(
        buildAnnotatedString {
            append(pluralize(pages, "page"))
            if (translated) {
                withStyle(SpanStyle(color = colors.primary)) { append(" · Translated") }
            }
            append(" · $verb ${date.format(Date(at))}")
        },
        style = LemonType.tiny,
        color = colors.mutedForeground,
    )
}
