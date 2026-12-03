package lemon.mtl.domain

import kotlin.math.ceil
import kotlin.math.floor

/**
 * The minimum-font-size stepper.
 *
 * A tap moves four points from the size on screen, and lands on a whole number:
 * an auto-fit size can be fractional (25.5 after a resize), and stepping it to
 * 29.5 would leave a number no one asked for. The step rounds away from the
 * current size, so 25.5 -> 30 and 25.5 -> 21.
 */
object FontSteps {
    const val STEP = 4f

    /** The range the per-layer floor is kept in, the same as the controls. */
    const val MAX = 300f

    fun up(from: Float): Float = ceil(from + STEP).coerceIn(0f, MAX)

    fun down(from: Float): Float = floor(from - STEP).coerceIn(0f, MAX)
}
