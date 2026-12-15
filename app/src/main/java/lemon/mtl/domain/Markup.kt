package lemon.mtl.domain

/**
 * Escape character used to keep user-supplied text literal inside app copy
 * that uses paired `**...**` bold markers (1.400). It is removed by both the
 * UI's marker renderer and [plainCopy], so the user sees their text unchanged.
 */
internal const val MARKUP_ESCAPE = '\uE000'

/**
 * Escapes [text] before it is interpolated into a `**...**` template or shown
 * through the app's `Text` wrapper. Literal asterisks and the escape character
 * itself survive unchanged.
 */
fun literalText(text: String): String {
    if ('*' !in text && MARKUP_ESCAPE !in text) return text
    return buildString(text.length) {
        for (ch in text) {
            when (ch) {
                MARKUP_ESCAPE -> append(MARKUP_ESCAPE).append(MARKUP_ESCAPE)
                '*' -> append(MARKUP_ESCAPE).append('*')
                else -> append(ch)
            }
        }
    }
}

/**
 * Plain text for notifications and logs: paired `**...**` markers are removed
 * and escaped literal characters are restored, matching what the UI shows.
 */
fun plainCopy(text: String): String {
    if ("**" !in text && MARKUP_ESCAPE !in text) return text
    return buildString(text.length) {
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
                    appendUnescaped(text, index, text.length)
                    break
                }
                appendUnescaped(text, index + 2, end)
                index = end + 2
                continue
            }
            append(ch)
            index++
        }
    }
}

private fun StringBuilder.appendUnescaped(text: String, start: Int, end: Int) {
    var index = start
    while (index < end) {
        val ch = text[index]
        if (ch == MARKUP_ESCAPE && index + 1 < end) {
            append(text[index + 1])
            index += 2
        } else {
            append(ch)
            index++
        }
    }
}
