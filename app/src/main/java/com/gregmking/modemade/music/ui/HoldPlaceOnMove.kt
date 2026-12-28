package com.gregmking.modemade.music.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember

/**
 * Keeps [list] where it is when its rows only change order. Left alone, a list follows its first
 * visible row by key, so moving that row later scrolls down after it and hides the one that took
 * its place. Rows coming or going, as when the song changes, still keep the list on the same row.
 * A drag moves the list itself, so nothing is held while [dragging].
 */
@Composable
internal fun HoldPlaceOnMove(list: LazyListState, keys: List<Any>, dragging: Boolean = false) {
    val shown = remember(list) { arrayOf(keys) }
    // Runs before the changed rows are measured, so the list never draws in the wrong place.
    SideEffect {
        val before = shown[0]
        shown[0] = keys
        if (!dragging && before != keys && before.size == keys.size && before.toSet() == keys.toSet()) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
    }
}
