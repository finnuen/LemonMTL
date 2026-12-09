package lemon.mtl.data

import java.io.File

/**
 * Copies the guidance files [target] lacks from [source] (1.230).
 *
 * A file is written to `<name>.txt.part` and renamed into place, so a failed or
 * interrupted copy never leaves a half profile under a real name. A failure is
 * retried [attempts] times with a short pause; the names that still could not
 * be copied are returned, so the profiles window can report them and the next
 * launch can try again. A name already present in [target] is left alone: the
 * public copy is the live one.
 */
object InstructionCopy {

    private const val PART = ".part"
    private const val RETRY_DELAY_MS = 200L

    fun copyMissing(source: File, target: File, attempts: Int = 2): List<String> {
        if (!source.isDirectory) return emptyList()
        val files = source.listFiles()
            ?.filter { it.isFile && it.extension.equals("txt", ignoreCase = true) }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
        if (files.isEmpty()) return emptyList()
        if (!target.isDirectory && !target.mkdirs()) {
            // The folder cannot be made; every file is pending.
            return files.map { it.name }
        }
        val pending = ArrayList<String>()
        for (file in files) {
            val destination = File(target, file.name)
            if (destination.exists()) continue
            val part = File(target, file.name + PART)
            var copied = false
            var attempt = 0
            while (!copied && attempt < attempts) {
                attempt++
                copied = runCatching {
                    file.copyTo(part, overwrite = true)
                    part.renameTo(destination)
                }.getOrDefault(false) && destination.exists()
                if (!copied) {
                    runCatching { part.delete() }
                    if (attempt < attempts) Thread.sleep(RETRY_DELAY_MS)
                }
            }
            if (!copied) pending += file.name
        }
        // A .part left by a crash is not a profile; clear the strays.
        target.listFiles()
            ?.filter { it.name.endsWith(PART) }
            ?.forEach { runCatching { it.delete() } }
        return pending
    }
}
