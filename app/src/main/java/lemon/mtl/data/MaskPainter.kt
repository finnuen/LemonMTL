package lemon.mtl.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import lemon.mtl.model.Box
import lemon.mtl.model.Page

/**
 * Clears the inpaint mask under an eraser stroke (1.296).
 *
 * The eraser used to put the artwork back and leave the mask alone, so the
 * page looked restored while the next Inpainting still found a hole there. The
 * mask is white where the model fills and black elsewhere, so an erase is a
 * black rectangle in the stroke's boxes. A new file per write, like every other
 * mask write: undo points at the mask it replaced.
 */
object MaskPainter {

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
