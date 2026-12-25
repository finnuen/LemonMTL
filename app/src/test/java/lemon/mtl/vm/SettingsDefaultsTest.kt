package lemon.mtl.vm

import lemon.mtl.ai.ProviderFallback
import lemon.mtl.ai.ThreadMode
import lemon.mtl.ai.Threading
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsDefaultsTest {

    @Test
    fun `a fresh install runs one core and picks no model`() {
        val settings = SettingsState()
        // The quietest first run: one core, and no stored model id, so each stage
        // falls back to its own default - the smallest of its family.
        assertEquals(ThreadMode.OFF, settings.threadMode)
        assertEquals(1, Threading.threadsFor(settings.threadMode, cores = 8))
        assertEquals("", settings.detectorModel)
        assertEquals("", settings.ocrModel)
        assertEquals("", settings.maskModel)
        assertEquals("", settings.inpaintModel)
        // The default detector is text-only, so the default bubble model fills
        // the balloon, and the fit is already on at 90 %.
        assertEquals("", settings.bubbleModel)
        assertEquals(true, settings.autoFitToBubble)
        assertEquals(90f, settings.bubbleFitPercent, 0.001f)
        assertEquals(true, settings.removeCombinedBoxes)
        assertEquals(0.75f, settings.combinedBoxCoverage, 0.001f)
        assertEquals(lemon.mtl.model.ProjectSort.NEWEST, settings.projectSort)
        // Display and export stay as they were unless the user opts in: the
        // source is not drawn for an untranslated box, a Comic archive stays a
        // .cbz, and an image keeps its original page name after the number.
        assertEquals(false, settings.showSourceIfEmpty)
        assertEquals(false, settings.exportArchiveAsZip)
        assertEquals(false, settings.removeOriginalName)
        assertEquals(3, settings.exportNameDigits)
        assertEquals(5, settings.arrowStep)
        assertEquals(5, settings.rotateStep)
        assertEquals(listOf("deepseek"), settings.providerOrder)
        assertEquals(emptyList<ProviderFallback>(), settings.fallbackEntries)
        assertEquals(emptyList<String>(), settings.fallbackProviders)
        assertEquals(false, settings.fallbackEnabled)
        assertEquals(0, settings.maskDilation)
        // A failed page is skipped by default; the run does not stop.
        assertEquals(true, settings.skipFailedPages)
    }
}
