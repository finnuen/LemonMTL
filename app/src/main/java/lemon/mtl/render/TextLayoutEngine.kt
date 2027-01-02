package lemon.mtl.render

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import lemon.mtl.model.Box
import lemon.mtl.model.FontCatalog
import lemon.mtl.model.FontLibrary
import lemon.mtl.model.Fonts
import lemon.mtl.model.Typography
import lemon.mtl.model.WritingMode
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Loads a face from the font library or the user's own files, and falls back to
 * the system face for a font that has not been downloaded yet — the download
 * bumps [FontLibrary.revision], and the canvas redraws when it lands.
 */
object FontProvider {

    private val cache = ConcurrentHashMap<String, Typeface>()
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** What the canvas watches to redraw after a face arrives. */
    val revision = FontLibrary.revision

    fun typeface(context: Context, family: String): Typeface {
        cache[family]?.let { return it }
        // A missing face must not be cached as the default: it would stay the
        // default for the rest of the process, after the download came in.
        val loaded = load(context, family) ?: return Typeface.DEFAULT
        cache[family] = loaded
        return loaded
    }

    private fun load(context: Context, family: String): Typeface? = runCatching {
        when {
            FontCatalog.isLocal(family) -> {
                // A font the user imported; the catalog owns its path. Older
                // entries stored a bare file name inside the app's private folder.
                val stored = FontCatalog.fileFor(family) ?: return@runCatching null
                val file = File(stored).let { if (it.isAbsolute) it else File(context.filesDir, "fonts/$stored") }
                Typeface.createFromFile(file)
            }

            FontLibrary.isLibrary(family) ->
                FontLibrary.fileFor(family)?.let { Typeface.createFromFile(it) }

            family == Fonts.SYSTEM -> null

            else -> null
        }
    }.getOrNull()

    fun primary(context: Context, stack: List<String>): Typeface =
        typeface(context, stack.firstOrNull() ?: Fonts.CCWILDWORDS)

    /** Drops what was resolved for [family], after its file appears or is deleted. */
    fun forget(family: String) {
        cache.remove(family)
        choiceCache.clear()
    }

    /** A face resolved for a layer, and the download generation it was chosen at. */
    private val choiceCache = ConcurrentHashMap<String, Typeface>()
    @Volatile
    private var choicesAt = -1

    /**
     * The typeface a layer should actually be drawn with: the layer's own font
     * first, then the font stack, choosing the first face that covers the text.
     * Without this the Font control would be a no-op and CJK targets would draw
     * missing-glyph boxes.
     *
     * The choice is remembered per text and candidate list, but a face that
     * finished downloading invalidates all of it: the first pass through here
     * ran while the file was missing and would otherwise keep drawing the
     * system face until the app restarted.
     */
    fun forLayer(context: Context, family: String, stack: List<String>, text: String): Typeface {
        val revision = FontLibrary.revision.value
        if (revision != choicesAt) {
            choicesAt = revision
            choiceCache.clear()
        }
        val candidates = (listOf(family) + stack).distinct()
        val key = candidates.joinToString("|") + "#" + text.hashCode()
        choiceCache[key]?.let { return it }
        val chosen = candidates
            .map { it to typeface(context, it) }
            .maxByOrNull { (_, face) -> coverage(face, text) }
            ?.second
            ?: Typeface.DEFAULT
        if (choiceCache.size > 512) choiceCache.clear()
        choiceCache[key] = chosen
        return chosen
    }

    /** How many non-whitespace characters of [text] [family] can draw. */
    fun coverage(context: Context, family: String, text: String): Int {
        val revision = FontLibrary.revision.value
        if (revision != choicesAt) {
            choicesAt = revision
            choiceCache.clear()
        }
        return coverage(typeface(context, family), text)
    }

    /** Number of characters in [text] the face can draw. */
    private fun coverage(face: Typeface, text: String): Int = synchronized(glyphPaint) {
        glyphPaint.typeface = face
        var covered = 0
        for (char in text) {
            if (char.isWhitespace()) continue
            if (glyphPaint.hasGlyph(char.toString())) covered++
        }
        covered
    }
}

