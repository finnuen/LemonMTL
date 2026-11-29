package lemon.mtl.domain

import lemon.mtl.model.Box

/**
 * Indices of text boxes that are essentially the union of two or more smaller
 * boxes.
 *
 * The layout detector sometimes reports "sentence 1 + sentence 2" as one text
 * instance on a pass that sees the whole group, next to the two instances that
 * are the real lines, so the page gets three boxes where it should have two. A
 * box is treated as that union when at least two smaller boxes sit almost
 * entirely inside it and, together, fill it: a big box that merely contains two
 * small ones in its corners is not the same thing and is kept.
 */
fun unionBoxIndices(boxes: List<Box>): Set<Int> {
    if (boxes.size < 3) return emptySet()
    val dropped = HashSet<Int>()
    for ((index, box) in boxes.withIndex()) {
        val area = box.width * box.height
        if (area <= 0f) continue
        val contained = boxes.indices.filter { other ->
            val inner = boxes[other]
            val innerArea = inner.width * inner.height
            // 90 %, not 95: the union box is drawn a few pixels tighter than
            // the pieces on one side (a real 18.jpg case sat at 94 %), and a
            // threshold that strict let the union survive.
            innerArea < area * 0.9f && containment(box, inner) >= 0.9f
        }
        if (contained.size < 2) continue
        var union: Box? = null
        for (other in contained) {
            union = union?.union(boxes[other]) ?: boxes[other]
        }
        val unionArea = union!!.width * union.height
        if (unionArea >= area * 0.75f) dropped += index
    }
    return dropped
}

/** The share of the smaller box that lies inside the larger one. */
private fun containment(outer: Box, inner: Box): Float {
    val left = maxOf(outer.left, inner.left)
    val top = maxOf(outer.top, inner.top)
    val right = minOf(outer.right, inner.right)
    val bottom = minOf(outer.bottom, inner.bottom)
    val intersection = maxOf(0f, right - left) * maxOf(0f, bottom - top)
    val area = inner.width * inner.height
    return if (area <= 0f) 0f else intersection / area
}
