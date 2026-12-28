package com.gregmking.modemade.music.playback.widget

import androidx.compose.ui.graphics.Color
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamiccolor.MaterialDynamicColors
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeContent

internal const val platformWidgetUsesArtworkBackdrop = true
internal fun platformWidgetRoles(seed: Int, dark: Boolean): WidgetRoles {
    val scheme = SchemeContent(Hct.fromInt(seed), dark, 0.0, ColorSpec.SpecVersion.SPEC_2025)
    val c = MaterialDynamicColors()
    fun role(color: com.materialkolor.dynamiccolor.DynamicColor) = Color(color.getArgb(scheme))
    return WidgetRoles(role(c.primary), role(c.onPrimary), role(c.onSurface), role(c.onSurfaceVariant), role(c.surfaceDim))
}
