package lemon.mtl.domain

import lemon.mtl.model.TextLayer

/**
 * What a run may change on a page the user may be editing at the same time.
 *
 * A run works on its own copy of the project, and a stage finishes minutes
 * after it started one. Writing that copy over the page as it is on disk threw
 * away anything typed in the meantime — a translation typed while the provider
 * was thinking, a box moved while OCR ran. So a stage owns only the fields it
 * produces, and this is the rule for the two text fields:
 *
 *  - [source] true (OCR): the transcript is the stage's, unless the user typed a
 *    source that differs from the one the run started from; then the whole
 *    layer is theirs. A translation typed while OCR ran also stays.
 *  - [source] false (translation): the provider's answer is applied unless the
 *    stored translation differs from what the run started from, which means the
 *    user edited it while the request was in flight.
 *
 * The boxes stay because the run's page is compared by layer id, and a layer the
 * user added (not in [incoming]) is kept untouched by the caller.
 */
object StageMerge {

    fun text(
        current: List<TextLayer>,
        incoming: List<TextLayer>,
        previous: List<TextLayer>?,
        source: Boolean,
    ): List<TextLayer> {
        val produced = incoming.associateBy { it.id }
        val before = previous?.associateBy { it.id }
        return current.map { layer ->
            val fresh = produced[layer.id] ?: return@map layer
            val old = before?.get(layer.id)
            if (source) {
                if (old != null && layer.source != old.source) return@map layer
                val translation = if (old != null && layer.translation != old.translation) {
                    layer.translation
                } else {
                    fresh.translation
                }
                layer.copy(source = fresh.source, translation = translation)
            } else {
                if (old != null && layer.translation != old.translation) layer
                else layer.copy(translation = fresh.translation)
            }
        }
    }
}
