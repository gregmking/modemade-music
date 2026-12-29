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

/** Says so when something is queued: a swipe or a menu tap otherwise leaves no trace. */
internal class ConfirmingParityActions(private val actions: MusicParityActions, private val queued: (next: Boolean) -> Unit) :
    MusicParityActions by actions {
    // The same actions under a new host are the same to effects that restart when they change.
    override fun equals(other: Any?) = other is ConfirmingParityActions && other.actions == actions
    override fun hashCode() = actions.hashCode()
    override fun enqueuePlaylist(id: Long, next: Boolean) { actions.enqueuePlaylist(id, next); queued(next) }
    override fun enqueueGenre(id: Long, next: Boolean) { actions.enqueueGenre(id, next); queued(next) }
    override fun enqueueFolder(path: String, next: Boolean) { actions.enqueueFolder(path, next); queued(next) }
    override fun enqueueAlbum(id: Long, next: Boolean) { actions.enqueueAlbum(id, next); queued(next) }
    override fun enqueueArtist(id: Long, next: Boolean) { actions.enqueueArtist(id, next); queued(next) }
    override fun enqueueArtistLiked(id: Long, next: Boolean) { actions.enqueueArtistLiked(id, next); queued(next) }
}

@Composable
internal fun MusicLyricsStage(playback: PlaybackState, position: ()->Long, actions: MusicActions, modifier: Modifier) {
    val parity = LocalMusicParity.current ?: return
    MusicLyricsContent(parity.actions.currentLyricsRequest(),parity.lyrics,position,playback.durationMs,
        canSeek = playback.connected,seek = actions::seekTo,allowOnline = parity.allowLyrics,retry = parity.retryLyrics,
        modifier = modifier,onlineSettingEnabled=parity.state.settings.lyricsOnline)
}
