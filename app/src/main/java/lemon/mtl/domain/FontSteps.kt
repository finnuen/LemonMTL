package lemon.mtl.domain

import kotlin.math.roundToInt

/**
 * The font-size stepper.
 *
 * A resize snaps the drawn size to a whole point, so a step is simply four
 * points from the current integer size. The old version rounded away from a
 * fractional size; that is no longer needed and made an integer 24 step to 29
 * instead of 28.
 */
object FontSteps {
    const val STEP = 4
    const val MAX = 300

    fun up(from: Float, step: Int = STEP): Float =
        (from.roundToInt() + step).coerceIn(0, MAX).toFloat()

    fun down(from: Float, step: Int = STEP): Float =
        (from.roundToInt() - step).coerceIn(0, MAX).toFloat()
}
