package com.gregmking.modemade.music.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performTouchInput

/** Drags the first song in a list down by its handle, past [rows] others. */
internal fun ComposeTestRule.dragFirstHandleDown(rows: Float) {
    val handles = onAllNodesWithContentDescription("Reorder")
    val first = handles[0].fetchSemanticsNode().boundsInRoot
    val rowHeight = handles[1].fetchSemanticsNode().boundsInRoot.top - first.top
    val handle = first.center
    // Frames pass between touches, as they do under a finger, so the row redraws mid-drag.
    fun touch(block: TouchInjectionScope.() -> Unit) {
        onAllNodes(isRoot()).onLast().performTouchInput(block)
        waitForIdle()
    }
    touch { down(handle) }
    repeat(20) { touch { moveBy(Offset(0f, rowHeight * rows / 20)) } }
    touch { up() }
}
