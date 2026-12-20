package lemon.mtl.export

/** What an export produces. */
enum class ExportFormat(val label: String, val detail: String, val folder: String) {
    IMAGES(
        "Images",
        "One image per page, written in page order. The chosen image format and quality apply; " +
            "**Settings → Pipeline** controls the page number width and whether the original page " +
            "name is kept.",
        "Images",
    ),
    CBZ(
        "Comic archive",
        "A single **.cbz** file for comic readers, holding the rendered pages in page order. " +
            "**Settings → Pipeline** can write it as a **.zip** instead.",
        "Comic Archive",
    ),
    KOHARU(
        "Koharu desktop",
        "A **.khr** project for koharu desktop 0.84.0 or newer. Text box placement and line " +
            "wrapping may shift slightly in koharu. " +
            "PAGE LAYER AND CLEANUP LAYER WILL BE MERGED WHEN EXPORTED AS .KHR, DON'T USE IT AS BACKUP.",
        "Koharu desktop",
    ),
    ZIP(
        "Lemon MTL project",
        "A **.zip** copy of this app's own project: scene, artwork, cleanup overlays and masks. " +
            "Import it to restore this project; it is the lossless backup format.",
        "Lemon MTL project",
    ),
    CSV(
        "OCR texts",
        "Source and translation for each text box as a UTF-8 **.csv** sheet, with the translation " +
            "instructions above the header. Edit the **translation** column and import the sheet " +
            "back to apply the answers. Do not alter the group, project or CSV file name, or import " +
            "might fail. The **translated** suffix the chatbot adds before **.csv** is correct.",
        "OCR texts",
    );

    /**
     * The sheet's name for this format. Comic archive says so when Settings →
     * Pipeline writes it as a .zip, because the file the user gets is a .zip.
     */
    fun title(archiveAsZip: Boolean = false): String =
        if (this == CBZ && archiveAsZip) "Comic archive (ZIP)" else label

    /** The sheet's explanation, kept in step with [title]. */
    fun description(archiveAsZip: Boolean = false): String = when {
        this == CBZ && archiveAsZip ->
            "A single **.zip** holding the rendered pages in page order, for software that " +
                "only opens **.zip**. The pages are the same as in a Comic archive."
        else -> detail
    }

    companion object {
        /** The stored name, or Images when the preference holds an unknown one. */
        fun of(name: String?): ExportFormat = entries.firstOrNull { it.name == name } ?: IMAGES
    }
}

/** The file format for per-page images and the images inside a CBZ. */
enum class ExportImageFormat(val label: String, val extension: String, val mime: String) {
    PNG("PNG", "png", "image/png"),
    JPEG("JPEG", "jpg", "image/jpeg"),
    WEBP("WebP", "webp", "image/webp");

    companion object {
        fun of(name: String?): ExportImageFormat = entries.firstOrNull { it.name == name } ?: PNG
    }
}

/**
 * The lowest JPEG/WebP quality on offer (1.186). Below about five percent the
 * page is unreadable mush, so the field stops there instead of at one - an
 * install that saved a lower value reads back as this one.
 */
const val MIN_EXPORT_QUALITY = 5

/** Which pages an export covers. */
enum class ExportScope(val label: String) {
    CURRENT_PAGE("Current page"),
    SELECTED_PAGES("Selected pages"),
    ALL_PAGES("All pages"),
}

/** Result of one export, shown in the activity card and the banner. */
data class ExportSummary(
    val count: Int,
    val destination: String,
    val files: List<String>,
)
