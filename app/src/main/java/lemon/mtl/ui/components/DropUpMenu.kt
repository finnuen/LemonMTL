package lemon.mtl.ui.components

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.PopupPositionProvider

/**
 * Pins a menu's bottom-right corner to the anchor's top-right corner: the menu
 * opens **above** the control that owns it and grows leftwards, so it hangs
 * under its own button instead of at the left edge of the row around it.
 *
 * Compose's `DropdownMenu` anchors to its parent layout node's start edge, so a
 * menu emitted beside a full-width row opened at the row's left, nowhere near
 * the button that was pressed. Emit the `Popup` inside a `Box` around the
 * button alone, with this provider.
 *
 * The sheet's stage drop-ups use this as it is: they sit near the bottom of the
 * window, where a menu always has room above it.
 */
object DropUpPosition : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val x = (anchorBounds.right - popupContentSize.width).coerceIn(0, maxX)
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        val y = (anchorBounds.top - popupContentSize.height).coerceIn(0, maxY)
        return IntOffset(x, y)
    }
}

/**
 * Like [DropUpOrDownPosition], but lines the popup's start edge up with the
 * anchor's start edge instead of its right edge. A full-width field's drop-up
 * uses this so the list opens under the field's left side, where the current
 * value is read, rather than hanging off the field's right edge (1.446).
 */
object DropUpStartOrDownPosition : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val desiredX = when (layoutDirection) {
            LayoutDirection.Ltr -> anchorBounds.left
            LayoutDirection.Rtl -> anchorBounds.right - popupContentSize.width
        }
        val x = desiredX.coerceIn(0, maxX)
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        val above = anchorBounds.top - popupContentSize.height
        val below = anchorBounds.bottom
        val y = when {
            above >= 0 -> above
            below + popupContentSize.height <= windowSize.height -> below
            else -> above.coerceIn(0, maxY)
        }
        return IntOffset(x, y)
    }
}

/**
 * [DropUpPosition], with one fallback: a menu taller than the space above its
 * anchor opens below it instead, because clamping it would leave the menu
 * covering the very row the user just pressed. A list that scrolls to the top
 * of the screen needs this; the sheet's drop-ups do not.
 */
object DropUpOrDownPosition : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val x = (anchorBounds.right - popupContentSize.width).coerceIn(0, maxX)
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        val above = anchorBounds.top - popupContentSize.height
        val below = anchorBounds.bottom
        val y = when {
            above >= 0 -> above
            below + popupContentSize.height <= windowSize.height -> below
            else -> above.coerceIn(0, maxY)
        }
        return IntOffset(x, y)
    }
}
