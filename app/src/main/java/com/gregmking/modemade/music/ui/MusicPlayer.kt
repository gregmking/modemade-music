package com.gregmking.modemade.music.ui

import com.gregmking.modemade.music.playback.PlayContext
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.playback.RepeatMode
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicTrackUi
import com.gregmking.modemade.music.ui.parity.*
import java.util.Locale
import kotlin.math.roundToLong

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

@Composable
internal fun MusicPlayerTop(library: MusicLibraryUiState, playback: PlaybackState, nav: MusicNavigation) {
    val parity = LocalMusicParity.current
    val external = playback.current?.isExternal == true
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (parity == null) 6.dp else 4.dp)) {
        MusicIconButton(UiSymbol.Down, stringResource(R.string.ui_music_close_player),onClick = nav::closePlayer)
        Spacer(Modifier.weight(1f))
        if (parity == null) {
            AppText(stringResource(R.string.ui_music_now_playing), role = TextRole.Caption, tone = TextTone.Secondary, maxLines = 1)
            Spacer(Modifier.weight(1f))
        } else {
            MusicIconButton(UiSymbol.Lyrics,stringResource(R.string.ui_parity_lyrics),selected = nav.lyricsOpen) {
                nav.lyricsOpen = !nav.lyricsOpen
            }
            Box {
                MusicIconButton(UiSymbol.Timer,stringResource(if (playback.sleepTimer.on) R.string.ui_parity_timer_active else R.string.ui_parity_sleep_timer)) {
                    nav.timerOpen = true
                }
                if (playback.sleepTimer.on) Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(8.dp)
                    .background(Modemade.tokens.colors.accent,CircleShape))
            }
        }
        if (!external) {
            MusicIconButton(UiSymbol.Queue, stringResource(R.string.ui_music_queue), enabled = playback.queue.isNotEmpty()) { nav.queueOpen = true }
            if (parity != null && library.tracks.any { it.id == playback.current?.id })
                MusicIconButton(UiSymbol.More,stringResource(R.string.ui_parity_more_options)) { nav.playerMore = true }
        }
    }
}

/** The only displayed position not owned by the library is a temporary thumb preview during touch. */
@Composable
internal fun MusicPlayerControls(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation,
    position: () -> Long) {
    val track = playback.current ?: return
    val parity = LocalMusicParity.current
    val libraryTrack = remember(track.id,track.isExternal,library.tracks) { if (track.isExternal) null else library.tracks.firstOrNull { it.id == track.id } }
    val duration = playback.durationMs
    val occurrence = playback.interactionKey()
    var preview by remember(occurrence) { mutableStateOf<Float?>(null) }
    val liked = track.id in library.likedIds
    val repeatLabel = stringResource(when (playback.repeat) {
        RepeatMode.Off -> R.string.ui_music_repeat_off
        RepeatMode.All -> R.string.ui_music_repeat_all
        RepeatMode.One -> R.string.ui_music_repeat_one
    })
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        playback.contextLabel?.takeUnless { it.isBlank() }?.let {
            val open = if (parity == null) null else contextRoute(playback.context,library)
            AppText(it, if (open == null) Modifier else Modifier.heightIn(min = 48.dp).clickable(role = Role.Button,
                onClickLabel = stringResource(R.string.ui_music_open_source)) { nav.closePlayer(); nav.open(open.first,open.second) }.wrapContentHeight(),
                role = TextRole.Caption, tone = TextTone.Secondary, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                AppText(track.title, Modifier.semantics { heading() }, TextRole.Headline, maxLines = 2)
                val artistClick = if (parity != null && libraryTrack != null) Modifier.heightIn(min=48.dp).clickable(role=Role.Button) {
                    nav.closePlayer(); nav.open(MusicRoute.Artist,libraryTrack.artistId)
                }.wrapContentHeight() else Modifier
                AppText(track.artist, modifier = artistClick, role = TextRole.Title, tone = TextTone.Secondary, maxLines = 2)
            }
            if (libraryTrack != null) MusicIconButton(if (liked) UiSymbol.LikeFilled else UiSymbol.Like,
                stringResource(if (liked) R.string.ui_music_unlike else R.string.ui_music_like), selected = liked) {
                actions.setLiked(track.id, !liked)
            }
        }
        if (playback.buffering) AppText(stringResource(R.string.ui_music_buffering), role = TextRole.Caption, tone = TextTone.Secondary)
        if (!playback.connected) AppButton(stringResource(R.string.ui_music_retry), actions::connectPlayback, kind = ButtonKind.Text)
        playback.error?.let { AppText(it, role = TextRole.Supporting, tone = TextTone.Error) }
        AppSeekBar(
            position = { mediaFraction(position(), duration) }, label = stringResource(R.string.ui_music_seek),
            onCommit = { if (duration > 0L) actions.seekTo((it * duration).roundToLong().coerceIn(0L, duration)) },
            enabled = playback.connected && duration > 0L,
            positionLabel = { mediaTime((it * duration).roundToLong()) }, playing = playback.playing,
            interactionKey = occurrence, onPreviewChange = { preview = it },
        )
        MusicPlayerTimes(position, duration, preview)
        AppTransport(playing = playback.showPause, toggleLabel = stringResource(if (playback.showPause) R.string.ui_music_pause else R.string.ui_music_play),
            onToggle = actions::togglePlaying, enabled = playback.connected,
            before = if (!track.isExternal) LabeledAction(stringResource(R.string.ui_music_previous), actions::previous, playback.canPrevious) else null,
            after = if (!track.isExternal) LabeledAction(stringResource(R.string.ui_music_next), actions::next, playback.canNext) else null,
            leading = if (!track.isExternal) LabeledAction(stringResource(if (playback.shuffle) R.string.ui_music_shuffle_on else R.string.ui_music_shuffle_off),
                actions::toggleShuffle, playback.connected, icon = { PlatformMusicMode(UiSymbol.Shuffle, playback.shuffle) }) else null,
            trailing = if (!track.isExternal) LabeledAction(repeatLabel, actions::cycleRepeat, playback.connected,
                icon = { PlatformMusicMode(if (playback.repeat == RepeatMode.One) UiSymbol.RepeatOne else UiSymbol.Repeat, playback.repeat != RepeatMode.Off) }) else null,
        )
        if (parity != null) MusicDeviceAudioControls()
        if (libraryTrack != null) {
            val album = library.albums.firstOrNull { it.id == libraryTrack.albumId }
            if (album != null) AppListRow(album.title, subtitle = album.artist, artwork = { MusicArtwork(album.artworkPath, Modifier.fillMaxSize()) },
                trailing = { AppSymbol(UiSymbol.ChevronRight) }, artworkSize = 44.dp,
                onClick = { nav.closePlayer(); nav.open(MusicRoute.Album, album.id) })
        }
    }
}

