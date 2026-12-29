package com.gregmking.modemade.music.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.gregmking.modemade.design.api.LocalDockPadding
import com.gregmking.modemade.design.api.LocalPageTop
import com.gregmking.modemade.design.api.Modemade

/** Around a page's list. It starts under the page's header, and its last row can scroll clear of a dock. */
@Composable
internal fun musicPagePadding(top: Dp = 8.dp, bottom: Dp = 24.dp, side: Dp = Modemade.tokens.spacing.page) =
    PaddingValues(side, top + LocalPageTop.current, side, bottom + LocalDockPadding.current)

/** Reaches [side] past the list's own margins, on both sides. */
internal fun Modifier.bleed(side: Dp) = layout { measurable, constraints ->
    val out = side.roundToPx()
    val placeable = measurable.measure(constraints.offset(horizontal = out * 2))
    layout(placeable.width - out * 2, placeable.height) { placeable.place(-out, 0) }
}
