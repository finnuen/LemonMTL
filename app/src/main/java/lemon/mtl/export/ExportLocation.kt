package lemon.mtl.export

/**
 * Where exports land.
 *
 * With no folder chosen, everything goes under `Lemon MTL/Exports/` in phone
 * storage, one folder per format, so the app's own tree holds both projects and
 * what came out of them:
 *
 * ```
 * Lemon MTL/Exports/Images/<project>/001_01.png
 * Lemon MTL/Exports/Images/<group>/<project>/001_01.png
 * Lemon MTL/Exports/Comic Archive/<project>.cbz
 * Lemon MTL/Exports/Comic Archive/<group>/<project>.cbz
 * Lemon MTL/Exports/Koharu desktop/<project>.khr
 * Lemon MTL/Exports/Lemon MTL project/<project>.zip
 * Lemon MTL/Exports/OCR texts/<project>.csv   (<group>/<group> -- <project>.csv in a group)
 * ```
 *
 * A project in a group lands under the group's folder, the same shape it is
 * stored in. A folder chosen in the sheet is a persisted SAF tree and receives
 * the same shape inside it, so the rule is one rule wherever the files go.
 *
 * The label is worked out from the URI's text rather than `android.net.Uri`, so
 * it is pure and can be unit-tested.
 */
object ExportLocation {

    const val DEFAULT_LABEL = "Lemon MTL / Exports"
    const val FALLBACK_LABEL = "Selected folder"

    /**
     * What the sheet shows under *Save location*: the default tree, or the
     * chosen folder, followed by the format's own folder and - when the export
     * is a project that lives in a group - the group's folder. A group export
     * passes no group: its projects already carry it in their own paths, so
     * naming it here would read as a second nesting.
     */
    fun label(treeUri: String, format: ExportFormat? = null, group: String? = null): String {
        val base = if (treeUri.isBlank()) DEFAULT_LABEL else treeLabel(treeUri)
        val formatPart = if (format == null) "" else " / ${format.folder}"
        val groupPart = if (group.isNullOrBlank()) "" else " / $group"
        return base + formatPart + groupPart
    }

    /** The whole destination, for the activity card and the completion banner. */
    fun describe(
        treeUri: String,
        format: ExportFormat,
        projectName: String,
        group: String? = null,
    ): String {
        val prefix = if (group.isNullOrBlank()) "" else "$group / "
        return "${label(treeUri, format)} / $prefix$projectName"
    }

    private fun treeLabel(treeUri: String): String {
        val raw: String = treeUri.substringAfterLast("/tree/", treeUri).substringBefore('/')
        if (raw.isEmpty()) return FALLBACK_LABEL
        val decoded: String = decode(raw)
        val path: String = decoded.substringAfter(':', decoded)
        val spaced: String = path.replace("/", " / ")
        return if (spaced.isBlank()) FALLBACK_LABEL else spaced
    }

    private fun decode(value: String): String = try {
        java.net.URLDecoder.decode(value, "UTF-8")
    } catch (error: Exception) {
        value
    }
}
