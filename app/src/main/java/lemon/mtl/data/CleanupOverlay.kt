package lemon.mtl.data

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import lemon.mtl.model.Box

/**
 * Erases the areas a deleted text box took with it (1.206).
 *
 * The overlay file is never rewritten for a delete - the page records the
 * rectangles and `PageRenderer` skips them. That is only safe while the file
 * is left alone: a stroke or a box-scope fill composites a *new* overlay onto
 * the old one, so it has to erase these rectangles first or the old fill would
 * come back the moment the new overlay replaces the list.
 */
object CleanupOverlay {

    fun erase(canvas: Canvas, boxes: List<Box>) {
        if (boxes.isEmpty()) return
        val paint = Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            isAntiAlias = false
        }
        for (box in boxes) {
            canvas.drawRect(box.left, box.top, box.right, box.bottom, paint)
        }
    }
}
