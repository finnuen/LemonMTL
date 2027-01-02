package lemon.mtl.model

/**
 * The point a font-size change scales a text box around (Settings -> Fonts).
 * Center keeps the middle still; the edge choices keep that edge (and the
 * middle of the other axis) fixed so a box near a page edge grows inward.
 */
enum class FontSizePivot(val label: String) {
    CENTER("Center"),
    TOP("Top"),
    BOTTOM("Bottom"),
    LEFT("Left"),
    RIGHT("Right"),
}
