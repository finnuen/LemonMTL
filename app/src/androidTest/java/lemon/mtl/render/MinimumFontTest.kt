package lemon.mtl.render

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import lemon.mtl.model.Box
import lemon.mtl.model.Fonts
import lemon.mtl.model.Page
import lemon.mtl.model.TextDefaults
import lemon.mtl.model.TextLayer
import lemon.mtl.model.TextRole
import lemon.mtl.model.Typography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The minimum font size has to reach a translation-only run, where the boxes
 * were already cropped and therefore carry an exact size the crop pinned. That
 * pin is not a user choice; only `minApplied` is.
 */
@RunWith(AndroidJUnit4::class)
class MinimumFontTest {

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun layer(
        size: Float,
        minApplied: Boolean = false,
        autoFit: Boolean = true,
    ) = TextLayer(
        id = "t1",
        source = "source",
        translation = "a translated line",
        box = Box(100f, 100f, 700f, 700f),
        typography = Typography(
            font = Fonts.SYSTEM,
            autoFit = autoFit,
            sizeOverride = size,
            minApplied = minApplied,
        ),
        role = TextRole.FREE_TEXT,
        autoFrame = false,
    )

    private fun page(layer: TextLayer) = Page(
        id = "p",
        label = "1",
        imageFile = "p.png",
        width = 1000,
        height = 1400,
        text = listOf(layer),
    )

    @Test
    fun aCroppedExactSizeIsRaisedToTheMinimum() {
        val page = page(layer(12f))
        val result = TextFit.applyMinimumOnce(context, page, 20f, emptyList(), TextDefaults())
        val after = result.text.first()
        assertEquals(
            "the crop's exact size should be cleared so auto-fit can enforce the minimum",
            0f,
            after.typography.sizeOverride,
            0.01f,
        )
        val drawn = PageRenderer.fittedFontSize(context, result, after, emptyList(), TextDefaults())
        assertTrue("drawn size was $drawn, expected at least 20", drawn >= 19.5f)
    }

    @Test
    fun aSizeTheUserChoseIsLeftAlone() {
        val page = page(layer(12f, minApplied = true))
        val result = TextFit.applyMinimumOnce(context, page, 20f, emptyList(), TextDefaults())
        assertEquals(page, result)
        assertEquals(12f, result.text.first().typography.sizeOverride, 0.01f)
    }

    @Test
    fun aFixedLayerIsLeftAlone() {
        val page = page(layer(12f, autoFit = false))
        val result = TextFit.applyMinimumOnce(context, page, 20f, emptyList(), TextDefaults())
        assertEquals(page, result)
    }

    @Test
    fun anExactSizeAlreadyAtOrAboveTheMinimumIsLeftAlone() {
        val page = page(layer(24f))
        val result = TextFit.applyMinimumOnce(context, page, 20f, emptyList(), TextDefaults())
        assertEquals(page, result)
    }
}
