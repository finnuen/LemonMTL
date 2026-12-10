package lemon.mtl.domain

/**
 * Where a scroll thumb sits on its track, in pixels.
 *
 * The drawing lives in `ui/components/ScrollIndicator.kt`; this is only the
 * geometry, kept free of Compose types so it can be checked on the JVM (1.241).
 */
data class ScrollThumb(val top: Float, val length: Float)

/**
 * The thumb for a scrolling column: [viewport] and [content] heights in pixels
 * with the current [value]. Null when the content fits, where a bar would only
 * say there is nothing to scroll.
 */
fun scrollThumb(
    track: Float,
    viewport: Int,
    content: Int,
    value: Int,
    minLength: Float,
): ScrollThumb? {
    if (track <= 0f || viewport <= 0 || content <= viewport) return null
    val max = content - viewport
    val length = (track * (viewport.toFloat() / content))
        .coerceIn(minLength.coerceAtMost(track), track)
    val top = (track - length) * (value.toFloat() / max).coerceIn(0f, 1f)
    return ScrollThumb(top, length)
}

/**
 * The same for a lazy list: the visible entry count sizes the thumb and the
 * first visible entry places it, which is close enough for a hint and costs no
 * layout pass of its own.
 */
fun scrollThumbForItems(
    track: Float,
    total: Int,
    visible: Int,
    first: Int,
    minLength: Float,
): ScrollThumb? {
    if (track <= 0f || total <= 0 || visible <= 0 || visible >= total) return null
    val length = (track * (visible.toFloat() / total))
        .coerceIn(minLength.coerceAtMost(track), track)
    val lastFirst = (total - visible).coerceAtLeast(1)
    val top = (track - length) * (first.toFloat() / lastFirst).coerceIn(0f, 1f)
    return ScrollThumb(top, length)
}
