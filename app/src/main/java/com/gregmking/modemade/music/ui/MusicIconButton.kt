package com.gregmking.modemade.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.UiSymbol

/** [AppIconButton] with the action last, the way this app's screens write it. */
@Composable
internal fun MusicIconButton(symbol: UiSymbol, label: String, enabled: Boolean = true, selected: Boolean? = null,
    symbolModifier: Modifier = Modifier, onClick: () -> Unit) =
    AppIconButton(symbol, label, onClick, enabled = enabled, selected = selected, symbolModifier = symbolModifier)
