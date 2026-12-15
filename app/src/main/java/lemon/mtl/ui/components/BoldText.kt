package lemon.mtl.ui.components

import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import lemon.mtl.domain.MARKUP_ESCAPE

private data class ParsedMarkup(
    val text: String,
    val bold: List<IntRange>,
    /** Original code-unit boundary -> boundary in [text]. */
    val offsets: IntArray,
)

private fun parseMarkup(text: String): ParsedMarkup {
    val out = StringBuilder(text.length)
    val bold = ArrayList<IntRange>()
    val offsets = IntArray(text.length + 1)
    var index = 0
    while (index < text.length) {
        offsets[index] = out.length
        val ch = text[index]
        if (ch == MARKUP_ESCAPE && index + 1 < text.length) {
            offsets[index + 1] = out.length
            out.append(text[index + 1])
            index += 2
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
            if (end >= 0) {
                offsets[index + 1] = out.length
                offsets[index + 2] = out.length
                val boldStart = out.length
                var cursor = index + 2
                while (cursor < end) {
                    offsets[cursor] = out.length
                    val inner = text[cursor]
                    if (inner == MARKUP_ESCAPE && cursor + 1 < end) {
                        offsets[cursor + 1] = out.length
                        out.append(text[cursor + 1])
                        cursor += 2
                    } else {
                        out.append(inner)
                        cursor++
                    }
                }
                offsets[end] = out.length
                offsets[end + 1] = out.length
                offsets[end + 2] = out.length
                if (out.length > boldStart) bold += boldStart until out.length
                index = end + 2
                continue
            }
        }
        out.append(ch)
        index++
    }
    offsets[text.length] = out.length
    return ParsedMarkup(out.toString(), bold, offsets)
}

/**
 * Turns paired `**...**` markers into bold text and hides the markers.
 *
 * Entity names in visible app strings are written as `**Recycle bin**` or
 * `**${literalText(project.name)}**`; the renderer shows them in bold with no
 * extra marker characters. An unmatched `**` stays literal. Escaped characters
 * from `literalText` are restored.
 */
internal fun boldMarked(text: String): AnnotatedString {
    if ("**" !in text && MARKUP_ESCAPE !in text) return AnnotatedString(text)
    val parsed = parseMarkup(text)
    return buildAnnotatedString {
        append(parsed.text)
        for (range in parsed.bold) {
            addStyle(SpanStyle(fontWeight = FontWeight.Bold), range.first, range.last + 1)
        }
    }
}

/**
 * The AnnotatedString counterpart of [boldMarked]: markers in the text are
 * parsed into bold spans, existing span/paragraph styles and annotations are
 * remapped to the resulting text, and inline placeholders survive unchanged.
 */
@OptIn(ExperimentalTextApi::class)
@Suppress("DEPRECATION")
internal fun boldMarked(source: AnnotatedString): AnnotatedString {
    if ("**" !in source.text && MARKUP_ESCAPE !in source.text) return source
    val parsed = parseMarkup(source.text)
    val newLength = parsed.text.length
    fun map(position: Int): Int =
        parsed.offsets[position.coerceIn(0, parsed.offsets.lastIndex)].coerceIn(0, newLength)

    return buildAnnotatedString {
        append(parsed.text)
        for (range in parsed.bold) {
            addStyle(SpanStyle(fontWeight = FontWeight.Bold), range.first, range.last + 1)
        }
        for (range in source.spanStyles) {
            val start = map(range.start)
            val end = map(range.end)
            if (end > start) addStyle(range.item, start, end)
        }
        for (range in source.paragraphStyles) {
            val start = map(range.start)
            val end = map(range.end)
            if (end > start) addStyle(range.item, start, end)
        }
        for (range in source.getStringAnnotations(0, source.text.length)) {
            val start = map(range.start)
            val end = map(range.end)
            if (end > start) addStringAnnotation(range.tag, range.item, start, end)
        }
        for (range in source.getUrlAnnotations(0, source.text.length)) {
            val start = map(range.start)
            val end = map(range.end)
            if (end > start) addUrlAnnotation(range.item, start, end)
        }
        for (range in source.getTtsAnnotations(0, source.text.length)) {
            val start = map(range.start)
            val end = map(range.end)
            if (end > start) addTtsAnnotation(range.item, start, end)
        }
        for (range in source.getLinkAnnotations(0, source.text.length)) {
            val start = map(range.start)
            val end = map(range.end)
            if (end > start) {
                when (val link = range.item) {
                    is LinkAnnotation.Url -> addLink(link, start, end)
                    is LinkAnnotation.Clickable -> addLink(link, start, end)
                }
            }
        }
    }
}

/**
 * The app's Text: Material3's Text, except paired `**...**` markers in a plain
 * string render as bold content instead of showing the markers.
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    autoSize: TextAutoSize? = null,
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
        autoSize = autoSize,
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

/**
 * AnnotatedText override; markers in the text are parsed while spans,
 * paragraph styles, annotations and inline content already built by the caller
 * are preserved.
 */
@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    autoSize: TextAutoSize? = null,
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
    inlineContent: Map<String, InlineTextContent> = emptyMap(),
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) {
    val annotated = remember(text) { boldMarked(text) }
    MaterialText(
        text = annotated,
        modifier = modifier,
        color = color,
        autoSize = autoSize,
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
        inlineContent = inlineContent,
        onTextLayout = onTextLayout,
        style = style,
    )
}
