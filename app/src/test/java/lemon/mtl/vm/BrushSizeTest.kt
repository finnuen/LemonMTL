package lemon.mtl.vm

import org.junit.Assert.assertEquals
import org.junit.Test

class BrushSizeTest {

    @Test
    fun `each paint tool keeps its own size`() {
        val settings = SettingsState(brushSize = 48f, eraserSize = 12f, removeSize = 30f)
        assertEquals(48f, settings.brushSizeFor(Tool.BRUSH), 0f)
        assertEquals(12f, settings.brushSizeFor(Tool.ERASER), 0f)
        assertEquals(30f, settings.brushSizeFor(Tool.REMOVE), 0f)
    }

    @Test
    fun `a tool without a size follows the brush`() {
        val settings = SettingsState(brushSize = 48f, eraserSize = 12f, removeSize = 30f)
        assertEquals(48f, settings.brushSizeFor(Tool.PICKER), 0f)
        assertEquals(48f, settings.brushSizeFor(Tool.SELECT), 0f)
    }
}
