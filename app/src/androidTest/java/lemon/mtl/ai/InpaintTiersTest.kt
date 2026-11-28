package lemon.mtl.ai

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import lemon.mtl.model.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class InpaintTiersTest {

    @Test
    fun aGradientBehindLetteringIsFilledWithoutTheModel() = runBlocking {
        val width = 320
        val height = 240
        val source = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height) { index ->
            val x = index % width
            val value = 80 + 140 * x / width
            Color.rgb(value, value, value)
        }
        source.setPixels(pixels, 0, width, 0, 0, width, height)

        val mask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val maskPixels = IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            if (x in 140 until 180 && y in 100 until 140) Color.WHITE else Color.BLACK
        }
        mask.setPixels(maskPixels, 0, width, 0, 0, width, height)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = InpaintEngine(context, 2, smartFlatFill = true)
        val overlay = engine.inpaint(
            InpaintEngine.Request(
                source = source,
                mask = mask,
                maskScale = 1f,
                boxes = listOf(Box(138f, 98f, 182f, 142f)),
            ),
        )

        val filled = IntArray(width * height)
        overlay.getPixels(filled, 0, width, 0, 0, width, height)
        var checked = 0
        for (y in 100 until 140) {
            for (x in 140 until 180) {
                val color = filled[y * width + x]
                assertEquals("alpha at $x,$y", 0xFF, color ushr 24)
                val expected = 80 + 140 * x / width
                val got = (color ushr 16) and 0xFF
                assertTrue("$x,$y: $got vs $expected", abs(got - expected) <= 12)
                checked++
            }
        }
        assertEquals(40 * 40, checked)
        assertEquals("outside the mask stays transparent", 0, filled[0] ushr 24)
    }
}
