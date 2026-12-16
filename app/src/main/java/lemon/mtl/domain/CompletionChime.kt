package lemon.mtl.domain

/**
 * Whether a finished job should play the completion chime (1.424).
 *
 * A job of five seconds or less that finishes while the app is on screen stays
 * quiet: the user is already looking at it and just saw the activity row turn
 * done. Background finishes chime because the user may be away, longer jobs
 * chime as before, and every failure chimes whatever its duration.
 */
object CompletionChime {

    const val SHORT_JOB_MS = 5_000L

    fun shouldPlay(visible: Boolean, elapsedMs: Long, failed: Boolean = false): Boolean =
        failed || !visible || elapsedMs > SHORT_JOB_MS
}
