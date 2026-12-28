package com.gregmking.modemade.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.music.R

/**
 * Moves a row one place up or down its list. An arrow, never Previous or Next: beside a song those
 * read as playback. The shared symbols have only the downward arrow, so up is the same one turned.
 */
@Composable
internal fun MusicMoveButton(up: Boolean, enabled: Boolean, onClick: () -> Unit) =
    PlatformMusicIcon(UiSymbol.Down, stringResource(if (up) R.string.ui_music_move_up else R.string.ui_music_move_down),
        enabled = enabled, symbolModifier = if (up) Modifier.rotate(180f) else Modifier, onClick = onClick)
