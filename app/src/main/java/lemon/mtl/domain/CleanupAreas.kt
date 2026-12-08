package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.TextLayer

/**
 * The cleanup areas that leave with deleted text boxes (1.200).
 *
 * The inpainter writes one overlay per page, so a box does not own a layer of
 * its own; it owns the areas it was filled in ([TextLayer.cleanupBoxes]). A
 * delete clears those areas, which restores the artwork under them. Pure, so
 * the rule is testable without a bitmap.
 */
object CleanupAreas {

    /** Every area of the deleted layers, once each. */
    fun forLayers(layers: List<TextLayer>, ids: Set<String>): List<Box> =
        layers.asSequence()
            .filter { layer -> layer.id in ids }
            .flatMap { layer -> layer.cleanupBoxes.asSequence() }
            .distinct()
            .toList()
}
