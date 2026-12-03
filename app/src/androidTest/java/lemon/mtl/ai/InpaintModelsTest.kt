package lemon.mtl.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import lemon.mtl.model.ModelLibrary
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Runs every selectable inpainting model over the same page and mask, and
 * writes what each one produced.
 *
 * The page and the mask are pushed by hand (`tools/inpaint_lab.ps1`), because a
 * real page with a real mask is what shows whether a model is worth offering —
 * a synthetic gradient tells you the wiring works and nothing about the result.
 * The test is skipped when the lab files are absent, so a clean checkout still
 * runs the rest of the suite.
 */
@RunWith(AndroidJUnit4::class)
class InpaintModelsTest {

    /**
     * The lab lives in the app's private files directory, not in its external
     * one: on API 30+ a directory created there by adb belongs to `shell` and is
     * 0770, so the app cannot even enter it — and `run-as` cannot reach
     * `/storage/emulated` at all. The private directory is reachable by
     * `run-as`, which is how the page and the model get in.
     */
    private fun labDir(context: android.content.Context): File =
        File(context.filesDir, "lab").apply { mkdirs() }

    @Test
    fun everyInpainterFillsTheSameMask() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val lab = labDir(context)
        val page = BitmapFactory.decodeFile(File(lab, "page.png").path)
        val mask = BitmapFactory.decodeFile(File(lab, "mask.png").path)
        assumeTrue("lab/page.png and lab/mask.png are not on the device", page != null && mask != null)

        // The catalogue has to be read before it can say what is downloaded.
        ModelLibrary.init(context, File(lab, "models"))
        assumeTrue("no selectable model is downloaded", ModelLibrary.all().isNotEmpty())
        var previous: IntArray? = null
        var previousName = ""
        for (choice in StageModels.INPAINTERS) {
            if (choice.files.isNotEmpty() && ModelLibrary.fileFor(choice.files.first()) == null) {
                continue
            }
            val engine = InpaintEngine(context, 4, model = choice)
            val started = System.currentTimeMillis()
            val overlay = engine.inpaint(
                InpaintEngine.Request(
                    source = page,
                    mask = mask,
                    maskScale = mask.width.toFloat() / page.width,
                ),
            )
            engine.close()
            assertNotNull("${choice.name} returned no overlay", overlay)
            val filled = IntArray(page.width * page.height)
            overlay!!.getPixels(filled, 0, page.width, 0, 0, page.width, page.height)
            overlay.recycle()
            var painted = 0
            for (index in filled.indices) if (filled[index] ushr 24 != 0) painted++
            assertTrue("${choice.name} painted nothing", painted > 0)

            val merged = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
            val mergedPixels = IntArray(page.width * page.height)
            page.getPixels(mergedPixels, 0, page.width, 0, 0, page.width, page.height)
            for (index in mergedPixels.indices) {
                if (filled[index] ushr 24 != 0) mergedPixels[index] = filled[index]
            }
            merged.setPixels(mergedPixels, 0, page.width, 0, 0, page.width, page.height)
            File(lab, "out-${choice.id}.png").outputStream().use {
                merged.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            merged.recycle()

            // Two models that agree on every painted pixel means the choice did
            // not reach the engine, which is the bug this test exists for.
            if (previous != null) {
                var different = 0
                for (index in filled.indices) {
                    if (filled[index] != previous[index]) different++
                }
                assertTrue(
                    "${choice.name} painted the same pixels as $previousName",
                    different > 0,
                )
            }
            previous = filled
            previousName = choice.name
            android.util.Log.i(
                "LemonMTL",
                "inpaint lab: ${choice.name} $painted pixel(s) in " +
                    "${System.currentTimeMillis() - started}ms",
            )
        }
    }

    /** A quick look at the page and mask the lab was given, so a bad push is visible. */
    @Test
    fun theLabFilesAreAPageAndAMask() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val lab = labDir(context)
        val page = BitmapFactory.decodeFile(File(lab, "page.png").path)
        assumeTrue("lab/page.png is not on the device", page != null)
        assertTrue("the page looks empty", page.width > 200 && page.height > 200)
        var white = 0
        var black = 0
        for (y in 0 until page.height step 8) {
            for (x in 0 until page.width step 8) {
                if (Color.red(page.getPixel(x, y)) < 60 && Color.green(page.getPixel(x, y)) < 60) black++
                if (Color.red(page.getPixel(x, y)) > 240) white++
            }
        }
        assertTrue("the page is neither mostly paper nor mostly ink", white + black > 0)
    }
}
