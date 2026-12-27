package lemon.mtl.domain

import lemon.mtl.model.Stage

/**
 * Counts consecutive failed pages per stage for one run (1.566).
 *
 * Reaching [limit] gives that stage up for the rest of the run instead of
 * stopping it; a successful page resets that stage's streak. A provider-wide
 * translation failure can give a stage up immediately through [giveUp].
 * Thread-safe because pipeline callbacks and the view model both touch it.
 */
class StageFailureTracker(private val limit: Int = DEFAULT_LIMIT) {

    private val failures = HashMap<Stage, Int>()
    private val givenUp = LinkedHashSet<Stage>()

    /** Records a failed page for [stage]; true once the stage is given up. */
    @Synchronized
    fun failed(stage: Stage): Boolean {
        if (stage in givenUp) return true
        val next = (failures[stage] ?: 0) + 1
        failures[stage] = next
        if (next >= limit) {
            givenUp += stage
            return true
        }
        return false
    }

    /** A page completed [stage]: its failure streak starts over. */
    @Synchronized
    fun succeeded(stage: Stage) {
        failures.remove(stage)
    }

    /** Gives [stage] up now, for a failure known to repeat on every page; true when newly skipped. */
    @Synchronized
    fun giveUp(stage: Stage): Boolean = givenUp.add(stage)

    @Synchronized
    fun isSkipped(stage: Stage): Boolean = stage in givenUp

    @Synchronized
    fun skipped(): Set<Stage> = givenUp.toSet()

    /** Clears every streak and given-up stage, for a Resume (1.566). */
    @Synchronized
    fun reset() {
        failures.clear()
        givenUp.clear()
    }

    companion object {
        const val DEFAULT_LIMIT = 3
    }
}
