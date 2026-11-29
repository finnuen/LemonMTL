package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.RegionKind
import lemon.mtl.model.TextLayer
import lemon.mtl.model.TextRole

/**
 * Decides which rectangle a text layer is fitted into.
 *
 * A translation usually needs more room than the original lettering, so a
 * dialogue layer that is alone in its balloon fills the balloon instead of the
 * detected text box. The moment the user moves or resizes the box, that box
 * becomes the frame — otherwise the drag would be undone by this rule.
 */
object Frames {

    fun resolve(layer: TextLayer, page: Page): Box {
        if (!layer.autoFrame) return layer.box
        // A box the user drew is never a balloon's frame, even if it sits in
        // one: selecting it used to jump from the drawn box to the whole bubble.
        if (layer.role == TextRole.FREE_TEXT) return layer.box
        return balloon(layer, page) ?: layer.box
    }

    private fun balloon(layer: TextLayer, page: Page): Box? {
        val bubble = page.regions.firstOrNull { it.id == layer.bubbleId }
            ?: page.regions
                .filter { it.kind == RegionKind.BUBBLE && it.box.contains(layer.box.centerX, layer.box.centerY) }
                .minByOrNull { it.box.width * it.box.height }
            ?: return null
        val sharing = page.text.count { other ->
            other.bubbleId == bubble.id || bubble.box.contains(other.box.centerX, other.box.centerY)
        }
        if (sharing > 1) return null
        val inset = maxOf(4f, minOf(bubble.box.width, bubble.box.height) * 0.08f)
        return bubble.box.inset(inset)
    }
}
