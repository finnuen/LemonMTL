package lemon.mtl.domain

import lemon.mtl.model.Page

/**
 * The first line under a page in the rail: its resolution and how many text
 * layers it has. The size comes first so a column of rows lines up on it, and
 * the count is what the reader takes next (1.255).
 */
fun pageSizeSummary(page: Page): String =
    "${page.width} × ${page.height} · " +
        pluralize(page.text.size, "text layer", "text layers")

/**
 * The second line: how far the translation got and whether a cleanup overlay
 * exists, or "" when the page has neither - the row then draws no blank line.
 *
 * A page with no text layers is not "partially translated" just because the
 * count is zero; only a layer with actual translation text counts. The cleanup
 * mention is about the overlay being present, not whether it is currently
 * visible on the canvas.
 */
fun pageLayerSummary(page: Page): String {
    val translated = page.text.count { it.translation.isNotBlank() }
    val marks = buildList {
        when {
            page.text.isNotEmpty() && translated == page.text.size -> add("Translated")
            translated > 0 -> add("Partially translated")
        }
        if (page.cleanupFile != null) add("Cleanup layer")
    }
    return marks.joinToString(" · ")
}