data class TextLayout(
    val fontSize: Float,
    val lines: List<String>,
    val maxLineWidth: Float,
    val totalHeight: Float,
    val lineHeight: Float,
    val overflow: Boolean,
    val vertical: Boolean,
    val columns: List<String> = emptyList(),
    /** True for the last line of each paragraph, where justify stops stretching. */
    val paragraphEnds: List<Boolean> = emptyList(),
)

/**
 * Fits translated text into a frame. The desktop app binary-searches the font
 * size against measured glyph advances and breaks lines with ICU; this port
 * does the same search with Paint metrics and CJK-aware character wrapping.
 */
object TextLayoutEngine {

    private const val MIN_FONT_SIZE = 9f
    private const val MAX_FONT_SIZE = 300f
    private const val FITTING_ITERATIONS = 18

    /**
     * Hyphenation limits (1.180, 1.289, 1.293). A word is only split from
     * [HYPHEN_MIN_WORD] letters, with at least [HYPHEN_MIN_PREFIX] before the
     * hyphen and [HYPHEN_MIN_SUFFIX] after it, on a syllable boundary (see
     * [hyphenatePrefix]); among the cuts the room allows, the longest one wins,
     * so narrowing the frame walks the hyphen left.
     */
    private const val HYPHEN_MIN_WORD = 6
    private const val HYPHEN_MIN_PREFIX = 3
    private const val HYPHEN_MIN_SUFFIX = 3

    /**
     * A possessive or contraction the hyphen never splits: it stays whole on the
     * last piece and its letters do not count toward [HYPHEN_MIN_SUFFIX], so
     * "President's" can be "Presi-" / "dent's" (1.289).
     */
    private val HYPHEN_CONTRACTIONS =
        listOf("'s", "'d", "'t", "'ll", "'re", "'ve", "'m")

    /** Vowel for the syllable test: the plain Latin five (1.289). */
    private fun vowel(char: Char): Boolean = char.lowercaseChar() in "aeiou"

    /**
     * True when a stored line ends on a hyphen and the next one holds fewer than
     * [HYPHEN_MIN_SUFFIX] letters: a mark no current rule can make, so the lines
     * are wrapped again (1.291, 1.292). A fresh hyphenation always leaves three
     * letters or more, so the lines the drag preview or a crop just pinned are
     * kept as they are.
     */
    internal fun staleHyphenBreak(lines: List<String>): Boolean =
        lines.zipWithNext().any { (line, next) ->
            line.trimEnd().endsWith("-") &&
                next.count { it.isLetter() } in 1 until HYPHEN_MIN_SUFFIX
        }

    /** The contraction at the end of [core], or "" when there is none. */
    private fun contractionOf(core: String): String {
        val curly = HYPHEN_CONTRACTIONS.firstOrNull {
            core.endsWith(it.replace('\'', '\u2019'), ignoreCase = true)
        }
        return curly ?: HYPHEN_CONTRACTIONS.firstOrNull { core.endsWith(it, ignoreCase = true) } ?: ""
    }

    /**
     * Punctuation that follows a word without being part of it (1.254). It is
     * not counted toward the letters a hyphen must leave behind, so
     * "Rudolf-sama," can never be cut as "Rudolf-sam" / "a,"; it travels with
     * the last piece instead.
     */
    private const val HYPHEN_TAIL = ",.!?;:…"

    /**
     * Where a word may be cut for a hyphen. [prefix] characters stay on this
     * line; [addHyphen] is false when the cut lands on a dash the word already
     * carries, so no second mark is drawn.
     */
    internal data class HyphenCut(val prefix: Int, val addHyphen: Boolean)

