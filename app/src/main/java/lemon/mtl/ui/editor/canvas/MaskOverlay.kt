package lemon.mtl.ui.editor.canvas

import android.graphics.Bitmap
import android.graphics.Color

/**
 * The stored mask as a see-through wash: a tinted pixel where the fill will
 * run, clear everywhere else.
 *
 * The mask itself is white on opaque black, so drawing it as it is would cover
 * the page with a black rectangle and show the lettering nowhere. The Properties
 * mask layer's eye shows this instead; an export never draws it.
 *
 * [color] is 0xFFRRGGBB, [alpha] 0-255. The source bitmap is not recycled: the
 * caller owns it. The wash is built opaque and [CanvasComposite] applies the
 * mask opacity when it draws it, so the slider does not rebuild a page-sized
 * bitmap on every movement (1.239).
 */
fun maskOverlay(mask: Bitmap, color: Int, alpha: Int = 255): Bitmap {
    val width = mask.width
    val height = mask.height
    val pixels = IntArray(width * height)
    mask.getPixels(pixels, 0, width, 0, 0, width, height)
    val wash = (alpha.coerceIn(0, 255) shl 24) or (color and 0xFFFFFF)
    for (index in pixels.indices) {
        pixels[index] = if (Color.red(pixels[index]) >= 127) wash else 0
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}
