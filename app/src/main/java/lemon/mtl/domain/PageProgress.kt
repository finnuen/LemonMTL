package lemon.mtl.domain

import lemon.mtl.model.Page
import lemon.mtl.model.Project

/**
 * How a page is named in a run's progress messages (1.223).
 *
 * A run that covers one page names the page's place in the project - `page 4` -
 * because that is the page the user is looking at, whatever its file is called.
 * A run that covers more names the page's place in the run and how many pages
 * it will process: `page 1 of 3`. The file name is never used; a chapter's
 * `00142` means nothing to someone watching the notification.
 *
 * [place] is 1-based within the run (or the translation batch) and [total] is
 * how many pages that pass will process. A page the project does not contain,
 * or a place outside the run, still answers a usable name rather than
 * `page 0`.
 */
fun pageProgressName(project: Project, page: Page, place: Int, total: Int): String {
    val count = total.coerceAtLeast(1)
    if (count == 1) {
        val position = project.pages.indexOfFirst { it.id == page.id }
        return "page ${if (position >= 0) position + 1 else 1}"
    }
    return "page ${place.coerceIn(1, count)} of $count"
}
