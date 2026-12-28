package com.gregmking.modemade.music.ui.parity

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import com.gregmking.modemade.music.presentation.MusicStatisticsUiState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.lyrics.LyricsPresentation
import com.gregmking.modemade.music.lyrics.LyricsRequest
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.ui.MusicActions
import com.gregmking.modemade.music.ui.PlatformMusicIcon

/** Only app-owned state and callbacks cross the two feature renderers, never an engine or repository. */
internal data class MusicParityHost(
    val state: MusicParityState,
    val actions: MusicParityActions,
    val lyrics: LyricsPresentation,
    val showLyrics: (LyricsRequest)->Unit,
    val hideLyrics: ()->Unit,
    val allowLyrics: ()->Unit,
    val retryLyrics: ()->Unit,
    val message: String?,
    val onMessage: (String)->Unit,
    val dismissMessage: ()->Unit,
    val statsFlow: StateFlow<MusicStatisticsUiState>? = null,
    val requestDelete: (Long,android.app.PendingIntent)->Boolean = { _,_ -> false },
)
internal val LocalMusicParity = compositionLocalOf<MusicParityHost?> { null }

/** Heavy listening aggregates subscribe only in the actual Statistics/Recap destination. */
@Composable
internal fun MusicParityHost.routeStatistics(): MusicStatisticsUiState {
    val flow = statsFlow ?: return state.stats
    val stats by flow.collectAsStateWithLifecycle()
    return stats
}

@Composable
internal fun MusicNoticeBanner() {
    val parity = LocalMusicParity.current ?: return
    val message = parity.message ?: return
    AppSurface(Modifier.fillMaxWidth().padding(horizontal = 12.dp,vertical = 4.dp), SurfaceTone.Raised) {
        Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment = Alignment.CenterVertically) {
            AppText(message,Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, TextRole.Supporting)
            PlatformMusicIcon(UiSymbol.Close,stringResource(R.string.ui_music_close),onClick = parity.dismissMessage)
        }
    }
}

@Composable
internal fun MusicLyricsStage(playback: PlaybackState, position: ()->Long, actions: MusicActions, modifier: Modifier) {
    val parity = LocalMusicParity.current ?: return
    MusicLyricsContent(parity.actions.currentLyricsRequest(),parity.lyrics,position,playback.durationMs,
        canSeek = playback.connected,seek = actions::seekTo,allowOnline = parity.allowLyrics,retry = parity.retryLyrics,
        modifier = modifier,onlineSettingEnabled=parity.state.settings.lyricsOnline)
}
