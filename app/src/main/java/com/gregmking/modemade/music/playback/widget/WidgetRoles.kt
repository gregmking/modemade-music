package com.gregmking.modemade.music.playback.widget

import androidx.compose.ui.graphics.Color

/** Only color roles required by the common RemoteViews widget, no UI toolkit or Material3 type. */
internal data class WidgetRoles(val primary: Color, val onPrimary: Color, val onSurface: Color,
    val onSurfaceVariant: Color, val surfaceDim: Color)
