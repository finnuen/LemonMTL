package lemon.mtl.domain

import java.io.File

/** Lock key prefix for a folder path; rows that move or delete folders publish these (1.540). */
const val FOLDER_LOCK_PREFIX = "folder:"

/**
 * Folder path lock keys for [files], normalized absolute paths so `.`/`..`
 * compare equal without touching the filesystem (1.540, 1.545). App paths come
 * from one storage root, so symlink aliases are not expected.
 */
fun folderLockKeysFor(files: Collection<File>): Set<String> =
    files.mapTo(HashSet()) { FOLDER_LOCK_PREFIX + normalizedPath(it) }

/** Lexically normalized absolute path; no filesystem IO on the caller thread. */
private fun normalizedPath(file: File): String =
    runCatching { file.toPath().toAbsolutePath().normalize().toString() }
        .getOrElse { file.absolutePath }

/**
 * True when two lock keys collide: they are equal, or both are folder locks for
 * the same path or a folder and one of its descendants. Ancestor matching lets
 * a locked trashed/archived group folder cover the child project folders inside
 * it (1.540). Path-boundary aware, so `/a/b` does not match `/a/bc`.
 */
fun lockKeysOverlap(a: String, b: String): Boolean {
    if (a == b) return true
    if (!a.startsWith(FOLDER_LOCK_PREFIX) || !b.startsWith(FOLDER_LOCK_PREFIX)) return false
    val pa = a.removePrefix(FOLDER_LOCK_PREFIX).trimEnd(File.separatorChar)
    val pb = b.removePrefix(FOLDER_LOCK_PREFIX).trimEnd(File.separatorChar)
    if (pa.isEmpty() || pb.isEmpty()) return false
    return pa.startsWith(pb + File.separator) || pb.startsWith(pa + File.separator)
}

/** The display name of a folder lock key: the folder's own name, or the bin name for trash roots. */
fun folderLockDisplayName(key: String): String {
    val path = key.removePrefix(FOLDER_LOCK_PREFIX)
    val parts = path.split(File.separatorChar).filter { it.isNotEmpty() }
    if (parts.size >= 2 && parts[parts.size - 2].equals("Trash", ignoreCase = true)) {
        return when {
            parts.last().equals("Projects", ignoreCase = true) -> "Recycle bin"
            parts.last().equals("Instructions", ignoreCase = true) -> "guidance Recycle bin"
            else -> parts.last()
        }
    }
    return File(path).name
}
