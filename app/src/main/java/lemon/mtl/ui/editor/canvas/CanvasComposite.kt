package lemon.mtl.ui.editor.canvas

import android.graphics.Bitmap
import android.graphics.Canvas as NativeCanvas
import android.graphics.Color as NativeColor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import lemon.mtl.model.Page
import lemon.mtl.model.TextDefaults
import lemon.mtl.render.PageRenderer
import lemon.mtl.render.TextHit

/**
 * One page-sized composite, double buffered.
 *
 * [render] draws into the buffer that is not on screen and [publish] swaps it
 * in on the main thread, so a background render never writes pixels into the
 * bitmap the draw pass is reading.
 */
class CanvasComposite(val width: Int, val height: Int) {

    /** A finished back-buffer render, with the text areas it recorded. */
    class Rendered(val buffer: Int, val hits: Map<String, TextHit>)

    private val buffers = ArrayList<Bitmap>(2)
    private var front = -1

    var image by mutableStateOf<ImageBitmap?>(null)
        private set
    var version by mutableIntStateOf(0)
        private set

    /**
     * Where each layer's text was drawn, in page pixels, for tap-to-select.
     * Published with the pixels so a tap never uses areas from a page that is
     * no longer on screen.
     */
    var textHits: Map<String, TextHit> = emptyMap()
        private set

    private fun buffer(index: Int): Bitmap {
        while (buffers.size <= index) {
            buffers.add(
                Bitmap.createBitmap(
                    width.coerceAtLeast(1),
                    height.coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                ),
            )
        }
        return buffers[index]
    }

    /** Draws the page into the back buffer and records the text hit areas. */
    fun render(
        context: android.content.Context,
        page: Page,
        source: Bitmap?,
        cleanup: Bitmap?,
        fontStack: List<String>,
        hiddenTextId: String?,
        defaults: TextDefaults,
        cleanupAlpha: Float = 1f,
        cleanupTint: Int? = null,
        /** The mask layer's wash, in page space; null when its eye is shut. */
        maskOverlay: Bitmap? = null,
        /** How strongly the mask wash is drawn, 0-1 (1.239). */
        maskAlpha: Float = 1f,
    ): Rendered {
        val back = if (front == 0) 1 else 0
        val target = buffer(back)
        val canvas = NativeCanvas(target)
        canvas.drawColor(NativeColor.WHITE)
        val hits = LinkedHashMap<String, TextHit>()
        PageRenderer.draw(
            canvas,
            context,
            page,
            source,
            cleanup,
            fontStack,
            hiddenTextId,
            defaults = defaults,
            hits = hits,
            cleanupAlpha = cleanupAlpha,
            cleanupTint = cleanupTint,
        )
        if (maskOverlay != null) {
            // Above the text on purpose: the mask is what the fill will
            // remove, and its lettering must stay visible under it.
            canvas.drawBitmap(
                maskOverlay,
                null,
                android.graphics.Rect(0, 0, target.width, target.height),
                android.graphics.Paint().apply {
                    isFilterBitmap = true
                    alpha = (maskAlpha.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
                },
            )
        }
        return Rendered(back, hits)
    }

    /** Main thread: shows the buffer [render] filled. */
    fun publish(rendered: Rendered) {
        front = rendered.buffer
        image = buffer(rendered.buffer).asImageBitmap()
        textHits = rendered.hits
        version++
    }

    /** Colour under a page-space point, as 0xFFRRGGBB. */
    fun sample(point: Offset): Long? {
        if (front < 0) return null
        val target = buffers[front]
        val x = point.x.toInt()
        val y = point.y.toInt()
        if (x < 0 || y < 0 || x >= target.width || y >= target.height) return null
        return 0xFF000000L or (target.getPixel(x, y).toLong() and 0xFFFFFFL)
    }
}
