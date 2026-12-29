package com.gregmking.modemade.music.ui

import com.gregmking.modemade.music.playback.PlayContext
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicTrackUi
import com.gregmking.modemade.music.ui.parity.*
import java.util.Locale

/** A queue occurrence, not just the song's library ID, owns a gesture. */
internal data class PlaybackInteractionKey(val trackId: Long, val canonicalIndex: Int, val revision: Long)
internal fun PlaybackState.interactionKey(): PlaybackInteractionKey? =
    current?.let { PlaybackInteractionKey(it.id, currentIndex, interactionRevision) }

internal fun mediaFraction(positionMs: Long, durationMs: Long): Float? =
    if (durationMs <= 0L) null else (positionMs.toDouble() / durationMs.toDouble()).coerceIn(0.0,1.0).toFloat()

internal fun mediaTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0L) / 1000L
    return if (seconds >= 3600L) String.format(Locale.getDefault(), "%d:%02d:%02d", seconds / 3600L, seconds / 60L % 60L, seconds % 60L)
    else String.format(Locale.getDefault(), "%d:%02d", seconds / 60L, seconds % 60L)
}

internal fun localArtworkPath(uri: String?): String? {
    return uri?.let {
        val parsed = Uri.parse(it)
        // Never let a media tag, URI or stale queue state cause a network request.
        if (parsed.scheme == "file") parsed.path else null
    }
}

/** Queue rows are keyed by canonical index and track ID; move commands use full displayed order indices. */
internal data class QueuePosition(val displayIndex: Int, val canonicalIndex: Int)
internal fun upcomingQueuePositions(order: List<Int>, currentIndex: Int, queueSize: Int): List<QueuePosition> {
    val currentDisplay = order.indexOf(currentIndex)
    if (currentDisplay < 0) return emptyList()
    return order.mapIndexedNotNull { display, canonical ->
        if (display > currentDisplay && canonical in 0 until queueSize) QueuePosition(display, canonical) else null
    }
}

@Composable
internal fun MusicQueuePanel(playback: PlaybackState, library: MusicLibraryUiState, actions: MusicActions, close: () -> Unit) {
    val current = playback.current ?: return
    val rows = remember(playback.playOrder, playback.currentIndex, playback.queue.size) {
        upcomingQueuePositions(playback.playOrder, playback.currentIndex, playback.queue.size)
    }
    val byId = remember(library.tracks) { library.tracks.associateBy { it.id } }
    MusicModalPanel(stringResource(R.string.ui_music_queue), close) {
        AppListRow(current.title, subtitle = current.artist,
            artwork = { MusicArtwork(byId[current.id]?.artworkPath ?: localArtworkPath(current.artworkUri), Modifier.fillMaxSize(), title = current.album ?: current.title) },
            current = true, playing = playback.playing,
            stateDescription = stringResource(if (playback.playing) R.string.ui_music_playing else R.string.ui_music_paused))
        if (rows.isEmpty()) AppStatus(StatusKind.Empty, stringResource(R.string.ui_music_queue_empty))
        else {
            val listState = rememberLazyListState()
            fun key(row: QueuePosition) = "${row.canonicalIndex}-${playback.queue[row.canonicalIndex].id}"
            HoldPlaceOnMove(listState, rows.map(::key))
            LazyColumn(Modifier.weight(1f, fill = false), listState, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                itemsIndexed(rows, key = { _, row -> key(row) }) { index, row ->
                    val entry = playback.queue[row.canonicalIndex]
                    AppListRow(entry.title, subtitle = entry.artist, artwork = {
                        MusicArtwork(byId[entry.id]?.artworkPath ?: localArtworkPath(entry.artworkUri), Modifier.fillMaxSize(), title = entry.album ?: entry.title)
                    }, artworkSize = 44.dp, groupPosition = GroupPosition(index, rows.size),
                        onClick = if (playback.connected) ({ actions.playQueueIndex(row.canonicalIndex) }) else null,
                        supportingContent = {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                MusicMoveButton(up = true, enabled = playback.connected && index > 0) {
                                    if (index > 0) actions.moveQueue(row.displayIndex, rows[index - 1].displayIndex)
                                }
                                MusicMoveButton(up = false, enabled = playback.connected && index < rows.lastIndex) {
                                    if (index < rows.lastIndex) actions.moveQueue(row.displayIndex, rows[index + 1].displayIndex)
                                }
                            }
                        })
                }
            }
            val messages = LocalUiMessages.current
            val cleared = stringResource(R.string.ui_music_queue_cleared)
            AppButton(stringResource(R.string.ui_music_clear_queue), { actions.clearUpNext(); messages?.show(cleared) }, kind = ButtonKind.Text, enabled = playback.connected)
        }
    }
}

@Composable
internal fun MusicTrackMenu(track: MusicTrackUi, liked: Boolean, playback: PlaybackState, actions: MusicActions, context: MusicTrackContext, close: () -> Unit) {
    MusicModalPanel(track.title, close) {
        AppListGroup {
            AppListRow(stringResource(if (liked) R.string.ui_music_unlike else R.string.ui_music_like),
                leading = { AppSymbol(if (liked) UiSymbol.Like else UiSymbol.LikeFilled) },
                onClick = { actions.setLiked(track.id, !liked); close() })
            if (playback.connected) {
                AppListRow(stringResource(R.string.ui_music_play), leading = { AppSymbol(UiSymbol.Play) },
                    onClick = { actions.playInContext(track.id, context); close() })
                if (playback.current != null && playback.current?.id != track.id) {
                    AppListRow(stringResource(R.string.ui_music_queue_next), leading = { AppSymbol(UiSymbol.Queue) },
                        onClick = { actions.enqueue(track.id, true); close() })
                    AppListRow(stringResource(R.string.ui_music_queue_add), leading = { AppSymbol(UiSymbol.PlaylistsAdd) },
                        onClick = { actions.enqueue(track.id, false); close() })
                }
            }
        }
    }
}

/** Used by the Nothing renderer; the Material renderer may wrap this in a native sheet. */
@Composable
internal fun MusicModalPanel(title: String, onDismiss: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    PlatformMusicPanel(title, onDismiss) {
        AppMessageBar(stringResource(R.string.ui_music_close))
        body()
    }
}

/** The page the queue was started from, if it's still in the library. */
internal fun contextRoute(context: PlayContext?, library: MusicLibraryUiState): Pair<MusicRoute,Long>? = when (context) {
    is PlayContext.Album -> (MusicRoute.Album to context.id).takeIf { library.albums.any { it.id == context.id } }
    is PlayContext.Artist -> (MusicRoute.Artist to context.id).takeIf { library.artists.any { it.id == context.id } }
    is PlayContext.LikedByArtist -> (MusicRoute.ArtistLiked to context.artistId).takeIf { library.artists.any { it.id == context.artistId } }
    is PlayContext.Playlist -> MusicRoute.Playlist to context.id
    is PlayContext.Genre -> MusicRoute.Genre to context.id
    else -> null
}
