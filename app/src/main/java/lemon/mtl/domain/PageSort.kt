package lemon.mtl.domain

import lemon.mtl.model.Page

/**
 * The pages drawer's *Sort by name* (1.337): the chapter in the order its page
 * names read, not the order the picker happened to hand the files over in.
 *
 * The key is [NaturalOrder], the same one the project list uses, so a chapter
 * imported as 1, 2, 10 lands as 1, 2, 10 and not as 1, 10, 2. A page with no
 * label sorts last, and pages that read the same keep the order they had, so
 * sorting twice changes nothing.
 */
object PageSort {

    fun byName(pages: List<Page>): List<Page> =
        pages.sortedWith(
            compareBy<Page> { it.label.isBlank() }.thenBy { NaturalOrder.key(it.label) },
        )
}
