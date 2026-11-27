package lemon.mtl.ai

/** How many CPU threads the TFLite interpreters may use. */
enum class ThreadMode { HIGH, MEDIUM, LOW, OFF }

/**
 * Thread counts for the on-device models.
 *
 * Mobile inference stops scaling past a handful of threads, and phones with
 * big.LITTLE cores can even slow down when every little core joins in, so the
 * high setting is capped. The labels carry the real number for this device, so
 * "High · 6 cores" on an eight-core phone and "High · 4 cores" on a quad are
 * not a surprise.
 */
object Threading {

    const val MAX_THREADS = 6

    val cores: Int get() = Runtime.getRuntime().availableProcessors()

    fun threadsFor(mode: ThreadMode, cores: Int = this.cores): Int {
        val cap = cores.coerceIn(1, MAX_THREADS)
        return when (mode) {
            ThreadMode.HIGH -> cap
            // Round two thirds, never below 2 unless the device cannot do it.
            ThreadMode.MEDIUM -> maxOf(2, (cap * 2 + 1) / 3).coerceAtMost(cap)
            ThreadMode.LOW -> maxOf(2, cap / 3).coerceAtMost(cap)
            ThreadMode.OFF -> 1
        }
    }

    fun label(mode: ThreadMode, cores: Int = this.cores): String {
        val count = threadsFor(mode, cores)
        val unit = if (count == 1) "core" else "cores"
        return when (mode) {
            ThreadMode.HIGH -> "High · $count $unit"
            ThreadMode.MEDIUM -> "Medium · $count $unit"
            ThreadMode.LOW -> "Low · $count $unit"
            ThreadMode.OFF -> "Off · 1 core"
        }
    }
}
