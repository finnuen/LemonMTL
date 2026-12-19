package lemon.mtl.domain

/**
 * A transient banner notice. Each emission is a fresh object, so reissuing the
 * same text restarts its timer and a timeout compares identity, not text
 * (1.471).
 */
class Notice(val text: String)

/** Which notice field the banner on screen came from (1.471). */
enum class BannerSource { MESSAGE, ERROR }

/**
 * One banner on screen. Identity distinguishes a replacement notice, even
 * when the replacement carries the same text.
 */
class Banner(val notice: Notice, val source: BannerSource) {
    val text: String get() = notice.text
}

/**
 * What the app's single banner is showing, plus the latest notice each field
 * sent. Keeping those identities here lets a tap dismiss the notices this
 * banner knows about without touching one that arrived later (1.472). All
 * transitions return a new state and are JVM-tested; [LemonApp] only applies
 * them to Compose state.
 */
data class BannerState(
    val shown: Banner? = null,
    val latestMessage: Notice? = null,
    val latestError: Notice? = null,
) {
    /** Shows a fresh banner; replacing the old one gives it a new identity. */
    fun show(notice: Notice, source: BannerSource): BannerState {
        val withLatest = when (source) {
            BannerSource.MESSAGE -> copy(latestMessage = notice)
            BannerSource.ERROR -> copy(latestError = notice)
        }
        return withLatest.copy(shown = Banner(notice, source))
    }

    /** A field becoming null clears only its own banner and latest notice. */
    fun fieldCleared(source: BannerSource): BannerState = when (source) {
        BannerSource.MESSAGE -> {
            if (shown?.source != BannerSource.MESSAGE && latestMessage == null) {
                this
            } else {
                copy(
                    shown = if (shown?.source == BannerSource.MESSAGE) null else shown,
                    latestMessage = null,
                )
            }
        }
        BannerSource.ERROR -> {
            if (shown?.source != BannerSource.ERROR && latestError == null) {
                this
            } else {
                copy(
                    shown = if (shown?.source == BannerSource.ERROR) null else shown,
                    latestError = null,
                )
            }
        }
    }

    /** A timeout closes only the exact banner it was started for. */
    fun timeout(banner: Banner): BannerState =
        if (shown === banner) copy(shown = null) else this

    /** Clears the visible banner; latest notices stay for the tap's compare-and-clear. */
    fun dismiss(): BannerState = copy(shown = null)
}

/**
 * Compare-and-clear for a notice slot: clears only when [current] is the exact
 * [expected] object. A null expected clears only a current null, so a newer
 * notice that arrived after a tap or timeout survives (1.471).
 */
fun <T : Any> clearIfSame(current: T?, expected: T?): T? =
    if (current === expected) null else current
