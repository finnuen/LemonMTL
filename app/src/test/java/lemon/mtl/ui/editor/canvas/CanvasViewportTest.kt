package lemon.mtl.ui.editor.canvas

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class CanvasViewportTest {

    private fun viewport(view: Int = 1000, pageWidth: Int = 500, pageHeight: Int = 500): CanvasViewport =
        CanvasViewport().apply { attachView(Size(view.toFloat(), view.toFloat()), pageWidth, pageHeight) }

    @Test
    fun `a page smaller than the view is centred`() {
        val viewport = viewport()
        assertEquals(250f, viewport.offset.x, 0.01f)
        assertEquals(250f, viewport.offset.y, 0.01f)
    }

    @Test
    fun `panning a small page leaves it centred`() {
        val viewport = viewport()
        viewport.panBy(Offset(120f, -80f))
        assertEquals(250f, viewport.offset.x, 0.01f)
        assertEquals(250f, viewport.offset.y, 0.01f)
    }

    @Test
    fun `zooming out re-centres`() {
        val viewport = viewport()
        viewport.zoomBy(0.5f)
        assertEquals(375f, viewport.offset.x, 0.01f)
        assertEquals(375f, viewport.offset.y, 0.01f)
    }

    @Test
    fun `a page larger than the view can be panned until an edge reaches the centre`() {
        val viewport = viewport()
        viewport.zoomBy(4f) // 2000 px page in a 1000 px view
        // Zooming about the centre puts the page at -500 on both axes.
        assertEquals(-500f, viewport.offset.x, 0.01f)
        viewport.panBy(Offset(-100f, -100f))
        assertEquals(-600f, viewport.offset.x, 0.01f)
        assertEquals(-600f, viewport.offset.y, 0.01f)
        // The far edge may be brought to the middle of the view: the page's
        // right edge then sits at 500, half way across. It stops there.
        viewport.panBy(Offset(-5000f, -5000f))
        assertEquals(-1500f, viewport.offset.x, 0.01f)
        assertEquals(-1500f, viewport.offset.y, 0.01f)
        // And the near edge can be brought to the middle in the other direction.
        viewport.panBy(Offset(5000f, 5000f))
        assertEquals(500f, viewport.offset.x, 0.01f)
        assertEquals(500f, viewport.offset.y, 0.01f)
    }

    @Test
    fun `fit fills one axis and centres the other`() {
        val viewport = CanvasViewport().apply {
            attachView(Size(1000f, 800f), 500, 1000)
            fit()
        }
        // Height-limited: 800/1000 = 0.8, giving a 400 px wide page.
        assertEquals(0.8f, viewport.scale, 0.001f)
        assertEquals(300f, viewport.offset.x, 0.01f)
        assertEquals(0f, viewport.offset.y, 0.01f)
    }

    @Test
    fun `focusOn makes a small box 60 percent of the view`() {
        val viewport = viewport()
        viewport.focusOn(Rect(100f, 100f, 200f, 200f))
        // 60 % of 1000 px for a 100 px box is 6x, past the old 250 % ceiling.
        assertEquals(6f, viewport.scale, 0.001f)
        val centre = viewport.toScreen(Offset(150f, 150f))
        assertEquals(500f, centre.x, 0.5f)
        assertEquals(500f, centre.y, 0.5f)
    }

    @Test
    fun `focusOn makes a tall box 60 percent of the view`() {
        val viewport = viewport()
        // 100 x 500: the width would allow 6x, but that would be 3000 px tall,
        // so the height (600 px, 60 % of the view) decides instead.
        viewport.focusOn(Rect(200f, 200f, 300f, 700f))
        assertEquals(1.2f, viewport.scale, 0.001f)
        assertEquals(600f, 500f * viewport.scale, 0.5f)
    }

    @Test
    fun `focusOn zooms out when the box is larger than 60 percent`() {
        val viewport = viewport()
        viewport.zoomBy(2f)
        // 4000 px tall in a 1000 px view: 60 % of the view forces 0.15,
        // less than the scale the user was already at.
        viewport.focusOn(Rect(0f, 0f, 300f, 4000f))
        assertEquals(0.15f, viewport.scale, 0.001f)
    }

    @Test
    fun `restore returns the saved zoom and offset`() {
        val viewport = viewport()
        viewport.zoomBy(2f)
        val snapshot = viewport.snapshot()
        viewport.focusOn(Rect(100f, 100f, 200f, 200f))
        viewport.restore(snapshot)
        assertEquals(snapshot.scale, viewport.scale, 0.001f)
        assertEquals(snapshot.offset.x, viewport.offset.x, 0.01f)
        assertEquals(snapshot.offset.y, viewport.offset.y, 0.01f)
    }
}
