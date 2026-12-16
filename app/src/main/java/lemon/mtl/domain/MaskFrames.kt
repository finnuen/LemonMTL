package lemon.mtl.domain

import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.TextLayer

/**
 * The tight box detection or masking used for a layer, hidden from the canvas.
 *
 * The visible [TextLayer.box] can be resized to a balloon or cropped to its
 * translation; [TextLayer.maskBox] keeps the detector box those stages read.
 * Masking, inpainting and OCR use this box so the visible bubble box cannot
 * move their crops. A layer with no recorded box (a hand-drawn box or a scene
 * from before 1.226) falls back to its current box.
 */
val TextLayer.detectionBox: Box
    get() = maskBox ?: box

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
