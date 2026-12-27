package lemon.mtl.ai

/**
 * Whether a failed provider call is worth another attempt.
 *
 * The network is the reason almost every chunk that dies dies: a connection
 * closed mid-answer, a read that timed out, a phone that changed network. A
 * 429 or a 5xx is the provider asking for a moment, and answers the same way.
 * Everything else - a 400, a 401, a 404 - fails identically three times, so it
 * goes straight to the report instead of costing another minute.
 */
internal fun isTransientTranslationFailure(error: Throwable): Boolean {
    if (error is java.io.IOException) return true
    val code = error.message?.trim()?.takeWhile { it.isDigit() }?.toIntOrNull()
        ?: return false
    return code == 408 || code == 429 || code in 500..599
}

/**
 * A failure that is about the provider, not the page: a wrong key, a missing
 * model or a forbidden request fails every page the same way. Skipping single
 * pages would only send the same request again and again, so with *Skip failed
 * pages* on the run gives translation up for the rest of the run (1.566); with
 * the switch off it stops the run.
 */
internal fun isProviderWideTranslationFailure(error: Throwable): Boolean {
    val code = error.message?.trim()?.takeWhile { it.isDigit() }?.toIntOrNull()
        ?: return false
    return code == 401 || code == 403 || code == 404
}
