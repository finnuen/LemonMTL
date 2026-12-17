package lemon.mtl.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import lemon.mtl.model.Box
import lemon.mtl.model.Fonts
import lemon.mtl.model.Page
import lemon.mtl.model.TextDefaults
import lemon.mtl.model.TextLayer
import lemon.mtl.model.Typography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * A crop must move nothing but the frame: the page renders the same pixels
 * before and after, and the fitted size stays the one the text was drawn at.
 *
 * The box is drawn only as selection chrome, which this renderer does not
 * paint, so an identical bitmap is the whole "the text did not change" claim.
 */
@RunWith(AndroidJUnit4::class)
class TightFrameTest {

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

    private fun render(page: Page): IntArray {
        val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        PageRenderer.draw(
            canvas,
            context,
            page,
            null,
            null,
            emptyList(),
            null,
            null,
            TextDefaults(),
        )
        val pixels = IntArray(page.width * page.height)
        bitmap.getPixels(pixels, 0, page.width, 0, 0, page.width, page.height)
        bitmap.recycle()
        return pixels
    }

    private fun tightFontSize(page: Page, layer: TextLayer) =
        PageRenderer.fittedFontSize(context, page, layer, emptyList(), TextDefaults())

    private fun assertSameText(before: Page, after: Page, id: String) {
        val original = before.text.first { it.id == id }
        val cropped = after.text.first { it.id == id }
        val sizeBefore = tightFontSize(before, original)
        val sizeAfter = tightFontSize(after, cropped)
        assertEquals(
            "the crop changed the font size ($sizeBefore -> $sizeAfter), box " +
                "${original.box} -> ${cropped.box}",
            sizeBefore,
            sizeAfter,
            0.1f,
        )
        assertTrue(
            "the crop did not shrink the box",
            cropped.box.width < original.box.width - 1f || cropped.box.height < original.box.height - 1f,
        )
        val a = render(before)
        val b = render(after)
        var first = -1
        for (i in a.indices) {
            if (a[i] != b[i]) {
                first = i
                break
            }
        }
        if (first >= 0) {
            val x = first % before.width
            val y = first / before.width
            throw AssertionError(
                "the pixels moved: first difference at $x,$y " +
                    "(0x${Integer.toHexString(a[first])} -> 0x${Integer.toHexString(b[first])})",
            )
        }
    }

    @Test
    fun realProjectLayerCrops() {
        val layer = TextLayer(
            id = "t1",
            source = "ごめんなさい",
            translation = "I'm sorry.",
            box = Box(24f, 794.28937f, 165.7686f, 987.5823f),
            typography = Typography(
                font = "CCWildWordsLower",
                strokeWidth = 4f,
                lineHeight = 1.2f,
            ),
            role = lemon.mtl.model.TextRole.DIALOGUE,
            direction = lemon.mtl.model.WritingMode.VERTICAL,
            autoFrame = false,
        )
        val page = page(layer)
        val cropped = TextFit.tighten(context, page, setOf("t1"), emptyList(), TextDefaults())
        assertNotEquals(
            "a real project layer was left uncropped",
            page,
            cropped,
        )
        assertSameText(page, cropped, "t1")
    }

    @Test
    fun horizontalCropKeepsTheText() {
        val layer = TextLayer(
            id = "t1",
            translation = "text text text\n text text text",
            box = Box(300f, 100f, 700f, 900f),
            typography = Typography(font = Fonts.SYSTEM),
            role = lemon.mtl.model.TextRole.FREE_TEXT,
            autoFrame = false,
        )
        val page = page(layer)
        val cropped = TextFit.tighten(context, page, setOf("t1"), emptyList(), TextDefaults())
        assertNotEquals(page, cropped)
        assertSameText(page, cropped, "t1")
    }

    @Test
    fun verticalCropKeepsTheText() {
        val layer = TextLayer(
            id = "t1",
            translation = "あいうえおかきくけこさしすせそたちつてと",
            box = Box(200f, 100f, 700f, 900f),
            typography = Typography(font = Fonts.SYSTEM, writingMode = lemon.mtl.model.WritingMode.VERTICAL),
            role = lemon.mtl.model.TextRole.FREE_TEXT,
            autoFrame = false,
        )
        val page = page(layer)
        val cropped = TextFit.tighten(context, page, setOf("t1"), emptyList(), TextDefaults())
        assertNotEquals(page, cropped)
        assertSameText(page, cropped, "t1")
    }

