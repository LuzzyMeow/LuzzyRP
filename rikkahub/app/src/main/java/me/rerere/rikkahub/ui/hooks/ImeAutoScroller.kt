package me.rerere.rikkahub.ui.hooks

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

@Composable
fun ImeLazyListAutoScroller(
    lazyListState: LazyListState,
) {
    val ime = WindowInsets.ime
    val localDensity = LocalDensity.current
    var imeHeigh by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        snapshotFlow {
            ime.getBottom(localDensity)
        }.collectLatest { keyboardHeight ->
            // Wait until the inset animation settles so a single keyboard transition does not
            // start a list scroll for every intermediate frame.
            delay(80)
            val previousHeight = imeHeigh
            imeHeigh = keyboardHeight
            if (keyboardHeight <= 0 || keyboardHeight == previousHeight) return@collectLatest

            // Inset animation emits many intermediate heights. Only follow an increasing IME,
            // and only if the newest list item is already at the visible bottom edge.
            val layout = lazyListState.layoutInfo
            val lastItem = layout.visibleItemsInfo.lastOrNull()
            val atBottom = lastItem != null &&
                lastItem.index >= layout.totalItemsCount - 1 &&
                lastItem.offset + lastItem.size <= layout.viewportEndOffset + 2
            if (atBottom && keyboardHeight > previousHeight) {
                lazyListState.scrollBy((keyboardHeight - previousHeight).toFloat())
            }
        }
    }
}
