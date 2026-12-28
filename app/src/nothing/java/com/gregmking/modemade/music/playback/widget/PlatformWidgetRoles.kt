package com.gregmking.modemade.music.playback.widget

import androidx.compose.ui.graphics.Color

internal const val platformWidgetUsesArtworkBackdrop = false
internal fun platformWidgetRoles(seed: Int, dark: Boolean): WidgetRoles =
    if (dark) WidgetRoles(Color(0xFFFF777A), Color(0xFF171717), Color(0xFFF8F8F8), Color(0xFFC5C5C5), Color(0xFF1D1D1D))
    else WidgetRoles(Color(0xFFBC1029), Color.White, Color(0xFF171717), Color(0xFF565656), Color.White)
