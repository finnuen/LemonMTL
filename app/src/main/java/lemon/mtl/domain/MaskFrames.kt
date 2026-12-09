package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.TextLayer

/**
 * The frames a page-level mask trim keeps (1.226).
 *
 * The stored mask is built from the boxes detection or masking saw, and it
 * outlives them: a crop shrinks a layer's frame to its translation, so trimming
 * the mask to the current boxes drops the source ink outside the crop. A
 * layer's [TextLayer.maskBox] is the frame the mask was built from; the trim
 * keeps it as well as the current frame. A layer with no frame recorded (a
 * scene from before 1.226) falls back to its current box. A deleted layer is
 * gone from the list, so its area is still dropped.
 */
fun maskFrames(page: Page): List<Box> =
    page.text.flatMap { layer -> listOfNotNull(layer.box, layer.maskBox) }.distinct()