    /**
     * Where a word may be cut for a hyphen: the longest prefix whose glyphs fit
     * [room], or null when the word is too short to split at all. [room] is the
     * width available for the whole piece, the hyphen included. Pure, so the
     * limits are unit-tested without a Paint.
     */
    internal fun hyphenatePrefix(
        word: String,
        room: Float,
        measure: (String) -> Float,
    ): HyphenCut? {
        if (room <= 0f) return null
        val core = word.trimEnd { HYPHEN_TAIL.indexOf(it) >= 0 }
        if (core.length < HYPHEN_MIN_WORD) return null
        // A word that already carries a dash breaks there and the part after it
        // moves whole: "Rudolf-sama" is "Rudolf-" / "sama", never
        // "Rudolf-sam" / "a" (1.254). The last dash that fits is the one used.
        // When none fits, the word goes whole rather than being cut inside the
        // first part and leaving a stray dash on the next line.
        var dash = core.lastIndexOf('-')
        if (dash > 0) {
            while (dash > 0) {
                val prefix = core.substring(0, dash + 1)
                if (measure(prefix) <= room) return HyphenCut(prefix.length, false)
                dash = core.lastIndexOf('-', dash - 1)
            }
            return null
        }
        val textRoom = room - measure("-")
        if (textRoom <= 0f) return null
        var width = 0f
        var fitted = 0
        for (index in core.indices) {
            val advance = measure(core[index].toString())
            if (width + advance > textRoom) break
            width += advance
            fitted = index + 1
        }
        if (fitted < HYPHEN_MIN_PREFIX) return null
        // The letters a cut has to leave behind, measured without a possessive
        // or contraction, whose letters ride on the last piece (1.289).
        val base = core.length - contractionOf(core).length
        // The longest cut the room allows that is still a syllable break: the
        // next piece starts on a consonant (vowel-consonant and
        // consonant-consonant pass; consonant-vowel and vowel-vowel do not) and
        // three letters stay on each side. The box width picks among them, so
        // narrowing the frame walks the hyphen left (1.293).
        var cut = minOf(fitted, base - HYPHEN_MIN_SUFFIX)
        while (cut >= HYPHEN_MIN_PREFIX) {
            val before = core[cut - 1]
            val after = core[cut]
            if (before.isLetter() && after.isLetter() && !vowel(after) &&
                (0 until cut).count { core[it].isLetter() } >= HYPHEN_MIN_PREFIX &&
                (cut until base).count { core[it].isLetter() } >= HYPHEN_MIN_SUFFIX
            ) {
                return HyphenCut(cut, true)
            }
            cut--
        }
        return null
    }

    fun isCjk(text: String): Boolean = text.any { char ->
        char.code in 0x3040..0x30FF || char.code in 0x4E00..0x9FFF ||
            char.code in 0x3400..0x4DBF || char.code in 0xAC00..0xD7AF ||
            char.code in 0xF900..0xFAFF || char.code in 0x3000..0x303F
    }

    fun vertical(typography: Typography, text: String, box: Box): Boolean = when (typography.writingMode) {
        WritingMode.VERTICAL -> true
        WritingMode.HORIZONTAL -> false
        WritingMode.AUTO -> isCjk(text) && box.height > box.width * 1.15f
    }

    /**
     * Chooses the largest size that fits [text] into [frame]. When even the
     * minimum does not fit the result is flagged rather than shrunk further,
     * matching koharu's readability floor of [MIN_FONT_SIZE]. The global
     * minimum font size is not applied here: it is a one-time action, so a
     * box's own size is the only thing above the engine floor.
     */
    fun layout(
        text: String,
        frame: Box,
        typography: Typography,
        paint: Paint,
        vertical: Boolean,
        fixedLines: List<String>? = null,
        fixedParagraphEnds: List<Boolean>? = null,
    ): TextLayout {
        val availableWidth = frame.width.coerceAtLeast(1f)
        val availableHeight = frame.height.coerceAtLeast(1f)
        val floor = MIN_FONT_SIZE
        val maxSize = if (typography.autoFit) {
            (if (vertical) availableHeight else availableWidth).coerceIn(floor, MAX_FONT_SIZE)
        } else {
            typography.size.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)
        }
        val minSize = if (typography.autoFit) floor else typography.size

