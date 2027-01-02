package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.TextLayer
import lemon.mtl.model.TextRole
import lemon.mtl.model.Typography
import lemon.mtl.model.newId

/**
 * Page edits as pure functions. The view model calls these and stores the
 * result; no Android class is involved, so the rules are unit-testable.
 */
object LayerEdits {

    /** Moves a layer by page pixels, pinning its frame so the drag sticks. */
    fun move(page: Page, layerId: String, dx: Float, dy: Float): Page {
        val layer = page.text.firstOrNull { it.id == layerId } ?: return page
        val frame = Frames.resolve(layer, page)
        val moved = BoxMath.translate(frame, dx, dy)
        return replace(page, layer.copy(box = moved, autoFrame = false))
    }

    /** Sets a layer's frame from a grip drag. */
    fun resize(page: Page, layerId: String, box: Box): Page {
        val layer = page.text.firstOrNull { it.id == layerId } ?: return page
        // The frame is not kept inside the page: a box the translation or the
        // minimum pushed past the edge must not jump back when it is resized.
        return replace(page, layer.copy(box = box, autoFrame = false))
    }

    /** Hands the frame back to the balloon it belongs to. */
    fun fitToBalloon(page: Page, layerId: String): Page {
        val layer = page.text.firstOrNull { it.id == layerId } ?: return page
        // A custom free-text box is pinned to its own rectangle; fitting it to
        // the balloon is the explicit way to make it balloon text again.
        return replace(page, layer.copy(autoFrame = true, role = TextRole.DIALOGUE))
    }

    /**
     * Marks a layer as a sound effect or back to free text. Both are pinned to
     * their own box; the role only decides how koharu receives it.
     */
    fun setRole(page: Page, layerId: String, role: TextRole): Page =
        update(page, layerId) { it.copy(role = role) }

    /**
     * Sets a layer's rotation. The box stays axis-aligned; the renderer turns
     * the text and the frame around the box centre, so moving and resizing keep
     * working on the same rectangle.
     */
    fun rotate(page: Page, layerId: String, degrees: Float): Page =
        update(page, layerId) { it.copy(angle = Rotation.normalize(degrees)) }

    fun typography(page: Page, ids: Set<String>, transform: (Typography) -> Typography): Page {
        if (ids.isEmpty()) return page
        return page.copy(
            text = page.text.map { layer ->
                if (layer.id in ids) layer.copy(typography = transform(layer.typography)) else layer
            },
        )
    }

    fun setSource(page: Page, layerId: String, text: String): Page =
        update(page, layerId) { it.copy(source = text) }

    fun setTranslation(page: Page, layerId: String, text: String): Page =
        update(page, layerId) {
            // New words wrap naturally: the old lines belong to the old text.
            // Their size pin goes with them, so the box re-fits (1.253).
            it.copy(
                translation = text,
                breakText = "",
                breakLines = emptyList(),
                breakParagraphEnds = emptyList(),
                breakSize = 0f,
            )
        }

    /**
     * The lines a layer keeps across a size step, crop or resize (1.237).
     * [size] above 0 is the size those lines were cut for (1.253): the
     * renderer draws them at exactly that size instead of re-fitting them.
     */
    fun setBreakLines(
        page: Page,
        layerId: String,
        text: String,
        lines: List<String>,
        vertical: Boolean,
        size: Float = 0f,
        paragraphEnds: List<Boolean> = emptyList(),
    ): Page = update(page, layerId) {
        it.copy(
            breakText = text,
            breakLines = lines,
            breakParagraphEnds = paragraphEnds,
            breakVertical = vertical,
            breakSize = size,
        )
    }

    fun toggleVisibility(page: Page, layerId: String): Page =
        update(page, layerId) { it.copy(visible = !it.visible) }

    /** Sets visibility for every named layer in one page edit. */
    fun setVisibility(page: Page, ids: Set<String>, visible: Boolean): Page {
        if (ids.isEmpty() || page.text.none { it.id in ids && it.visible != visible }) return page
        return page.copy(
            text = page.text.map { if (it.id in ids) it.copy(visible = visible) else it },
        )
    }

    /**
     * Copies the named layers and pastes them [dx]/[dy] away from the frame
     * each is drawn in (1.422). A balloon-framed original is pinned to that
     * frame first so the new box sitting beside it does not make the original
     * jump to its detected box. Copies keep the source, translation, style,
     * rotation, visibility, opacity, role and pinned lines; detector, mask,
     * balloon and hidden bubble-box links stay with the original, and a copy's
     * `bubbleApplied` and `bubbleBox` are cleared so it is an ordinary auto-fit
     * box again. Copies are appended in page order and returned as ids for the
     * new selection.
     */
    fun duplicate(page: Page, ids: Set<String>, dx: Float, dy: Float): Pair<Page, List<String>> {
        if (ids.isEmpty()) return page to emptyList()
        val targets = page.text.filter { it.id in ids }
        if (targets.isEmpty()) return page to emptyList()
        val pinned = HashMap<String, TextLayer>()
        val copies = ArrayList<TextLayer>(targets.size)
        for (layer in targets) {
            val frame = Frames.resolve(layer, page)
            if (frame != layer.box) {
                pinned[layer.id] = layer.copy(box = frame, autoFrame = false)
            }
            copies += layer.copy(
                id = newId("tx"),
                regionId = null,
                bubbleId = null,
                box = BoxMath.translate(frame, dx, dy),
                autoFrame = false,
                maskBox = null,
                bubbleBox = null,
                cleanupBoxes = emptyList(),
                // A copy is not tied to the original's balloon, so it is an
                // ordinary auto-fit box that may be cropped again.
                typography = layer.typography.copy(bubbleApplied = false),
            )
        }
        val updated = page.copy(
            text = page.text.map { pinned[it.id] ?: it } + copies,
        )
        return updated to copies.map { it.id }
    }

    /** Removes layers; the returned page is the same instance when nothing matches. */
    fun delete(page: Page, ids: Set<String>): Page {
        if (ids.isEmpty() || page.text.none { it.id in ids }) return page
        return page.copy(text = page.text.filterNot { it.id in ids })
    }

    private fun update(page: Page, layerId: String, transform: (TextLayer) -> TextLayer): Page {
        if (page.text.none { it.id == layerId }) return page
        return replace(page, page.text.first { it.id == layerId }.let(transform))
    }

    private fun replace(page: Page, layer: TextLayer): Page =
        page.copy(text = page.text.map { if (it.id == layer.id) layer else it })
}
