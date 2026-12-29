package com.gregmking.modemade.music.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.music.R

/**
 * Moves a row up and down its list, at the row's end. [drag] is what a finger does with it. TalkBack and
 * switch access move the row one place at a time instead, whichever ways are given.
 */
@Composable
internal fun MusicDragHandle(drag: Modifier, onMoveUp: (() -> Unit)?, onMoveDown: (() -> Unit)?) {
    val label = stringResource(R.string.ui_music_reorder)
    val up = stringResource(R.string.ui_music_move_up)
    val down = stringResource(R.string.ui_music_move_down)
    // The touch is the handle's alone: the row under it doesn't swipe or open its menu.
    Box(Modifier.size(48.dp).pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() } }.then(drag)
        .semantics(mergeDescendants = true) {
            contentDescription = label
            customActions = listOfNotNull(
                onMoveUp?.let { CustomAccessibilityAction(up) { it(); true } },
                onMoveDown?.let { CustomAccessibilityAction(down) { it(); true } })
        }, contentAlignment = Alignment.Center) { AppSymbol(UiSymbol.DragHandle) }
}