        fun candidate(size: Float, hyphenate: Boolean): TextLayout = when {
            fixedLines != null ->
                layoutFixed(
                    fixedLines,
                    size,
                    frame,
                    typography,
                    paint,
                    vertical,
                    fixedParagraphEnds,
                )
            vertical ->
                layoutVertical(text, size, paint, availableHeight, availableWidth, typography)
            else ->
                layoutHorizontal(
                    text, size, paint, availableWidth, availableHeight, typography,
                    hyphenate = hyphenate,
                )
        }

        fun fit(hyphenate: Boolean): TextLayout {
            var low = minSize
            var high = maxSize
            var best = candidate(minSize, hyphenate)
            if (typography.autoFit) {
                repeat(FITTING_ITERATIONS) {
                    if (high - low > 0.01f) {
                        val mid = (low + high) / 2f
                        val trial = candidate(mid, hyphenate)
                        if (!trial.overflow) {
                            best = trial
                            low = mid
                        } else {
                            high = mid
                        }
                    }
                }
            }
            return best
        }

        // A fixed-line layout has no wrap to search: the lines are what they are.
        if (fixedLines != null) return fit(hyphenate = false)

        // A text that fits whole is laid out exactly as it always was. When it
        // does not, the hyphen is a way to *fill* the frame rather than a last
        // resort: if a break lets the text be drawn bigger, the bigger layout is
        // taken, so a translated word does not shrink to fit a box that a hyphen
        // would let it fill (1.298).
        var best = fit(hyphenate = false)
        if (!vertical) {
            val hyphenated = fit(hyphenate = true)
            // The hyphenated layout wins when it fits at all: at a bigger size
            // (a translated word filling its box) or at the same size where the
            // plain one overflowed (a fixed size dragged smaller) (1.298, 1.299).
            // When neither fits the height, the one whose lines fit the width
            // wins: a mark beats a word running out of the frame (1.300).
            val widthFits = hyphenated.maxLineWidth <= availableWidth + 0.5f
            val plainOverflowsWidth = best.maxLineWidth > availableWidth + 0.5f
            // A line spilling out of the box is the worst outcome, so a break
            // that shortens it wins even when the piece left over still
            // overflows: a long word takes a hyphen instead of running out of
            // the frame (1.308). Only a plain layout that already overflows the
            // width can be beaten this way - a fitted one keeps its size.
            val narrows = hyphenated.maxLineWidth < best.maxLineWidth - 0.5f
            val take = !hyphenated.overflow ||
                hyphenated.totalHeight < best.totalHeight ||
                (widthFits && plainOverflowsWidth &&
                    hyphenated.fontSize >= best.fontSize - 0.05f) ||
                (plainOverflowsWidth && narrows)
            if (take) best = hyphenated
        }

