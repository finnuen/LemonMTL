package lemon.mtl.domain

import lemon.mtl.model.Project

/** True when any text box in [project] already carries a non-blank translation. */
fun Project.hasAnyTranslation(): Boolean =
    pages.any { page -> page.text.any { it.translation.isNotBlank() } }

/**
 * Clears every translation on [pageIds] in one project copy, resetting the
 * stored line wraps and pinned size so a later translation auto-fits again.
 * Source text, frames and the other pages are untouched.
 */
fun Project.clearPageTranslations(pageIds: Set<String>): Project =
    if (pages.none { page -> page.id in pageIds && page.text.any { it.translation.isNotBlank() } }) {
        this
    } else {
        copy(
            pages = pages.map { page ->
                if (page.id !in pageIds) {
                    page
                } else {
                    page.copy(
                        text = page.text.map { layer ->
                            if (layer.translation.isBlank()) {
                                layer
                            } else {
                                layer.copy(
                                    translation = "",
                                    breakText = "",
                                    breakLines = emptyList(),
                                    breakParagraphEnds = emptyList(),
                                    breakSize = 0f,
                                )
                            }
                        },
                    )
                }
            },
        )
    }
