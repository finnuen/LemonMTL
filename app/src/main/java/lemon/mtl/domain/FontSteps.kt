package lemon.mtl.domain

import kotlin.math.roundToInt

/**
 * The font-size stepper.
 *
 * A resize snaps the drawn size to a whole point, so a step is a whole number
 * of points from the current integer size. A tap moves **one** point (1.307):
 * four made the tap and its 100 ms repeat disagree, since the same button then
 * jumped four and then crawled one. The step is still a parameter, so a caller
 * that wants a coarse move can name one.
 */
object FontSteps {
    const val STEP = 1
    const val MAX = 300

    fun up(from: Float, step: Int = STEP): Float =
        (from.roundToInt() + step).coerceIn(0, MAX).toFloat()

    fun down(from: Float, step: Int = STEP): Float =
        (from.roundToInt() - step).coerceIn(0, MAX).toFloat()
}
