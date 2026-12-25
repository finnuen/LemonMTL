package lemon.mtl.ui.settings

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import lemon.mtl.ai.CustomEndpoint
import lemon.mtl.ai.ProviderFallback
import lemon.mtl.ai.Providers
import lemon.mtl.domain.literalText
import lemon.mtl.ui.components.AlertDialog
import lemon.mtl.ui.components.DialogContentMaxHeight
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.Text
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The fallback chain: provider-plus-model entries tried in order after the
 * main provider. Each row shows the provider label and its model; tap a row to
 * edit that entry's key/model, hold and drag to reorder, and use the trash to
 * remove it. Enable/Disable sits left of Close; Disable uses the destructive
 * red and resets the primary to the default provider (DeepSeek) with
 * deepseek-flash while keeping these saved rows.
 */
@Composable
internal fun ProviderFallbackDialog(
    fallbackEntries: List<ProviderFallback>,
    fallbackEnabled: Boolean,
    customEndpoints: List<CustomEndpoint>,
    onEdit: (ProviderFallback) -> Unit,
    onRemove: (ProviderFallback) -> Unit,
    onReorder: (List<ProviderFallback>) -> Unit,
    onAddProvider: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val rowHeight = 44.dp
    val rowHeightPx = with(density) { rowHeight.toPx() }
    var order by remember { mutableStateOf(fallbackEntries) }
    var draggingEntry by remember { mutableStateOf<ProviderFallback?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var suppressClickUntil by remember { mutableLongStateOf(0L) }
    val currentOnEdit by rememberUpdatedState(onEdit)
    val currentOnRemove by rememberUpdatedState(onRemove)
    val currentOnReorder by rememberUpdatedState(onReorder)

    LaunchedEffect(fallbackEntries) { order = fallbackEntries }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Provider fallback", style = LemonType.heading) },
        text = {
            Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                Text(
                    "Tried in order after the chosen provider. Tap to edit; hold and drag to reorder.",
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                    modifier = Modifier.padding(start = 14.dp),
                )
                Spacer(Modifier.height(6.dp))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .scrollIndicator(scroll)
                        .padding(start = 14.dp)
                        .verticalScroll(scroll),
                ) {
                    if (order.isEmpty()) {
                        Text(
                            "No fallback providers yet.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                    } else {
                        order.forEachIndexed { index, entry ->
                            key(entry.providerId, entry.model) {
                            val providerId = entry.providerId
                            val label = Providers.labelOf(providerId, customEndpoints)
                            val dragging = draggingEntry == entry
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(rowHeight)
                                    .zIndex(if (dragging) 1f else 0f)
                                    .graphicsLayer {
                                        translationY = if (dragging) dragOffset else 0f
                                    }
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (dragging) colors.accent else Color.Transparent),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .pointerInput(entry) {
                                            awaitEachGesture {
                                                val down = awaitFirstDown(requireUnconsumed = false)
                                                var consumed = false
                                                val result = withTimeoutOrNull(
                                                    viewConfiguration.longPressTimeoutMillis,
                                                ) {
                                                    while (true) {
                                                        val event = awaitPointerEvent()
                                                        val change = event.changes
                                                            .firstOrNull { it.id == down.id }
                                                        if (change == null || !change.pressed) {
                                                            return@withTimeoutOrNull true
                                                        }
                                                        if (change.isConsumed) {
                                                            consumed = true
                                                            return@withTimeoutOrNull false
                                                        }
                                                        val distance = (change.position - down.position)
                                                            .getDistance()
                                                        if (distance > viewConfiguration.touchSlop) {
                                                            return@withTimeoutOrNull false
                                                        }
                                                    }
                                                    @Suppress("UNREACHABLE_CODE")
                                                    false
                                                }
                                                if (consumed) return@awaitEachGesture
                                                if (result == true) {
                                                    if (SystemClock.uptimeMillis() >= suppressClickUntil) {
                                                        currentOnEdit(entry)
                                                    }
                                                    return@awaitEachGesture
                                                }
                                                if (result == false) return@awaitEachGesture

                                                draggingEntry = entry
                                                dragOffset = 0f
                                                haptics.performHapticFeedback(
                                                    HapticFeedbackType.LongPress,
                                                )
                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    val change = event.changes
                                                        .firstOrNull { it.id == down.id }
                                                    if (change == null || !change.pressed) break
                                                    change.consume()
                                                    dragOffset +=
                                                        change.position.y - change.previousPosition.y
                                                    val current = order.indexOf(entry)
                                                    if (current >= 0) {
                                                        val rebuilt = order.toMutableList()
                                                        if (dragOffset >= rowHeightPx / 2f &&
                                                            current < rebuilt.lastIndex
                                                        ) {
                                                            val moved = rebuilt.removeAt(current)
                                                            rebuilt.add(current + 1, moved)
                                                            order = rebuilt
                                                            dragOffset -= rowHeightPx
                                                        } else if (dragOffset <= -rowHeightPx / 2f &&
                                                            current > 0
                                                        ) {
                                                            val moved = rebuilt.removeAt(current)
                                                            rebuilt.add(current - 1, moved)
                                                            order = rebuilt
                                                            dragOffset += rowHeightPx
                                                        }
                                                    }
                                                }
                                                draggingEntry = null
                                                dragOffset = 0f
                                                suppressClickUntil = SystemClock.uptimeMillis() + 250L
                                                currentOnReorder(order)
                                            }
                                        }
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            "${index + 1}.",
                                            style = LemonType.small,
                                            color = colors.mutedForeground,
                                            modifier = Modifier.width(22.dp),
                                        )
                                        Text(
                                            literalText(
                                                if (entry.model.isNotBlank()) {
                                                    "$label \u00B7 ${entry.model}"
                                                } else {
                                                    label
                                                },
                                            ),
                                            style = LemonType.body,
                                            color = colors.foreground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                GhostIconButton(
                                    icon = Icons.Filled.Delete,
                                    contentDescription = "Remove $label from fallback",
                                    size = 30,
                                    onClick = { currentOnRemove(entry) },
                                )
                            }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Column(Modifier.padding(start = 14.dp)) {
                    OutlineButton("Add provider", Modifier.fillMaxWidth()) {
                        onAddProvider()
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { onToggleEnabled(!fallbackEnabled) }) {
                Text(
                    if (fallbackEnabled) "Disable fallback" else "Enable fallback",
                    color = if (fallbackEnabled) colors.destructive else colors.primary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = colors.primary) }
        },
        containerColor = colors.popover,
    )
}
