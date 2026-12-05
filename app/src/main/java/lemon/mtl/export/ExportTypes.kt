package lemon.mtl.export

/** What an export produces. */
enum class ExportFormat(val label: String, val detail: String, val folder: String) {
    IMAGES("Images", "One image per page, numbered like koharu's.", "Images"),
    CBZ(
        "Comic archive",
        "A single .cbz holding the rendered pages in order. You can simply rename the file to .zip " +
            "if you need it to be .zip.",
        "Comic Archive",
    ),
    KOHARU(
        "Koharu desktop",
        "A .khr project for koharu desktop 0.84.0 or newer. Text box placement may differ slightly. " +
            "PAGE LAYER AND CLEANUP LAYER WILL BE MERGED WHEN EXPORTED AS .KHR, DON'T USE IT AS BACKUP.",
        "Koharu desktop",
    ),
    ZIP(
        "Lemon MTL project",
        "A .zip of this app's own project: scene, artwork, cleanup and masks.",
        "Lemon MTL project",
    ),
    CSV(
        "OCR texts",
        "Source and translation per bubble as UTF-8 .csv, with the translation instructions above the header.",
        "OCR texts",
    );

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
