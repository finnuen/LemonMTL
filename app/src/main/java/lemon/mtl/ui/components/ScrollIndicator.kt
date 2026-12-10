package lemon.mtl.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import lemon.mtl.domain.scrollThumb
import lemon.mtl.domain.scrollThumbForItems
import lemon.mtl.ui.theme.LocalLemon

/** How thick the thumb is, how far it sits from the edge and its shortest length. */
private val BAR_WIDTH = 3.dp
private val BAR_INSET = 2.dp
private val BAR_MIN_LENGTH = 24.dp

/**
 * A thin scroll thumb drawn over a scrolling container.
 *
 * It is visual only: the draw modifier takes no pointer input, so the list or
 * column underneath keeps the whole gesture. The host puts it **before** the
 * `verticalScroll` in the modifier chain, which keeps the thumb on the viewport
 * while the content moves under it, and leaves it a gutter (1.241).
 */
@Composable
fun Modifier.scrollIndicator(state: ScrollState): Modifier {
    val tint = LocalLemon.current.mutedForeground.copy(alpha = 0.4f)
    return drawWithContent {
        drawContent()
        val inset = BAR_INSET.toPx()
        val thumb = scrollThumb(
            track = size.height - inset * 2,
            viewport = state.viewportSize,
            content = state.maxValue + state.viewportSize,
            value = state.value,
            minLength = BAR_MIN_LENGTH.toPx(),
        ) ?: return@drawWithContent
        val width = BAR_WIDTH.toPx()
        drawRoundRect(
            color = tint,
            topLeft = Offset(inset, inset + thumb.top),
            size = Size(width, thumb.length),
            cornerRadius = CornerRadius(width / 2f),
        )
    }
}

/**
 * The same thumb for a [LazyListState]: the visible-item count sizes it and the
 * first visible item positions it, close enough for a visual hint and without a
 * layout pass of its own (1.241).
 */
@Composable
fun Modifier.scrollIndicator(state: LazyListState): Modifier {
    val tint = LocalLemon.current.mutedForeground.copy(alpha = 0.4f)
    return drawWithContent {
        drawContent()
        val info = state.layoutInfo
        val inset = BAR_INSET.toPx()
        val thumb = scrollThumbForItems(
            track = size.height - inset * 2,
            total = info.totalItemsCount,
            visible = info.visibleItemsInfo.size,
            first = state.firstVisibleItemIndex,
            minLength = BAR_MIN_LENGTH.toPx(),
        ) ?: return@drawWithContent
        val width = BAR_WIDTH.toPx()
        drawRoundRect(
            color = tint,
            topLeft = Offset(inset, inset + thumb.top),
            size = Size(width, thumb.length),
            cornerRadius = CornerRadius(width / 2f),
        )
    }
}
