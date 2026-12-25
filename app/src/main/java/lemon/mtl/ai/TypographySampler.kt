package lemon.mtl.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.app.ActivityManager
import kotlinx.coroutines.CancellationException
import org.tensorflow.lite.Interpreter
import lemon.mtl.domain.Rotation
import lemon.mtl.domain.DEFAULT_UNION_COVERAGE
import lemon.mtl.domain.unionBoxIndices
import lemon.mtl.model.Box
import lemon.mtl.model.Pt
import lemon.mtl.model.Region
import lemon.mtl.model.RegionKind
import lemon.mtl.model.TextLayer
import lemon.mtl.model.TextRole
import lemon.mtl.model.Typography
import lemon.mtl.model.WritingMode
import lemon.mtl.model.newId
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object TypographySampler {

    fun sample(source: Bitmap, box: Box): Typography {
        val left = box.left.toInt().coerceIn(0, source.width - 1)
        val top = box.top.toInt().coerceIn(0, source.height - 1)
        val right = box.right.toInt().coerceIn(left + 1, source.width)
        val bottom = box.bottom.toInt().coerceIn(top + 1, source.height)
        val width = right - left
        val height = bottom - top
        if (width <= 0 || height <= 0) return Typography()

        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, left, top, width, height)

        // Background: median of the border band.
        val border = ArrayList<Int>(width * 4 + height * 4)
        for (x in 0 until width) {
            border += pixels[x]
            border += pixels[(height - 1) * width + x]
        }
        for (y in 0 until height) {
            border += pixels[y * width]
            border += pixels[y * width + width - 1]
        }
        val background = medianColor(border)

        // Fill: the most common colour that is far enough from the background.
        val buckets = HashMap<Int, Int>()
        for (color in pixels) {
            if (distance(color, background) < 96 * 96) continue
            val key = (Color.red(color) shr 3 shl 10) or (Color.green(color) shr 3 shl 5) or (Color.blue(color) shr 3)
            buckets[key] = (buckets[key] ?: 0) + 1
        }
        val dominant = buckets.maxByOrNull { it.value }?.key
        val fill = if (dominant != null) {
            val red = ((dominant shr 10) and 31) shl 3
            val green = ((dominant shr 5) and 31) shl 3
            val blue = (dominant and 31) shl 3
            Color.rgb(red, green, blue)
        } else {
            // No contrasting cluster: use the extreme that is furthest from the
            // background, so white lettering on black still reads as white.
            if (luminance(background) > 128 * 256) Color.BLACK else Color.WHITE
        }

        val ink = snap(fill)
        return Typography(
            color = 0xFF000000L or (ink.toLong() and 0xFFFFFFL),
            strokeColor = 0xFFFFFFFF,
            strokeWidth = 0f,
            alignment = lemon.mtl.model.Align.CENTER,
            writingMode = WritingMode.AUTO,
            autoFit = true,
        )
    }

    private fun snap(color: Int): Int {
        val value = luminance(color)
        return when {
            value <= 64 * 256 -> Color.BLACK
            value >= 191 * 256 -> Color.WHITE
            else -> color
        }
    }

    private fun luminance(color: Int): Int =
        54 * Color.red(color) + 183 * Color.green(color) + 19 * Color.blue(color)

    private fun distance(a: Int, b: Int): Int {
        val dr = Color.red(a) - Color.red(b)
        val dg = Color.green(a) - Color.green(b)
        val db = Color.blue(a) - Color.blue(b)
        return dr * dr + dg * dg + db * db
    }

    private fun medianColor(colors: List<Int>): Int {
        if (colors.isEmpty()) return Color.WHITE
        val reds = IntArray(colors.size) { Color.red(colors[it]) }.also { it.sort() }
        val greens = IntArray(colors.size) { Color.green(colors[it]) }.also { it.sort() }
        val blues = IntArray(colors.size) { Color.blue(colors[it]) }.also { it.sort() }
        val middle = colors.size / 2
        return Color.rgb(reds[middle], greens[middle], blues[middle])
    }
}