    @Test
    fun fixedSizeCropKeepsTheText() {
        val layer = TextLayer(
            id = "t1",
            translation = "text text text\ntext text text",
            box = Box(300f, 100f, 700f, 900f),
            typography = Typography(font = Fonts.SYSTEM, autoFit = false, size = 18f),
            role = lemon.mtl.model.TextRole.FREE_TEXT,
            autoFrame = false,
        )
        val page = page(layer)
        val cropped = TextFit.tighten(context, page, setOf("t1"), emptyList(), TextDefaults())
        assertNotEquals(page, cropped)
        assertSameText(page, cropped, "t1")
        // A koharu block with fit = none keeps its size; only the frame goes.
        val after = cropped.text.first()
        assertEquals(false, after.typography.autoFit)
        assertEquals(18f, after.typography.size, 0.01f)
        assertEquals(0f, after.typography.sizeOverride, 0.01f)
    }

    @Test
    fun aTurnedCentredBoxCropsWithoutMovingTheText() {
        val layer = TextLayer(
            id = "t1",
            translation = "text text text\ntext text text",
            box = Box(300f, 100f, 700f, 900f),
            typography = Typography(font = Fonts.SYSTEM, alignment = lemon.mtl.model.Align.CENTER),
            role = lemon.mtl.model.TextRole.FREE_TEXT,
            angle = 90f,
            autoFrame = false,
        )
        val page = page(layer)
        val cropped = TextFit.tighten(context, page, setOf("t1"), emptyList(), TextDefaults())
        assertNotEquals("a turned centred box was left uncropped", page, cropped)
        assertSameText(page, cropped, "t1")
    }

    @Test
    fun aTurnedStartAlignedBoxIsLeftAlone() {
        // The rotation pivots on the frame centre, and this crop would move it.
        val layer = TextLayer(
            id = "t1",
            translation = "text text text\ntext text text",
            box = Box(300f, 100f, 700f, 900f),
            typography = Typography(font = Fonts.SYSTEM, alignment = lemon.mtl.model.Align.START),
            role = lemon.mtl.model.TextRole.FREE_TEXT,
            angle = 45f,
            autoFrame = false,
        )
        val page = page(layer)
        assertEquals(page, TextFit.tighten(context, page, setOf("t1"), emptyList(), TextDefaults()))
    }

    @Test
    fun aBlankBoxIsLeftAlone() {
        val layer = TextLayer(
            id = "t1",
            translation = "",
            box = Box(300f, 100f, 700f, 900f),
            typography = Typography(font = Fonts.SYSTEM),
            autoFrame = false,
        )
        val page = page(layer)
        assertEquals(page, TextFit.tighten(context, page, setOf("t1"), emptyList(), TextDefaults()))
    }

    @Test
    fun aBubbleControlledBoxCropsAndKeepsItsHiddenBubbleFrame() {
        val bubbleBox = Box(300f, 100f, 700f, 900f)
        val layer = TextLayer(
            id = "t1",
            translation = "short",
            box = bubbleBox,
            bubbleBox = bubbleBox,
            typography = Typography(
                font = Fonts.SYSTEM,
                autoFit = true,
                bubbleApplied = true,
            ),
            role = lemon.mtl.model.TextRole.DIALOGUE,
            autoFrame = false,
        )
        val page = page(layer)
        val cropped = TextFit.tighten(context, page, setOf("t1"), emptyList(), TextDefaults())
        assertNotEquals(page, cropped)
        val after = cropped.text.single()
        assertTrue(after.box.width < bubbleBox.width - 1f)
        assertTrue(after.box.height < bubbleBox.height - 1f)
        assertEquals(bubbleBox, after.bubbleBox)
        assertTrue(after.typography.bubbleApplied)
    }

    @Test
    fun anAlreadyTightBoxIsLeftAlone() {
        val layer = TextLayer(
            id = "t1",
            translation = "text text text\ntext text text",
            box = Box(300f, 100f, 700f, 900f),
            typography = Typography(font = Fonts.SYSTEM),
            role = lemon.mtl.model.TextRole.FREE_TEXT,
            autoFrame = false,
        )
        val page = page(layer)
        val once = TextFit.tighten(context, page, setOf("t1"), emptyList(), TextDefaults())
        val twice = TextFit.tighten(context, once, setOf("t1"), emptyList(), TextDefaults())
        assertEquals(once, twice)
        // The crop is stable, not a slow creep towards the glyphs.
        val box = twice.text.first().box
        val again = TextFit.tighten(context, twice, setOf("t1"), emptyList(), TextDefaults())
        val second = again.text.first().box
        assertTrue(abs(box.width - second.width) < 0.01f)
        assertTrue(abs(box.height - second.height) < 0.01f)
    }
}
