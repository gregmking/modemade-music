package com.gregmking.modemade.music.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.LocalDockPadding
import com.gregmking.modemade.design.api.LocalPageTop
import com.gregmking.modemade.design.api.Modemade

/** Around a page's list. It starts under the page's header, and its last row can scroll clear of a dock. */
@Composable
internal fun musicPagePadding(top: Dp = 8.dp, bottom: Dp = 24.dp, side: Dp = Modemade.tokens.spacing.page) =
    PaddingValues(side, top + LocalPageTop.current, side, bottom + LocalDockPadding.current)
