package lemon.mtl.export

/**
 * The file name one rendered page gets inside an export: `0001_Chapter 1.jpg`,
 * or `0001.jpg` when Settings → Pipeline drops the original name. The number is
 * the page's place in the export, so a selection or a moved page renumbers in
 * the order the file is written.
 */
fun exportImageName(
    index: Int,
    label: String,
    extension: String,
    keepOriginalName: Boolean,
): String {
    val number = (index + 1).toString().padStart(4, '0')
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
