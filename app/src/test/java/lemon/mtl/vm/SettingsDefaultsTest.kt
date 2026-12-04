package lemon.mtl.vm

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
        assertEquals(lemon.mtl.model.ProjectSort.LAST_USED, settings.projectSort)
    }
}
