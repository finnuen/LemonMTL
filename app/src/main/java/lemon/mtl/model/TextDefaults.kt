package lemon.mtl.model

/**
 * The default type style, applied to newly created text — including the layers
 * a detection run creates — so a fresh page does not start with sampled grey
 * ink. It is a *default*, not a lock: every layer's colour, border colour and
 * width stay editable in Properties.
 *
 * [minFontSize] is separate: it is a readability floor for auto-fitting, applies
 * to every layer, and stays active whatever the toggle says. Zero means the
 * engine's built-in 9 px floor.
 */
data class TextDefaults(
    val enabled: Boolean = true,
    val font: String = Fonts.CCWILDWORDS_LOWER,
    val color: Long = 0xFF000000,
    val borderColor: Long = 0xFFFFFFFF,
    val borderWidth: Float = 4f,
    val minFontSize: Float = 0f,
) {
    companion object {
        /** "Do not apply defaults": new layers keep the pipeline's own style. */
        val Disabled = TextDefaults(enabled = false)
    }
}

/** Seeds a new layer's typography from the app defaults, when enabled. */
fun Typography.withDefaults(defaults: TextDefaults): Typography =
    if (!defaults.enabled) {
        this
    } else {
        copy(
            font = defaults.font.ifBlank { font },
            color = defaults.color,
            strokeColor = defaults.borderColor,
            strokeWidth = defaults.borderWidth,
        )
    }
