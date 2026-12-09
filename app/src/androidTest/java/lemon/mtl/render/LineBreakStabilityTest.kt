package lemon.mtl.render

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import lemon.mtl.domain.FontSteps
import lemon.mtl.domain.LayerEdits
import lemon.mtl.model.Box
import lemon.mtl.model.Fonts
import lemon.mtl.model.Page
import lemon.mtl.model.TextDefaults
import lemon.mtl.model.TextLayer
import lemon.mtl.model.TextRole
import lemon.mtl.model.Typography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The three manual frame changes must not re-wrap the text: a font-size step,
 * a crop on unfocus and a resize release keep the words on the lines they were
 * on. Only the size and the frame may change.
 *
 * The check is the layout's line list, not the pixels: a size step redraws
 * everything larger, so an identical bitmap is the wrong test.
 */
@RunWith(AndroidJUnit4::class)
class LineBreakStabilityTest {

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun page(layer: TextLayer) = Page(
        id = "page",
        label = "1",
        imageFile = "page.png",
        width = 1000,
        height = 1400,
        text = listOf(layer),
    )

    private fun lines(layer: TextLayer): PageRenderer.LayerLines? =
        PageRenderer.linesFor(context, page(layer), layer, emptyList(), TextDefaults())

    private fun layer(text: String, box: Box, font: String = "CCWildWordsLower") = TextLayer(
        id = "t1",
        translation = text,
        box = box,
        typography = Typography(font = font, strokeWidth = 4f, lineHeight = 1.2f),
        role = TextRole.FREE_TEXT,
        autoFrame = false,
    )

    private fun assertSameLines(label: String, before: List<String>, after: List<String>) {
        assertEquals("$label re-wrapped the text\nbefore=$before\nafter=$after", before, after)
    }

    /** The app's step: the frame scales, the size pins, the lines are kept. */
    private fun stepped(case: TextLayer): TextLayer? {
        val before = lines(case) ?: return null
        val target = FontSteps.up(before.size)
        val scaled = PageRenderer.scaledFrame(
            case.box,
            case.typography.strokeWidth,
            target / before.size,
        )
        return case.copy(
            box = scaled,
            autoFrame = false,
            typography = case.typography.copy(autoFit = true, sizeOverride = target),
            breakText = before.text,
            breakLines = before.lines,
            breakVertical = before.vertical,
        )
    }

    private val cases = listOf(
        layer(
            "Allen, from now on you can call me Mother or even Sister...",
            Box(107f, 56f, 308f, 264f),
        ),
        layer(
            "What are you doing without even eating dinner?",
            Box(503f, 650f, 680f, 853f),
        ),
        layer("Lord Hart, your meal is ready!", Box(216f, 582f, 332f, 757f)),
        layer("Nelly! Allen can't breathe!", Box(6f, 351f, 139f, 467f)),
        layer(
            "これはテストです。長い文章を折り返します。",
            Box(100f, 100f, 300f, 500f),
            font = Fonts.SYSTEM,
        ),
    )

    @Test
    fun aFontStepKeepsTheLines() {
        for (case in cases) {
            val before = lines(case) ?: continue
            val after = lines(stepped(case) ?: continue) ?: continue
            assertSameLines("a font step at ${case.text.take(24)}", before.lines, after.lines)
            assertEquals("the step did not land on its size", FontSteps.up(before.size), after.size, 0.2f)
        }
    }

    @Test
    fun aCropKeepsTheLines() {
        for (case in cases) {
            val before = lines(case) ?: continue
            val cropped = TextFit.tighten(context, page(case), setOf(case.id), emptyList(), TextDefaults())
            val after = lines(cropped.text.first()) ?: continue
            assertSameLines("the crop of ${case.text.take(24)}", before.lines, after.lines)
            assertEquals("the crop changed the size", before.size, after.size, 0.1f)
        }
    }

    @Test
    fun aResizeReleaseKeepsThePreviewLines() {
        for (case in cases) {
            // A drag of the bottom-right grip: the preview is auto-fit in the
            // dragged box, and the release snaps the size to a whole point.
            val dragged = Box(
                case.box.left,
                case.box.top,
                case.box.left + case.box.width * 0.82f,
                case.box.top + case.box.height * 0.88f,
            )
            val previewLayer = case.copy(
                box = dragged,
                autoFrame = false,
                typography = case.typography.copy(autoFit = true, sizeOverride = 0f),
            )
            val preview = lines(previewLayer) ?: continue
            val previewWithLines = previewLayer.copy(
                breakText = preview.text,
                breakLines = preview.lines,
                breakVertical = preview.vertical,
            )
            val snapped = PageRenderer.snapFrame(
                context,
                page(previewWithLines),
                previewWithLines,
                dragged,
                emptyList(),
                TextDefaults(),
            ) ?: continue
            val released = previewWithLines.copy(box = snapped.second)
            val after = lines(released) ?: continue
            assertSameLines(
                "the resize release of ${case.text.take(24)} " +
                    "(natural ${preview.size}, snapped ${snapped.first})",
                preview.lines,
                after.lines,
            )
            assertEquals("the release did not land on its snapped size", snapped.first, after.size, 0.2f)
        }
    }

    @Test
    fun aTextEditClearsTheLines() {
        val case = cases.first()
        val before = lines(case) ?: return
        val withLines = case.copy(breakText = before.text, breakLines = before.lines)
        val edited = LayerEdits.setTranslation(page(withLines), case.id, "A different translation entirely")
        val layer = edited.text.first()
        assertTrue("the edit kept the old text's lines", layer.breakLines.isEmpty())
        assertTrue("the edit kept the old text", layer.breakText.isEmpty())
        val after = lines(layer)
        assertFalse("the edited text has no lines at all", after?.lines.isNullOrEmpty())
    }

    @Test
    fun aStepNeverReWrapsAcrossWidths() {
        val text = "alpha beta gamma delta epsilon zeta eta theta iota kappa lambda mu"
        val differences = ArrayList<String>()
        for (width in 120..360 step 2) {
            val case = layer(text, Box(100f, 100f, 100f + width, 500f))
            val before = lines(case) ?: continue
            if (before.lines.size <= 1) continue
            val after = lines(stepped(case) ?: continue) ?: continue
            if (before.lines != after.lines) {
                differences += "w=$width ${before.lines} -> ${after.lines}"
            }
        }
        assertEquals(
            "found re-wraps:\n" + differences.take(12).joinToString("\n"),
            0,
            differences.size,
        )
    }
}
