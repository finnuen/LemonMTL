package lemon.mtl.ai

import kotlin.math.max
import kotlin.math.min

/**
 * The crops the layout model runs on: one whole-page pass plus a grid of
 * overlapping tiles for a page too large to see one model pixel per page pixel.
 *
 * The whole-page pass is the only `full` one. A tile that happens to start at
 * `(0, 0)` is still a tile: treating it as the full pass let its clipped
 * bubbles/panels into the full-page set and dropped its finer text masks.
 */
internal data class TilePass(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val full: Boolean = false,
)

internal object LayoutTiling {

    /** Pages smaller than this are run whole; tiling adds nothing. */
    const val TILE_TRIGGER = 900

    /** A tile aims at this many page pixels per model pixel (528/700 ~ 0.75). */
    const val TARGET_TILE = 700

    /** Six tiles plus the whole page is the ceiling: seven inferences. */
    const val MAX_TILES = 6

    fun passes(width: Int, height: Int): List<TilePass> {
        val full = TilePass(0, 0, width, height, full = true)
        if (max(width, height) < TILE_TRIGGER) return listOf(full)

        var columns = (width / TARGET_TILE).let { if (it * TARGET_TILE < width) it + 1 else it }
            .coerceIn(1, 3)
        var rows = (height / TARGET_TILE).let { if (it * TARGET_TILE < height) it + 1 else it }
            .coerceIn(1, 3)
        while (columns * rows > MAX_TILES) {
            if (rows > columns) rows-- else columns--
        }
        if (columns * rows <= 1) return listOf(full)

        val overlapX = width / 10
        val overlapY = height / 10
        val tileWidth = min(width, width / columns + overlapX)
        val tileHeight = min(height, height / rows + overlapY)
        val xs = (0 until columns).map { index ->
            if (index == columns - 1) width - tileWidth else index * (width - tileWidth) / (columns - 1)
        }.distinct()
        val ys = (0 until rows).map { index ->
            if (index == rows - 1) height - tileHeight else index * (height - tileHeight) / (rows - 1)
        }.distinct()
        val passes = ArrayList<TilePass>()
        passes += full
        for (y in ys) for (x in xs) passes += TilePass(x, y, tileWidth, tileHeight)
        return passes
    }
}
