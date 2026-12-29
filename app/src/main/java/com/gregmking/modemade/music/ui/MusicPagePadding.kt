package com.gregmking.modemade.music.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.LocalDockPadding

/** Around a page's list. Its last row can scroll clear of a dock the page runs behind. */
@Composable
internal fun musicPagePadding(top: Dp = 8.dp, bottom: Dp = 24.dp) =
    PaddingValues(16.dp, top, 16.dp, bottom + LocalDockPadding.current)