@Composable
private fun MusicPlayerTimes(position: () -> Long, duration: Long, preview: Float?) {
    val displayed = if (duration > 0L && preview != null)
        (preview * duration).roundToLong().coerceIn(0L, duration)
    else position().coerceAtLeast(0L)
    PlaybackTimeRow(
        elapsed = { AppText(mediaTime(displayed), role = TextRole.Numeric, tone = if (preview != null) TextTone.Accent else TextTone.Secondary) },
        remaining = {
            val text = if (duration > 0L) "\u2212" + mediaTime((duration - displayed).coerceAtLeast(0L))
                else stringResource(R.string.ui_music_unknown_duration)
            AppText(text, role = TextRole.Numeric, tone = TextTone.Secondary)
        },
    )
}

@Composable
internal fun MusicPlayerArtwork(library: MusicLibraryUiState, playback: PlaybackState, modifier: Modifier) {
    val current = playback.current ?: return
    val track = remember(current.id,current.isExternal,library.tracks) { if (current.isExternal) null else library.tracks.firstOrNull { it.id == current.id } }
    MusicArtwork(track?.largeArtworkPath ?: track?.artworkPath ?: localArtworkPath(current.artworkUri), modifier, UiSymbol.Albums)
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
            artwork = { MusicArtwork(byId[current.id]?.artworkPath ?: localArtworkPath(current.artworkUri), Modifier.fillMaxSize()) },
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
                        MusicArtwork(byId[entry.id]?.artworkPath ?: localArtworkPath(entry.artworkUri), Modifier.fillMaxSize())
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
private fun contextRoute(context: PlayContext?, library: MusicLibraryUiState): Pair<MusicRoute,Long>? = when (context) {
    is PlayContext.Album -> (MusicRoute.Album to context.id).takeIf { library.albums.any { it.id == context.id } }
    is PlayContext.Artist -> (MusicRoute.Artist to context.id).takeIf { library.artists.any { it.id == context.id } }
    is PlayContext.LikedByArtist -> (MusicRoute.ArtistLiked to context.artistId).takeIf { library.artists.any { it.id == context.artistId } }
    is PlayContext.Playlist -> MusicRoute.Playlist to context.id
    is PlayContext.Genre -> MusicRoute.Genre to context.id
    else -> null
}
