package lemon.mtl.export

/** The smallest and largest prefix width Settings → Pipeline offers. */
const val MIN_EXPORT_DIGITS = 1
const val MAX_EXPORT_DIGITS = 4

/** The prefix width while the original page name is still in the file name. */
const val DEFAULT_EXPORT_DIGITS = 3

/**
 * The width of the number an export writes before the page name.
 *
 * The chosen width belongs to the page-order names: with the original name
 * kept, the prefix stays three digits. Clamping here as well as in the setting
 * keeps a hand-edited preference from producing a 100-character file name.
 */
fun exportDigits(removeOriginalName: Boolean, chosen: Int): Int =
    if (removeOriginalName) {
        chosen.coerceIn(MIN_EXPORT_DIGITS, MAX_EXPORT_DIGITS)
    } else {
        DEFAULT_EXPORT_DIGITS
    }

/**
 * The file name one rendered page gets inside an export: `001_Chapter 1.jpg`,
 * or `001.jpg` when Settings → Pipeline drops the original name. The number is
 * the page's place in the export, so a selection or a moved page renumbers in
 * the order the file is written; [digits] sets how wide the number is padded.
 */
fun exportImageName(
    index: Int,
    label: String,
    extension: String,
    keepOriginalName: Boolean,
    digits: Int = DEFAULT_EXPORT_DIGITS,
): String {
    val width = digits.coerceIn(MIN_EXPORT_DIGITS, MAX_EXPORT_DIGITS)
    val number = (index + 1).toString().padStart(width, '0')
    return if (keepOriginalName) {
        "${number}_${safeExportLabel(label)}.$extension"
    } else {
        "$number.$extension"
    }
}

/**
 * A page name with the characters Windows and Android refuse replaced, and a
 * blank one named `page`. A trailing dot is dropped: a file system reads it as
 * part of the extension.
 */
fun safeExportLabel(label: String): String {
    val trimmed = label.trim().trimEnd('.')
    val cleaned = trimmed.map { if (it in "<>:\"/\\|?*") '_' else it }.joinToString("")
    return cleaned.ifBlank { "page" }
}
