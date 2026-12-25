package lemon.mtl.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import lemon.mtl.ai.TextMask
import lemon.mtl.model.Box
import lemon.mtl.model.Page

/**
 * Writes clean or inpaint strokes into the page's mask (1.296, 1.541, 1.542).
 *
 * The mask is white where the model fills and black elsewhere: the eraser
 * clears the mask under its stroke (1.296), the paint brush marks white over
 * the area it paints (1.541), and the Remove brush adds its successfully
 * inpainted area (1.542). A new file per write, like every other mask write:
 * undo points at the mask it replaced.
 */
object MaskPainter {

    /**
     * Marks [boxes] white in the page's mask, for a paint-brush stroke (1.541)
     * or a successful Remove-brush fill (1.542).
     *
     * An existing mask is copied and the stroke added to it at the mask's own
     * scale. A page with no mask yet gets a new half-page mask (the scale
     * detection and the remove brush use, [TextMask.SCALE]) filled black and
     * then painted white under the stroke. Returns the new mask file name, or
     * null when the boxes are empty.
     */
    fun paint(
        projects: ProjectRepository,
        projectId: String,
        page: Page,
        boxes: List<Pair<Box, Float>>,
    ): String? {
        if (boxes.isEmpty()) return null
        val current = projects.maskBitmap(projectId, page)
        val mask = if (current != null) {
            current.copy(Bitmap.Config.ARGB_8888, true) ?: return null
        } else {
            val width = (page.width * TextMask.SCALE).toInt().coerceAtLeast(1)
            val height = (page.height * TextMask.SCALE).toInt().coerceAtLeast(1)
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawColor(Color.BLACK)
            }
        }
        val canvas = Canvas(mask)
        val scaleX = mask.width.toFloat() / page.width
        val scaleY = mask.height.toFloat() / page.height
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        for ((box, radius) in boxes) {
            canvas.drawRoundRect(
                box.left * scaleX,
                box.top * scaleY,
                box.right * scaleX,
                box.bottom * scaleY,
                radius * scaleX,
                radius * scaleY,
                paint,
            )
        }
        val target = projects.newMaskFile(projectId, page.id)
        target.outputStream().use { mask.compress(Bitmap.CompressFormat.PNG, 100, it) }
        mask.recycle()
        projects.invalidate(page)
        return target.name
    }

    /**
     * Returns the new mask file name, or null when the page carries no mask or
     * there is nothing to write.
     */
    fun erase(
        projects: ProjectRepository,
        projectId: String,
        page: Page,
        boxes: List<Pair<Box, Float>>,
    ): String? {
        if (boxes.isEmpty()) return null
        val current = projects.maskBitmap(projectId, page) ?: return null
        val mask = current.copy(Bitmap.Config.ARGB_8888, true) ?: return null
        val canvas = Canvas(mask)
        // The mask is stored at its own scale, not the page's: map the stroke
        // through the bitmap's size so a half-scale mask is cleared where the
        // finger was.
        val scaleX = mask.width.toFloat() / page.width
        val scaleY = mask.height.toFloat() / page.height
        val paint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = false
        }
        for ((box, _) in boxes) {
            canvas.drawRect(
                box.left * scaleX,
                box.top * scaleY,
                box.right * scaleX,
                box.bottom * scaleY,
                paint,
            )
        }
        val target = projects.newMaskFile(projectId, page.id)
        target.outputStream().use { mask.compress(Bitmap.CompressFormat.PNG, 100, it) }
        mask.recycle()
        projects.invalidate(page)
        return target.name
    }

    /**
     * The same erase for boxes with no angle: a deleted text box's held trash
     * clears the mask under the boxes it leaves (1.342).
     */
    fun eraseBoxes(
        projects: ProjectRepository,
        projectId: String,
        page: Page,
        boxes: List<Box>,
    ): String? = erase(projects, projectId, page, boxes.map { it to 0f })
}
