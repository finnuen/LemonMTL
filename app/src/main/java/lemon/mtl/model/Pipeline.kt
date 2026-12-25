package lemon.mtl.model

/**
 * The stages, in the order a run works through them: find the boxes, build the
 * mask, fill the artwork, read the letters, translate them. The number a stage
 * shows in the run sheet and the run bar is its place here, so the list, the
 * sheet and the pipeline cannot disagree.
 */
enum class Stage(val label: String, val description: String) {
    DETECTION("Detection", "Find text boxes on the page and build the first mask for inpainting."),
    MASKING(
        "Masking",
        "Redraw the text mask with the selected masking model; with **From the detector** the " +
            "mask detection wrote is kept.",
    ),
    INPAINTING("Inpainting", "Repaint the artwork under the masked lettering."),
    OCR("OCR", "Read the source text inside each text box."),
    TRANSLATION("Translation", "Translate the source text into the project's target language."),
}

enum class Scope(val label: String, val description: String) {
    PAGE("Current page", "Process only the page open on the canvas."),
    SELECTED_TEXT("Selected text box", "Process only the text boxes selected on the page."),
    SELECTED_PAGES("Selected pages", "Process the pages ticked in the pages drawer."),
    PROJECT("Entire project", "Process every page in this project."),
}

enum class ActivityState { RUNNING, QUEUED, PAUSED, DONE, FAILED, STOPPED }

data class ActivityEntry(
    val id: String,
    val title: String,
    val detail: String = "",
    val state: ActivityState = ActivityState.RUNNING,
    val progress: Float = 0f,
    val startedAt: Long = System.currentTimeMillis(),
    val durationMs: Long = 0L,
    /** Active (not paused or queued) time accumulated before the current segment. */
    val activeMs: Long = 0L,
    /** When the current running segment began; 0 when not running. */
    val activeSince: Long = 0L,
    /** When the entry reached a terminal state; 0 while it is live. */
    val finishedAt: Long = 0L,
    /** A run: the strip offers Pause next to Stop. Downloads are not pausable. */
    val pausable: Boolean = false,
    /** The strip offers Stop. A font download has no handle to cancel. */
    val stoppable: Boolean = true,
    /**
     * Folder keys the job is using while it runs (1.536): `project:<id>` and
     * `group:<name>`. A list action refuses only when its target folder is one
     * of these while the row is RUNNING or QUEUED, so a job on project A never
     * freezes project B.
     */
    val locks: Set<String> = emptySet(),
    /**
     * The strip offers `Undo` while this entry is still up (1.530).
     *
     * Only a list action whose inverse already exists carries one: a folder
     * moved to the Recycle bin or to Archived, or a project moved into another
     * group. That reuses the same restore path the bin and the archive use, so
     * a one-step undo can never replay a stale scene the way a snapshot would.
     * One slot, consumed once - after it, the bin or the archive is the way
     * back, as before.
     */
    val undoable: Boolean = false,
) {
    /** Active running time as of [now], for ETA and the finished duration. */
    fun activeElapsed(now: Long = System.currentTimeMillis()): Long {
        val current = if (state == ActivityState.RUNNING && activeSince > 0L) {
            (now - activeSince).coerceAtLeast(0L)
        } else {
            0L
        }
        return activeMs + current
    }
}

/** Languages offered in Settings and the Output row, mirroring koharu's list. */
object Languages {
    // Both dropdowns list languages A -> Z; the menu itself keeps this order.
    val TARGETS = listOf(
        "English", "Simplified Chinese", "Traditional Chinese", "Japanese", "Korean",
        "French", "German", "Spanish", "Portuguese (Brazil)", "Portuguese (Portugal)",
        "Italian", "Russian", "Ukrainian", "Polish", "Czech", "Dutch", "Turkish",
        "Arabic", "Hebrew", "Persian", "Hindi", "Bengali", "Tamil", "Telugu",
        "Marathi", "Gujarati", "Urdu", "Thai", "Vietnamese", "Indonesian",
        "Malay", "Filipino", "Burmese", "Khmer", "Mongolian", "Kazakh", "Tibetan",
        "Belarusian", "Bulgarian", "Hungarian", "Cantonese", "Uyghur",
    ).sorted()

    val SOURCES = listOf(
        "Japanese", "Korean", "Simplified Chinese", "Traditional Chinese",
        "English", "French", "German", "Spanish", "Portuguese", "Italian",
        "Russian", "Thai", "Vietnamese", "Indonesian",
    ).sorted()

    /**
     * The BCP 47 tag a koharu text layer records for each name. koharu reads
     * the tag on import to pick a script for its font style, so a wrong one
     * shows the wrong face; anything unlisted is written as `en`.
     */
    private val TAGS = mapOf(
        "English" to "en", "Simplified Chinese" to "zh-Hans",
        "Traditional Chinese" to "zh-Hant", "Cantonese" to "yue", "Japanese" to "ja",
        "Korean" to "ko", "French" to "fr", "German" to "de", "Spanish" to "es",
        "Portuguese" to "pt", "Portuguese (Brazil)" to "pt-BR",
        "Portuguese (Portugal)" to "pt-PT", "Italian" to "it", "Russian" to "ru",
        "Ukrainian" to "uk", "Polish" to "pl", "Czech" to "cs", "Dutch" to "nl",
        "Turkish" to "tr", "Arabic" to "ar", "Hebrew" to "he", "Persian" to "fa",
        "Hindi" to "hi", "Bengali" to "bn", "Tamil" to "ta", "Telugu" to "te",
        "Marathi" to "mr", "Gujarati" to "gu", "Urdu" to "ur", "Thai" to "th",
        "Vietnamese" to "vi", "Indonesian" to "id", "Malay" to "ms",
        "Filipino" to "fil", "Burmese" to "my", "Khmer" to "km", "Mongolian" to "mn",
        "Kazakh" to "kk", "Tibetan" to "bo", "Belarusian" to "be",
        "Bulgarian" to "bg", "Hungarian" to "hu", "Uyghur" to "ug",
    )

    fun tag(name: String): String = TAGS[name] ?: "en"

    /** The name a tag stands for, or null for `und` and anything unknown. */
    fun nameOf(tag: String): String? =
        TAGS.entries.firstOrNull { it.value.equals(tag, ignoreCase = true) }?.key
}
