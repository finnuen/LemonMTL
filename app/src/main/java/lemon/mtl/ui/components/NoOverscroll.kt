package lemon.mtl.ui.components

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * Sheet content without the stretch (or glow) overscroll.
 *
 * Inside a modal bottom sheet the stretch reads as the sheet fighting its own
 * drag: a swipe that runs past the end of the list bounces the content while
 * the sheet itself stays put, which looks like a jitter. A scroll that ends
 * simply stops instead.
 */
@Composable
fun NoOverscroll(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalOverscrollFactory provides null) {
        content()
    }
}
