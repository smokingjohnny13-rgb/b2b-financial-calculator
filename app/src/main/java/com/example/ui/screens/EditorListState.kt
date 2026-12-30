package com.example.ui.screens

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Undo only the automatic movement made to reveal the cursor, never a user's drag. */
@Composable
internal fun rememberEditorListState(): LazyListState {
    val state = rememberLazyListState()
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(state, keyboard, density) {
        var anchor: Pair<Int, Int>? = null
        launch {
            state.interactionSource.interactions.collect { event ->
                if (event is DragInteraction.Start) anchor = null
            }
        }
        snapshotFlow { keyboard.getBottom(density) > 0 }.collectLatest { visible ->
            if (visible) {
                anchor = state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset
            } else if (anchor != null) {
                // Let the parent finish applying its final inset before restoring.
                withFrameNanos { }
                val (index, offset) = anchor ?: return@collectLatest
                anchor = null
                if (index < state.layoutInfo.totalItemsCount &&
                    (index != state.firstVisibleItemIndex || offset != state.firstVisibleItemScrollOffset)) {
                    state.scrollToItem(index, offset)
                }
            }
        }
    }
    return state
}
