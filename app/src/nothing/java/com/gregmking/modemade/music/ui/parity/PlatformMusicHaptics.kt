package com.gregmking.modemade.music.ui.parity

import androidx.compose.runtime.Composable
import com.gregmking.modemade.design.api.UiSlot

/** Nothing retains the shared platform's standard touch feedback and does not imitate Pixel's vibration primitives. */
@Composable
internal fun PlatformMusicHaptics(content: UiSlot) = content()
