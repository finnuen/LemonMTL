package lemon.mtl.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import lemon.mtl.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import lemon.mtl.model.Box
import lemon.mtl.model.TextDefaults
import lemon.mtl.model.TextLayer
import lemon.mtl.render.FontProvider
import lemon.mtl.render.PageRenderer
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The selected textbox drawn by the same renderer as the canvas, at the box's
 * own aspect, updated as the typography or the text changes. It sits above the
 * source field so a font or colour change is visible while it is made.
 */
@Composable
fun TextboxPreview(
    layer: TextLayer?,
    fontStack: List<String>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = LocalLemon.current
    val text = layer?.let { it.text.ifBlank { it.source } }.orEmpty()
    val fontRevision by FontProvider.revision.collectAsState()

    val art by produceState<PreviewArt?>(
        null,
        layer?.id,
        text,
        layer?.typography,
        layer?.angle,
        layer?.box,
        fontStack,
        colors.primary,
        fontRevision,
    ) {
        value = withContext(Dispatchers.Default) {
            val current = layer ?: return@withContext null
            if (text.isBlank()) return@withContext null
            val width = current.box.width.toInt().coerceIn(16, 900)
            val height = current.box.height.toInt().coerceIn(16, 900)
            val preview = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(preview)
            val frame = Box(0f, 0f, width.toFloat(), height.toFloat())
            // The renderer draws `translation`; copy it in so the preview shows
            // the text being edited even before it is committed.
            val sample = current.copy(box = frame, autoFrame = false, translation = text)
            PageRenderer.drawTextLayer(canvas, context, sample, frame, fontStack, TextDefaults())
            // The textbox frame, in the primary the canvas uses around a
            // selected box. Thick enough to survive the thumbnail's scale.
            val stroke = max(3f, min(width, height) * 0.015f)
            val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                color = colors.primary.toArgb()
            }
            val inset = stroke / 2f
            canvas.drawRect(inset, inset, width - inset, height - inset, border)
            PreviewArt(current, text, fontStack, fontRevision, colors.primary, preview)
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFFBDBDBD))
            .border(1.dp, colors.input, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        val image = art?.takeIf {
            it.layer == layer &&
                it.text == text &&
                it.fontStack == fontStack &&
                it.fontRevision == fontRevision &&
                it.primary == colors.primary
        }?.bitmap
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = "Text box preview",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp),
                contentScale = ContentScale.Fit,
            )
        } else if (layer != null) {
            Text(
                "No text to preview",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
        }
    }
}

private data class PreviewArt(
    val layer: TextLayer,
    val text: String,
    val fontStack: List<String>,
    val fontRevision: Int,
    val primary: Color,
    val bitmap: Bitmap,
)
