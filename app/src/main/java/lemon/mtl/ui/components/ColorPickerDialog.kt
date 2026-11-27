package lemon.mtl.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The colour box from koharu's desktop panel: a saturation/value square, a hue
 * bar, an opacity slider, the hex value and presets. Slide to 0 % for a fill
 * with no colour (an outline you want hidden).
 */
@Composable
fun ColorPickerDialog(
    initial: Long,
    onDismiss: () -> Unit,
    onPick: (Long) -> Unit,
) {
    val colors = LocalLemon.current
    val start = remember(initial) { FloatArray(3).also { AndroidColor.colorToHSV(initial.toInt(), it) } }
    var hue by remember(initial) { mutableFloatStateOf(start[0]) }
    var saturation by remember(initial) { mutableFloatStateOf(start[1]) }
    var brightness by remember(initial) { mutableFloatStateOf(start[2]) }
    // Opacity is part of the colour, not a separate switch: the Transparent
    // row is simply the slider at zero.
    var alpha by remember(initial) {
        mutableFloatStateOf((((initial ushr 24) and 0xFFL).toFloat() / 255f).coerceIn(0f, 1f))
    }
    var hex by remember(initial) {
        mutableStateOf(String.format("#%06X", initial.toInt() and 0xFFFFFF))
    }

    fun pushHsv() {
        val color = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, brightness))
        hex = String.format("#%06X", color and 0xFFFFFF)
    }

    fun pushHex(text: String) {
        val cleaned = text.trim().removePrefix("#")
        if (cleaned.length != 6) return
        val value = cleaned.toLongOrNull(16) ?: return
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(value.toInt() or (0xFF shl 24), hsv)
        hue = hsv[0]
        saturation = hsv[1]
        brightness = hsv[2]
        hex = String.format("#%06X", value)
    }

    fun result(): Long {
        val a = (alpha * 255f).roundToInt().coerceIn(0, 255).toLong()
        val rgb = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, brightness)).toLong() and 0xFFFFFFL
        return (a shl 24) or rgb
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Colour", style = LemonType.heading) },
        text = {
            Column {
                // Saturation (x) / value (y) square.
                var squareSize by remember { mutableStateOf(Offset.Zero) }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                if (squareSize.x > 0f) {
                                    saturation = (offset.x / squareSize.x).coerceIn(0f, 1f)
                                    brightness = 1f - (offset.y / squareSize.y).coerceIn(0f, 1f)
                                    pushHsv()
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                if (squareSize.x > 0f) {
                                    saturation = (change.position.x / squareSize.x).coerceIn(0f, 1f)
                                    brightness = 1f - (change.position.y / squareSize.y).coerceIn(0f, 1f)
                                    pushHsv()
                                }
                                change.consume()
                            }
                        },
                ) {
                    Canvas(Modifier.fillMaxWidth().height(170.dp)) {
                        squareSize = Offset(size.width, size.height)
                        val pure = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
                        drawRect(Brush.horizontalGradient(listOf(Color.White, pure)))
                        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                        val center = Offset(size.width * saturation, size.height * (1f - brightness))
                        drawCircle(Color.White, radius = 8f, center = center, style = Stroke(2f))
                        drawCircle(Color.Black, radius = 9.5f, center = center, style = Stroke(1.5f))
                    }
                }
                Spacer(Modifier.height(12.dp))
                // Hue bar.
                var hueWidth by remember { mutableFloatStateOf(0f) }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                if (hueWidth > 0f) {
                                    hue = (offset.x / hueWidth).coerceIn(0f, 1f) * 360f
                                    pushHsv()
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                if (hueWidth > 0f) {
                                    hue = (change.position.x / hueWidth).coerceIn(0f, 1f) * 360f
                                    pushHsv()
                                }
                                change.consume()
                            }
                        },
                ) {
                    Canvas(Modifier.fillMaxWidth().height(24.dp)) {
                        hueWidth = size.width
                        drawRect(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Red, Color.Yellow, Color.Green,
                                    Color.Cyan, Color.Blue, Color.Magenta, Color.Red,
                                ),
                            ),
                        )
                        val x = size.width * (hue / 360f)
                        drawCircle(Color.White, radius = 7f, center = Offset(x, size.height / 2f), style = Stroke(2f))
                        drawCircle(Color.Black, radius = 8.5f, center = Offset(x, size.height / 2f), style = Stroke(1f))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Opacity",
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                        modifier = Modifier.width(56.dp),
                    )
                    Slider(
                        value = alpha,
                        onValueChange = { alpha = it },
                        valueRange = 0f..1f,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${(alpha * 100f).roundToInt()}%",
                        style = LemonType.tiny,
                        color = colors.foreground,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(40.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(110.dp)) {
                        LemonTextField(
                            value = hex,
                            onValueChange = {
                                hex = it
                                pushHex(it)
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (alpha == 0f) Color.Transparent else Color(result()))
                            .border(1.dp, colors.border, CircleShape),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PRESETS.forEach { preset ->
                        Box(
                            Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(preset))
                                .border(1.dp, colors.border, CircleShape)
                                .clickable {
                                    val hsv = FloatArray(3)
                                    AndroidColor.colorToHSV(preset.toInt(), hsv)
                                    hue = hsv[0]
                                    saturation = hsv[1]
                                    brightness = hsv[2]
                                    alpha = 1f
                                    pushHsv()
                                },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(result()); onDismiss() }) {
                Text("Apply", color = colors.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.mutedForeground)
            }
        },
    )
}

private val PRESETS = listOf(
    0xFF000000L, 0xFFFFFFFFL, 0xFFD32F2FL, 0xFF1565C0L, 0xFF2E7D32L, 0xFFF9A825L,
)
