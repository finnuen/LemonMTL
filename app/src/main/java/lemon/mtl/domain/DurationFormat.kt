package lemon.mtl.domain

import kotlin.math.ceil

/**
 * A run duration as words: `1 hour 2 minutes 5 seconds`. Zero units are
 * left out so a pause or a short job never reads `0 hours 3 minutes`.
 * With [comma] the parts are separated by `, ` instead of a space, as the
 * About timing summary shows them.
 */
fun formatDuration(
    ms: Long,
    comma: Boolean = false,
    roundUpSeconds: Boolean = false,
): String {
    val total = if (roundUpSeconds) {
        (ms.coerceAtLeast(0) + 999) / 1000
    } else {
        ms.coerceAtLeast(0) / 1000
    }
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    val parts = ArrayList<String>(3)
    if (hours > 0) parts += pluralize(hours.toInt(), "hour")
    if (minutes > 0) parts += pluralize(minutes.toInt(), "minute")
    if (seconds > 0 || parts.isEmpty()) parts += pluralize(seconds.toInt(), "second")
    return parts.joinToString(if (comma) ", " else " ")
}

/** `H:MM:SS`, the clock form the run timing summary prints beside each stage. */
fun formatHms(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return "%d:%02d:%02d".format(hours, minutes, seconds)
}

/**
 * Estimated time left for a run at [progress] (0..1) after [activeMs] of
 * active work. Null until there is enough progress to make a useful estimate;
 * a paused run keeps its last active time and has no live estimate of its own
 * until it runs again.
 */
fun estimateRemainingMs(activeMs: Long, progress: Float): Long? {
    if (activeMs <= 0L) return null
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0.01f || p >= 1f) return null
    val remaining = (activeMs.toDouble() * (1.0 - p) / p).toLong()
    return if (remaining <= 0L) null else remaining
}

/** Rounds [ms] up to a whole second for an ETA line, at least one second. */
fun etaSeconds(ms: Long): Long = ceil(ms.coerceAtLeast(1L) / 1000.0).toLong()