        // Words that do not fit even at the readable floor are kept whole and
        // flagged as overflow. They are never cut by character: a hyphen dropped
        // between any two letters produced "Mistre-" / "ss" and "stoppi-" / "ng",
        // which reads as a typo rather than a break (1.291). The line runs past
        // the frame instead, which the overflow mark already reports.
        return best
    }

    /**
     * A layout of lines that are already decided (1.237): a size step, a crop
     * or a resize keeps the words on the lines they were on instead of
     * wrapping them again at the new frame. An auto-fit layer still searches
     * for the largest size that fits these lines.
     */
    private fun layoutFixed(
        lines: List<String>,
        size: Float,
        frame: Box,
        typography: Typography,
        paint: Paint,
        vertical: Boolean,
        paragraphEnds: List<Boolean>? = null,
    ): TextLayout {
        paint.textSize = size
        if (vertical) {
            val step = size * 1.02f
            val columnWidth = size * 1.12f
            val totalWidth = lines.size * columnWidth
            val longest = lines.maxOfOrNull { it.length } ?: 0
            return TextLayout(
                fontSize = size,
                lines = lines,
                maxLineWidth = totalWidth,
                totalHeight = longest * step,
                lineHeight = columnWidth,
                overflow = totalWidth > frame.width + 0.5f ||
                    longest * step > frame.height + 0.5f,
                vertical = true,
                columns = lines,
            )
        }
        val lineHeight = size * typography.lineHeight
        var widest = 0f
        for (line in lines) widest = maxOf(widest, paint.measureText(line))
        val totalHeight = lines.size * lineHeight
        return TextLayout(
            fontSize = size,
            lines = lines,
            maxLineWidth = widest,
            totalHeight = totalHeight,
            lineHeight = lineHeight,
            overflow = widest > frame.width + 0.5f ||
                totalHeight > frame.height + 0.5f,
            vertical = false,
            paragraphEnds = paragraphEnds ?: List(lines.size) { it == lines.lastIndex },
        )
    }

    private fun layoutHorizontal(
        text: String,
        size: Float,
        paint: Paint,
        maxWidth: Float,
        maxHeight: Float,
        typography: Typography,
        hyphenate: Boolean = false,
    ): TextLayout {
        paint.textSize = size
        val lineHeight = size * typography.lineHeight
        val paragraphs = text.split('\n')
        val lines = ArrayList<String>()
        val paragraphEnds = ArrayList<Boolean>()
        var brokeWord = false
        fun measure(word: String) = paint.measureText(word)
        fun addLine(line: String) {
            lines += line
            paragraphEnds += false
        }
        for (paragraph in paragraphs) {
            val paragraphStart = lines.size
            var current = StringBuilder()
            var currentWidth = 0f
            var skipBreakSpaces = false
            for (rawToken in tokenize(paragraph)) {
                var token = rawToken
                if (token == " " && skipBreakSpaces) continue
                if (token != " ") skipBreakSpaces = false
                var tokenWidth = paint.measureText(token)
                if (current.isNotEmpty() && currentWidth + tokenWidth > maxWidth) {
                    if (token == " ") {
                        // The space that caused the wrap belongs to the break,
                        // not to the start of the next line. Leading spaces the
                        // user typed are kept by the tokens before the break.
                        val broken = current.toString().trimEnd()
                        if (broken.isNotBlank()) addLine(broken)
                        current = StringBuilder()
                        currentWidth = 0f
                        skipBreakSpaces = true
                        continue
                    }
                    // With hyphenation on, a word that does not fit the rest of
                    // the line takes what fits and carries the rest, rather
                    // than leaving the gap and starting a new line (1.180).
                    val cut = if (hyphenate && token != " ") {
                        hyphenatePrefix(token, maxWidth - currentWidth, ::measure)
                    } else {
                        null
                    }
                    if (cut != null) {
                        addLine(
                            current.toString() + token.substring(0, cut.prefix) +
                                if (cut.addHyphen) "-" else "",
                        )
                        token = token.substring(cut.prefix)
                        tokenWidth = paint.measureText(token)
                        current = StringBuilder()
                        currentWidth = 0f
                    } else {
                        // A line that is only the space left at the break is not
                        // a row: the only empty lines that count are the blank
                        // paragraphs added below (1.315).
                        val broken = current.toString().trimEnd()
                        if (broken.isNotBlank()) addLine(broken)
                        current = StringBuilder()
                        currentWidth = 0f
                    }
                }
                // A word still wider than a whole line is cut into fitted
                // segments, each with a hyphen but the last.
                while (hyphenate && token != " " && tokenWidth > maxWidth) {
                    val cut = hyphenatePrefix(token, maxWidth, ::measure) ?: break
                    addLine(token.substring(0, cut.prefix) + if (cut.addHyphen) "-" else "")
                    token = token.substring(cut.prefix)
                    tokenWidth = paint.measureText(token)
                }
                if (token != " " && tokenWidth > maxWidth && current.isEmpty()) {
                    // A whole word wider than the line stays intact and lets the
                    // fit test reject this size: no hyphen is dropped between two
                    // arbitrary letters (1.291).
                    brokeWord = true
                    addLine(token.trim())
                    continue
                }
                current.append(token)
                currentWidth += tokenWidth
            }
            val tail = current.toString().trimEnd()
            if (tail.isNotBlank()) {
                addLine(tail)
            } else if (paragraph.isBlank() && lines.isNotEmpty()) {
                // An empty paragraph is a blank row the user typed, and it keeps
                // its height: "a\n\nb" draws a gap between the two lines, the
                // way the field shows it (1.314).
                addLine("")
            }
            if (lines.size > paragraphStart) paragraphEnds[paragraphEnds.lastIndex] = true
        }
        // A blank row at the very end is a stray newline rather than spacing,
        // so it does not grow the box.
        while (lines.isNotEmpty() && lines.last().isBlank()) {
            lines.removeAt(lines.lastIndex)
            paragraphEnds.removeAt(paragraphEnds.lastIndex)
        }
        if (lines.isEmpty()) {
            lines += ""
            paragraphEnds += true
        }
        // Keep leading and repeated spaces (1.576): trimming a line moved the
        // indentation the user typed. Trailing spaces are still removed at
        // wraps and paragraph ends, above.
        var widestTrimmed = 0f
        for (line in lines) widestTrimmed = maxOf(widestTrimmed, paint.measureText(line))
        val totalHeight = lines.size * lineHeight
        return TextLayout(
            fontSize = size,
            lines = lines,
            maxLineWidth = widestTrimmed,
            totalHeight = totalHeight,
            lineHeight = lineHeight,
            overflow = brokeWord || widestTrimmed > maxWidth + 0.5f ||
                totalHeight > maxHeight + 0.5f,
            vertical = false,
            paragraphEnds = paragraphEnds,
        )
    }

    private fun layoutVertical(
        text: String,
        size: Float,
        paint: Paint,
        maxHeight: Float,
        maxWidth: Float,
        typography: Typography,
    ): TextLayout {
        paint.textSize = size
        val step = size * 1.02f
        val columnHeight = (maxHeight / step).toInt().coerceAtLeast(1)
        val characters = text.replace("\n", "").toList()
        val columns = ArrayList<String>()
        var index = 0
        while (index < characters.size) {
            val end = minOf(index + columnHeight, characters.size)
            columns += characters.subList(index, end).joinToString("")
            index = end
        }
        if (columns.isEmpty()) columns += ""
        val columnWidth = size * 1.12f
        val totalWidth = columns.size * columnWidth
        return TextLayout(
            fontSize = size,
            lines = columns,
            maxLineWidth = totalWidth,
            totalHeight = minOf(characters.size, columnHeight) * step,
            lineHeight = columnWidth,
            overflow = totalWidth > maxWidth + 0.5f ||
                characters.size > columnHeight * columns.size,
            vertical = true,
            columns = columns,
        )
    }

    /**
     * Splits Latin text on spaces and after a long dash, CJK text on every
     * character. An em or en dash is a natural wrap point: keeping
     * `summoning—kidnapping—Hero-sama` as one token made the fit shrink the
     * whole bubble's text and the minimum-size pass grow a wide, short box.
     */
    internal fun tokenize(text: String): List<String> {
        val tokens = ArrayList<String>()
        var buffer = StringBuilder()
        for (char in text) {
            if (char == ' ') {
                if (buffer.isNotEmpty()) {
                    tokens += buffer.toString()
                    buffer = StringBuilder()
                }
                tokens += " "
            } else if (isBreakAfterDash(char)) {
                buffer.append(char)
                tokens += buffer.toString()
                buffer = StringBuilder()
            } else if (isCjkChar(char)) {
                if (buffer.isNotEmpty()) {
                    tokens += buffer.toString()
                    buffer = StringBuilder()
                }
                tokens += char.toString()
            } else {
                buffer.append(char)
            }
        }
        if (buffer.isNotEmpty()) tokens += buffer.toString()
        return tokens
    }

    private fun isBreakAfterDash(char: Char): Boolean =
        char == '\u2014' || char == '\u2013' || char == '\u2015'

    private fun isCjkChar(char: Char): Boolean =
        char.code in 0x3040..0x30FF || char.code in 0x4E00..0x9FFF ||
            char.code in 0x3400..0x4DBF || char.code in 0xAC00..0xD7AF ||
            char.code in 0x3000..0x303F
}
