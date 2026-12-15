package lemon.mtl.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import lemon.mtl.domain.MARKUP_ESCAPE
import lemon.mtl.ui.theme.LocalLemon

/**
 * Turns paired `**...**` markers into bold text and hides the markers.
 *
 * Entity names in visible app strings are written as `**Recycle bin**` or
 * `**${project.name}**`; the renderer shows them in bold with no extra marker
 * characters. An unmatched `**` stays literal.
 */
internal fun boldMarked(text: String): AnnotatedString {
    if ("**" !in text && MARKUP_ESCAPE !in text) return AnnotatedString(text)
    return buildAnnotatedString {
        fun appendRange(from: Int, to: Int) {
            var cursor = from
            while (cursor < to) {
                val ch = text[cursor]
                if (ch == MARKUP_ESCAPE && cursor + 1 < to) {
                    append(text[cursor + 1])
                    cursor += 2
                } else {
                    append(ch)
                    cursor++
                }
            }
        }

        var index = 0
        while (index < text.length) {
            val ch = text[index]
            if (ch == MARKUP_ESCAPE) {
                if (index + 1 < text.length) {
                    append(text[index + 1])
                    index += 2
                } else {
                    index++
                }
                continue
            }
            if (ch == '*' && index + 1 < text.length && text[index + 1] == '*') {
                var scan = index + 2
                var end = -1
                while (scan < text.length) {
                    if (text[scan] == MARKUP_ESCAPE) {
                        scan += 2
                        continue
                    }
                    if (
                        text[scan] == '*' &&
                        scan + 1 < text.length &&
                        text[scan + 1] == '*'
                    ) {
                        end = scan
                        break
                    }
                    scan++
                }
                if (end < 0) {
                    appendRange(index, text.length)
                    break
                }
                if (end > index + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        appendRange(index + 2, end)
                    }
                }
                index = end + 2
                continue
            }
            append(ch)
            index++
        }
    }
}

/**
 * The app's Text: identical to Material3's, except paired `**...**` markers in
 * a plain string render as bold content instead of showing the markers.
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: androidx.compose.ui.text.font.FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) {
    val annotated = remember(text) { boldMarked(text) }
    MaterialText(
        text = annotated,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        textAlign = textAlign,
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        onTextLayout = onTextLayout,
        style = style,
    )
}

/** AnnotatedText override; spans already built by the caller are kept as they are. */
@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: androidx.compose.ui.text.font.FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) {
    MaterialText(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        textAlign = textAlign,
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        onTextLayout = onTextLayout,
        style = style,
    )
}
