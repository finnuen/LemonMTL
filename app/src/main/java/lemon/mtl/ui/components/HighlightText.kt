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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import lemon.mtl.ui.theme.LocalLemon

/**
 * The inline-code style used by backticked text and Markdown code spans:
 * monospace at 85 % size on a neutral translucent background, matching
 * JustViewMD's `code` styling. The caller's text colour and weight are kept.
 */
internal fun inlineCodeStyle(background: Color): SpanStyle = SpanStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 0.85.em,
    background = background,
)

/**
 * Turns paired backticks into inline-code spans and hides the backticks.
 *
 * Backticks mark entity names in visible copy (`Recycle bin`, `Settings → Pipeline`,
 * interpolated project names). The neutral background and monospace face make
 * the entity read as inline code rather than as selected text, and keep the
 * caller's text colour so it stays readable on every surface. An unmatched
 * backtick stays literal.
 */
internal fun highlightBackticks(text: String, highlight: Color): AnnotatedString {
    if ('`' !in text) return AnnotatedString(text)
    return buildAnnotatedString {
        var index = 0
        while (index < text.length) {
            val start = text.indexOf('`', index)
            if (start < 0) {
                append(text.substring(index))
                break
            }
            append(text.substring(index, start))
            val end = text.indexOf('`', start + 1)
            if (end < 0) {
                append(text.substring(start))
                break
            }
            if (end > start + 1) {
                withStyle(inlineCodeStyle(highlight)) {
                    append(text.substring(start + 1, end))
                }
            }
            index = end + 1
        }
    }
}

/**
 * The app's Text: identical to Material3's, except paired backticks in a plain
 * string render as highlighted content instead of literal backtick characters.
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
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
    val colors = LocalLemon.current
    val annotated = remember(text, colors.mutedForeground) {
        highlightBackticks(text, colors.mutedForeground.copy(alpha = 0.22f))
    }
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
    fontFamily: FontFamily? = null,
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
