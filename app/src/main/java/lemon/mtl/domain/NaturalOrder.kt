package lemon.mtl.domain

/**
 * The order names read in, for a list that is a chapter or a library rather
 * than a date: case-insensitive, with an embedded number compared by value, so
 * "Chapter 2" precedes "Chapter 10" where a plain string compare gets it
 * backwards.
 *
 * One implementation for the project list, an archive import and the pages
 * drawer's *Sort by name* (1.337). There were three copies, and a page order
 * that disagrees with the project list is a difference nobody can see.
 */
object NaturalOrder {

    fun key(name: String): String {
        val out = StringBuilder()
        val digits = StringBuilder()
        fun flush() {
            if (digits.isEmpty()) return
            out.append(digits.toString().padStart(8, '0'))
            digits.setLength(0)
        }
        for (char in name.lowercase()) {
            if (char.isDigit()) {
                digits.append(char)
            } else {
                flush()
                out.append(char)
            }
        }
        flush()
        return out.toString()
    }
}
