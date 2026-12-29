@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gregmking.modemade.music.ui.parity

import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.semantics.maxTextLength
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.KeyboardOptions
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.library.SmartList
import com.gregmking.modemade.music.library.model.TagNormalizer
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.*
import com.gregmking.modemade.music.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
internal fun MusicCollectionsScreen(
    state: MusicParityState, actions: MusicParityActions,
    openPlaylist: (Long) -> Unit, openGenres: () -> Unit, openFolder: (String) -> Unit,
    openStats: () -> Unit, openSettings: () -> Unit, onMessage: (String) -> Unit,
) {
    val collections = state.collections
    val resources = LocalResources.current
    var naming by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) actions.importPlaylist(uri) { result ->
            onMessage(when {
                result == null -> resources.getString(R.string.ui_parity_import_failed)
                result.playlistId == null -> resources.getString(R.string.ui_parity_import_no_match, result.name)
                else -> resources.getQuantityString(R.plurals.ui_parity_imported, result.total, result.matched, result.total, result.name)
            })
            result?.playlistId?.let(openPlaylist)
        }
    }
    val smart = collections.playlists.filter { it.smart != null }
    // With search beside the tabs there's no bar at the top to hold Settings.
    val settingsHere = Modemade.decisions.search == SearchPlacement.Dock
    val browse = if (settingsHere) 4 else 3
    val own = collections.playlists.filter { it.smart == null }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = musicPagePadding()) {
        item("header") {
            PlatformMusicHeading(stringResource(R.string.ui_music_library),
                pluralStringResource(R.plurals.ui_parity_playlist_count, own.size, own.size))
        }
        if (collections.loading) item("loading") { AppStatus(StatusKind.Loading, stringResource(R.string.ui_music_loading)) }
        itemsIndexed(smart, key = { _, list -> "smart-${list.id}" }) { index, list ->
            val symbol = when(list.smart) {
                SmartList.Liked -> UiSymbol.LikeFilled
                SmartList.RecentlyAdded -> UiSymbol.New
                SmartList.RecentlyPlayed -> UiSymbol.History
                null -> UiSymbol.Playlists
            }
            AppListRow(list.name, subtitle = pluralStringResource(R.plurals.ui_music_track_count, list.trackCount, list.trackCount),
                artwork = { MusicArtwork(list.artworkPath, Modifier.fillMaxSize(), symbol) },
                groupPosition = GroupPosition(index, smart.size), onClick = { openPlaylist(list.id) })
            PlatformMusicRowGap(index, smart.size)
        }
        item("browse-heading") { PlatformMusicSection(stringResource(R.string.ui_parity_browse)) }
        item("browse") {
            AppListGroup {
                AppListRow(stringResource(R.string.ui_parity_listening),
                    subtitle = state.stats.recapReadyYear?.let { stringResource(R.string.ui_parity_recap_ready, it) }
                        ?: state.stats.weeklyMinutes?.let { stringResource(R.string.ui_parity_weekly_minutes, it) },
                    leading = { AppSymbol(UiSymbol.History) }, trailing = { AppSymbol(UiSymbol.ChevronRight) },
                    groupPosition = GroupPosition(0,browse), onClick = openStats)
                AppListRow(stringResource(R.string.ui_parity_genres),
                    subtitle = pluralStringResource(R.plurals.ui_parity_genre_count, collections.genres.size, collections.genres.size),
                    leading = { AppSymbol(UiSymbol.Equalizer) }, trailing = { AppSymbol(UiSymbol.ChevronRight) },
                    groupPosition = GroupPosition(1,browse), onClick = openGenres)
                AppListRow(stringResource(R.string.ui_parity_folders_browse), leading = { AppSymbol(UiSymbol.Folder) },
                    trailing = { AppSymbol(UiSymbol.ChevronRight) }, groupPosition = GroupPosition(2,browse),
                    onClick = { openFolder(collections.rootFolder) })
                if (settingsHere) AppListRow(stringResource(R.string.ui_parity_settings), leading = { AppSymbol(UiSymbol.Settings) },
                    trailing = { AppSymbol(UiSymbol.ChevronRight) }, groupPosition = GroupPosition(3,browse), onClick = openSettings)
            }
        }
        item("own-heading") {
            PlatformMusicSection(stringResource(R.string.ui_parity_your_playlists))
            FlowRow(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton(stringResource(R.string.ui_parity_new_playlist), { naming = true }, kind = ButtonKind.Secondary)
                AppButton(stringResource(R.string.ui_parity_import_playlist), {
                    try { picker.launch(arrayOf("*/*")) } catch (_: ActivityNotFoundException) {
                        onMessage(resources.getString(R.string.ui_parity_import_failed))
                    }
                }, enabled = !state.playlistFileBusy, kind = ButtonKind.Text)
            }
        }
        if (own.isEmpty() && !collections.loading) item("empty") {
            AppText(stringResource(R.string.ui_parity_no_playlists), Modifier.padding(8.dp), TextRole.Body, TextTone.Secondary)
        }
        itemsIndexed(own, key = { _, list -> "playlist-${list.id}" }) { i, list ->
            AppListRow(list.name, subtitle = pluralStringResource(R.plurals.ui_music_track_count,list.trackCount,list.trackCount),
                artwork = { MusicArtwork(list.artworkPath,Modifier.fillMaxSize(),UiSymbol.Playlists,list.name) },
                groupPosition = GroupPosition(i,own.size), onClick = { openPlaylist(list.id) })
            PlatformMusicRowGap(i,own.size)
        }
    }
    if (naming) MusicNameDialog(stringResource(R.string.ui_parity_new_playlist), "",
        stringResource(R.string.ui_parity_create), close = { naming = false }) {
        naming = false
        actions.createPlaylist(it) { id ->
            if (id != null) openPlaylist(id) else onMessage(resources.getString(R.string.ui_parity_operation_failed))
        }
    }
}

/** The actual user playlist, including slot positions that survive missing/unavailable files. */
@Composable
internal fun MusicPlaylistDetailScreen(
    id: Long, state: MusicParityState, library: MusicLibraryUiState, playback: PlaybackState,
    basic: MusicActions, actions: MusicParityActions, onDeleted: () -> Unit,
    onMessage: (String) -> Unit, onMoreTrack: (MusicTrackUi, () -> Unit) -> Unit,
) {
    val detail = state.playlist?.takeIf { it.id == id }
    if (detail == null || detail.loading) {
        val missing = !state.collections.loading && state.collections.playlists.none { it.id == id }
        AppStatus(if (missing) StatusKind.Empty else StatusKind.Loading,
            stringResource(if (missing) R.string.ui_parity_empty_playlist else R.string.ui_music_loading))
        return
    }
    val resources = LocalResources.current
    val loaded = detail.entries
    var rows by remember(id) { mutableStateOf(loaded) }
    var dragging by remember(id) { mutableStateOf(false) }
    var dragBase by remember(id) { mutableStateOf<List<MusicPlaylistEntryUi>?>(null) }
    var dragSlots by remember(id) { mutableStateOf<List<Long>?>(null) }
    val latestSlots by rememberUpdatedState(detail.slotIds)
    val latestLoaded by rememberUpdatedState(loaded)
    var naming by rememberSaveable(id) { mutableStateOf(false) }
    var deleting by rememberSaveable(id) { mutableStateOf(false) }
    var picking by rememberSaveable(id) { mutableStateOf(false) }
    var busy by remember(id) { mutableStateOf(false) }
    val notices = LocalUiMessages.current
    val locked = busy || detail.editing
    val listState = rememberLazyListState()
    val haptics = rememberUiHaptics()
    // Backend edits by stored positions; keep the drag copy until Room acknowledges the edit.
    LaunchedEffect(loaded) {
        if (!dragging) { rows = loaded; busy = false }
    }
    LaunchedEffect(loaded, dragging) {
        if (!dragging && !busy) rows = loaded
    }
    LaunchedEffect(busy) { if (busy) { delay(5_000); busy = false; rows = loaded } }
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        if (!locked) {
            val a = rows.indexOfFirst { it.position == from.key }
            val b = rows.indexOfFirst { it.position == to.key }
            if (a >= 0 && b >= 0 && a != b) {
                rows = rows.toMutableList().apply { add(b,removeAt(a)) }
                haptics(UiHaptic.Select)
            }
        }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) actions.exportPlaylist(id,uri) { ok ->
            onMessage(resources.getString(if (ok) R.string.ui_parity_exported else R.string.ui_parity_export_failed))
        }
    }
    fun saveOrder(expectedSlots: List<Long>) {
        val order = rows.map { it.position }
        if (order == loaded.map { it.position }) return
        busy = true
        actions.reorderPlaylist(id,order,expectedSlots) { ok ->
            if (!ok) { busy = false; rows = latestLoaded; onMessage(resources.getString(R.string.ui_parity_operation_failed)) }
        }
    }
    fun move(from: Int, to: Int) {
        if (locked || dragging || from !in rows.indices || to !in rows.indices || from == to) return
        rows = rows.toMutableList().apply { add(to,removeAt(from)) }
        saveOrder(detail.slotIds)
    }
    fun remove(index: Int) {
        if (locked || dragging || index !in rows.indices) return
        busy = true
        val entry = rows[index]
        val position = entry.position
        val snapshot = detail.slotIds
        if (snapshot.getOrNull(position) != entry.track.id) {
            busy = false; rows = latestLoaded; onMessage(resources.getString(R.string.ui_parity_operation_failed)); return
        }
        actions.removePlaylistTrack(id,position,snapshot) { songId ->
            if (songId != null && songId == entry.track.id) {
                val expected = snapshot.toMutableList().apply { removeAt(position) }
                notices?.show(UiMessage(resources.getString(R.string.ui_parity_removed_playlist),LabeledAction(resources.getString(R.string.ui_parity_undo),{
                    actions.undoRemove(id,position,songId,expected) { ok ->
                        if (!ok) onMessage(resources.getString(R.string.ui_parity_operation_failed))
                    }
                })))
            }
            else { busy = false; onMessage(resources.getString(R.string.ui_parity_operation_failed)) }
        }
    }
    MusicSwipeList(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = musicPagePadding()) {
        item("hero") {
            PlatformMusicDetailHero(detail.name, pluralStringResource(R.plurals.ui_music_track_count,rows.size,rows.size),
                rows.firstOrNull()?.track?.artworkPath, mediaTime(rows.sumOf { it.track.durationMs }),
                LabeledAction(stringResource(R.string.ui_music_play), { actions.playPlaylist(id) }, playback.connected && rows.isNotEmpty(), { AppSymbol(UiSymbol.Play) }),
                LabeledAction(stringResource(R.string.ui_music_shuffle), { actions.playPlaylist(id,true) }, playback.connected && rows.isNotEmpty(), { AppSymbol(UiSymbol.Shuffle) }))
        }
        item("buttons") {
            FlowRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (detail.editable) {
                    AppButton(stringResource(R.string.ui_parity_add_songs), { picking = true }, enabled = !locked)
                    AppButton(stringResource(R.string.ui_parity_rename), { naming = true }, kind = ButtonKind.Secondary, enabled = !locked)
                    AppButton(stringResource(R.string.ui_parity_delete_playlist), { deleting = true }, kind = ButtonKind.Text, enabled = !locked)
                }
                if (rows.isNotEmpty()) {
                    AppButton(stringResource(R.string.ui_parity_export_playlist), {
                        try { exportFile.launch(safePlaylistFileName(detail.name) + ".m3u8") }
                        catch (_: ActivityNotFoundException) { onMessage(resources.getString(R.string.ui_parity_export_failed)) }
                    }, enabled = !state.playlistFileBusy, kind = ButtonKind.Text)
                    if (canEnqueueCollection(playback)) {
                        AppButton(stringResource(R.string.ui_music_queue_add), { actions.enqueuePlaylist(id) }, kind = ButtonKind.Text)
                    }
                }
            }
        }
        if (rows.isEmpty()) item("empty") { AppStatus(StatusKind.Empty,stringResource(R.string.ui_parity_empty_playlist)) }
        itemsIndexed(rows,key = { _, entry -> entry.position }) { index, entry ->
            val row = entry.track
            val play = {
                if (id > 0) {
                    if(canPlayStoredPlaylistSlot(detail,entry)) actions.playPlaylistSlot(id,entry.position,row.id)
                } else actions.playPlaylistTrack(id,row.id)
            }
            if (detail.editable) {
                ReorderableItem(reorder,key = entry.position) { lifted ->
                    CollectionTrackRow(row, library, playback, basic, index, rows.size,
                        { if (!dragging && !locked) play() }, { if (!dragging && !locked) onMoreTrack(row,play) },
                        interactionKey = entry.position to row.id, modifier=Modifier.testTag("playlist-slot-${entry.position}"), edit = {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.size(48.dp)
                                    .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() } }
                                    .draggableHandle(enabled = !locked,
                                        onDragStarted = { dragBase = latestLoaded; dragSlots = latestSlots; dragging = true; haptics(UiHaptic.Select) },
                                        onDragStopped = {
                                            dragging = false
                                            val snapshot = dragSlots
                                            if (snapshot != null && dragBase == latestLoaded && snapshot == latestSlots) saveOrder(snapshot)
                                            else { rows = latestLoaded; onMessage(resources.getString(R.string.ui_parity_operation_failed)) }
                                            dragBase = null; dragSlots = null; haptics(UiHaptic.Confirm)
                                        }),
                                    contentAlignment = Alignment.Center) { MusicDragGlyph() }
                                MusicMoveButton(up = true, enabled = !locked && !dragging && index > 0) { move(index,index-1) }
                                MusicMoveButton(up = false, enabled = !locked && !dragging && index < rows.lastIndex) { move(index,index+1) }
                                MusicIconButton(UiSymbol.Close,stringResource(R.string.ui_parity_remove_from_playlist),enabled = !locked && !dragging) { remove(index) }
                            }
                        }, ready = !lifted && !dragging && !locked)
                }
            } else CollectionTrackRow(row,library,playback,basic,index,rows.size,play,{ onMoreTrack(row,play) },entry.position to row.id,enableSwipes=id<0)
            PlatformMusicRowGap(index,rows.size)
        }
    }
    if (naming) MusicNameDialog(stringResource(R.string.ui_parity_rename),detail.name,stringResource(R.string.ui_parity_save),{ naming = false }) {
        naming = false
        actions.renamePlaylist(id,it) { ok -> if (!ok) onMessage(resources.getString(R.string.ui_parity_operation_failed)) }
    }
    if (deleting) AppDialog(stringResource(R.string.ui_parity_delete_playlist),
        stringResource(R.string.ui_parity_delete_playlist_confirm,detail.name),
        stringResource(R.string.ui_parity_delete), stringResource(R.string.ui_parity_cancel),
        onConfirm = {
            deleting = false
            actions.deletePlaylist(id) { ok -> if (ok) onDeleted() else onMessage(resources.getString(R.string.ui_parity_operation_failed)) }
        }, onDismiss = { deleting = false })
    if (picking) MusicAddSongsPanel(library.tracks,rows.mapTo(HashSet()) { it.track.id },{ picking = false }) { ids ->
        picking = false
        actions.addPlaylistTracks(id,ids) { count ->
            onMessage(if (count == null) resources.getString(R.string.ui_parity_operation_failed)
                else resources.getQuantityString(R.plurals.ui_parity_added_tracks,count,count))
        }
    }
}

@Composable
internal fun MusicGenresScreen(state: MusicCollectionsUiState, openGenre: (Long) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(),contentPadding = musicPagePadding()) {
        item("header") { PlatformMusicHeading(stringResource(R.string.ui_parity_genres),
            pluralStringResource(R.plurals.ui_parity_genre_count,state.genres.size,state.genres.size)) }
        if (state.loading) item("loading") { AppStatus(StatusKind.Loading,stringResource(R.string.ui_music_loading)) }
        else if (state.genres.isEmpty()) item("empty") { AppStatus(StatusKind.Empty,stringResource(R.string.ui_parity_empty_genres)) }
        itemsIndexed(state.genres,key = { _, genre -> genre.id }) { i, genre ->
            AppListRow(genre.name,subtitle = pluralStringResource(R.plurals.ui_music_track_count,genre.trackCount,genre.trackCount),
                artwork = { MusicArtwork(genre.artworkPath,Modifier.fillMaxSize(),UiSymbol.Equalizer,genre.name) },
                groupPosition = GroupPosition(i,state.genres.size), onClick = { openGenre(genre.id) })
            PlatformMusicRowGap(i,state.genres.size)
        }
    }
}

@Composable
internal fun MusicGenreDetailScreen(id: Long, detail: MusicGenreDetailUiState?, library: MusicLibraryUiState,
    playback: PlaybackState, basic: MusicActions, actions: MusicParityActions, onMoreTrack: (MusicTrackUi, () -> Unit) -> Unit) {
    val genre = detail?.takeIf { it.id == id }
    if (genre == null) { AppStatus(StatusKind.Loading,stringResource(R.string.ui_music_loading)); return }
    CollectionDetail(genre.name,genre.tracks,library,playback,basic,
        playAll = { shuffle -> actions.playGenre(id,shuffle) },
        queueAll = { actions.enqueueGenre(id) }, playTrack = { actions.playGenreTrack(id,it.id) }, onMoreTrack = onMoreTrack)
}

@Composable
internal fun MusicFolderDetailScreen(path: String, detail: MusicFolderDetailUiState?, library: MusicLibraryUiState,
    playback: PlaybackState, basic: MusicActions, actions: MusicParityActions,
    openFolder: (String) -> Unit, onMoreTrack: (MusicTrackUi, () -> Unit) -> Unit) {
    val folder = detail?.takeIf { it.path == path }
    if (folder == null) { AppStatus(StatusKind.Loading,stringResource(R.string.ui_music_loading)); return }
    val count = folder.tracks.size + folder.folders.sumOf { it.trackCount }
    MusicSwipeList(Modifier.fillMaxSize(),contentPadding = musicPagePadding()) {
        item("header") {
            PlatformMusicHeading(folder.name.ifBlank { stringResource(R.string.ui_parity_folders_browse) },
                pluralStringResource(R.plurals.ui_music_track_count,count,count))
            AppText(folder.path, role = TextRole.Caption, tone = TextTone.Secondary)
            AppActionPair(
                LabeledAction(stringResource(R.string.ui_music_play),{ actions.playFolder(path) },playback.connected && count>0,{ AppSymbol(UiSymbol.Play) }),
                LabeledAction(stringResource(R.string.ui_music_shuffle),{ actions.playFolder(path,true) },playback.connected && count>0,{ AppSymbol(UiSymbol.Shuffle) }),
                Modifier.padding(vertical = 8.dp))
            if (canEnqueueCollection(playback) && count > 0)
                AppButton(stringResource(R.string.ui_music_queue_add),{ actions.enqueueFolder(path) },kind = ButtonKind.Text)
        }
        if (folder.folders.isNotEmpty()) {
            item("folders-heading") { PlatformMusicSection(stringResource(R.string.ui_parity_folders_browse)) }
            itemsIndexed(folder.folders,key = { _, entry -> "folder-${entry.path}" }) { i, entry ->
                AppListRow(entry.name,subtitle = pluralStringResource(R.plurals.ui_music_track_count,entry.trackCount,entry.trackCount),
                    artwork = { MusicArtwork(entry.artworkPath,Modifier.fillMaxSize(),UiSymbol.Folder) },
                    groupPosition = GroupPosition(i,folder.folders.size),onClick = { openFolder(entry.path) })
                PlatformMusicRowGap(i,folder.folders.size)
            }
        }
        if (folder.tracks.isNotEmpty()) {
            item("tracks-heading") { PlatformMusicSection(stringResource(R.string.ui_music_songs)) }
            collectionRows(folder.tracks,library,playback,basic,{ actions.playFolderTrack(path,it.id) },onMoreTrack)
        }
        if (count == 0) item("empty") { AppStatus(StatusKind.Empty,stringResource(R.string.ui_music_empty_detail)) }
    }
}

@Composable
internal fun CollectionDetail(title: String, tracks: List<MusicTrackUi>, library: MusicLibraryUiState, playback: PlaybackState,
    basic: MusicActions, playAll: (Boolean)->Unit, queueAll: ()->Unit, playTrack: (MusicTrackUi)->Unit, onMoreTrack: (MusicTrackUi, ()->Unit)->Unit) {
    MusicSwipeList(Modifier.fillMaxSize(),contentPadding = musicPagePadding()) {
        item("hero") {
            PlatformMusicDetailHero(title,pluralStringResource(R.plurals.ui_music_track_count,tracks.size,tracks.size),
                tracks.firstOrNull()?.artworkPath,mediaTime(tracks.sumOf { it.durationMs }),
                LabeledAction(stringResource(R.string.ui_music_play),{ playAll(false) },playback.connected&&tracks.isNotEmpty(),{ AppSymbol(UiSymbol.Play) }),
                LabeledAction(stringResource(R.string.ui_music_shuffle),{ playAll(true) },playback.connected&&tracks.isNotEmpty(),{ AppSymbol(UiSymbol.Shuffle) }))
            if (canEnqueueCollection(playback) && tracks.isNotEmpty())
                AppButton(stringResource(R.string.ui_music_queue_add),queueAll,kind = ButtonKind.Text)
        }
        collectionRows(tracks,library,playback,basic,playTrack,onMoreTrack)
        if (tracks.isEmpty()) item("empty") { AppStatus(StatusKind.Empty,stringResource(R.string.ui_music_empty_detail)) }
    }
}

private fun LazyListScope.collectionRows(tracks: List<MusicTrackUi>, library: MusicLibraryUiState, playback: PlaybackState,
    basic: MusicActions, play: (MusicTrackUi)->Unit,onMore: (MusicTrackUi, ()->Unit)->Unit) {
    itemsIndexed(tracks,key = { _, track -> track.id }) { i, track ->
        CollectionTrackRow(track,library,playback,basic,i,tracks.size,{ play(track) },{ onMore(track) { play(track) } },track.id)
        PlatformMusicRowGap(i,tracks.size)
    }
}

/**
 * While not [ready], as during a drag, the row keeps its tap and swipe handlers but they do nothing.
 * Dropping them while the row is touched would cancel every touch inside it, the drag included.
 */
@Composable
internal fun CollectionTrackRow(track: MusicTrackUi, library: MusicLibraryUiState, playback: PlaybackState, basic: MusicActions,
    index: Int,count: Int, play: ()->Unit, more: ()->Unit, interactionKey: Any, edit: UiSlot? = null, enableSwipes: Boolean = true, ready: Boolean = true, modifier:Modifier=Modifier) {
    val current = playback.current?.id == track.id
    val liked = track.id in library.likedIds
    val currentState = if (current) stringResource(if (playback.playing) R.string.ui_music_playing else R.string.ui_music_paused) else null
    AppListRow(track.title, modifier=modifier, subtitle = stringResource(R.string.ui_music_two_parts,track.artist,track.album),
        artwork = { MusicArtwork(track.artworkPath,Modifier.fillMaxSize(),title=track.album) }, artworkSize = 48.dp,
        trailingText = mediaTime(track.durationMs), groupPosition = GroupPosition(index,count),
        current = current, playing = current && playback.playing, liked = liked, stateDescription = currentState,
        onClick = if (playback.connected && enableSwipes) ({ if (ready) play() }) else null, onLongClick = if (enableSwipes) ({ if (ready) more() }) else null, interactionKey = interactionKey,
        swipeStart = if (enableSwipes) LabeledAction(stringResource(if (liked) R.string.ui_music_unlike else R.string.ui_music_like),
            { if (ready) basic.setLiked(track.id,!liked) },icon = { AppSymbol(if (liked) UiSymbol.Like else UiSymbol.LikeFilled) }) else null,
        swipeEnd = if (enableSwipes && canEnqueueCollection(playback)) LabeledAction(stringResource(R.string.ui_music_queue_add),
            { if (ready) basic.enqueue(track.id,false) },icon = { AppSymbol(UiSymbol.Queue) }) else null,
        supportingContent = edit)
}

/** Foundation text input uses the current skin's typography and colors. */
@Composable
private fun CollectionTextField(value: String, update: (String)->Unit, label: String) {
    val tokens = Modemade.tokens
    BasicTextField(value,update, singleLine = true,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .background(tokens.colors.raised).semantics { contentDescription = label }.padding(horizontal = 12.dp,vertical = 12.dp),
        textStyle = tokens.typography.body.copy(color = tokens.colors.onSurface),
        cursorBrush = SolidColor(tokens.colors.accent), decorationBox = { field ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) AppText(label,role = TextRole.Body,tone = TextTone.Secondary,maxLines = 1)
                field()
            }
        })
}

private const val MAX_NAME = 200

@Composable
internal fun MusicNameDialog(title: String, initial: String, confirm: String, close: ()->Unit, submit: (String)->Unit) {
    // Everything selected, so typing replaces the old name.
    val field = rememberTextFieldState(initial,TextRange(0,initial.length))
    val name = field.text.toString().trim()
    val focus = remember { FocusRequester() }
    val done = { if (name.isNotEmpty()) submit(name.take(MAX_NAME)) }
    Dialog(onDismissRequest = close) {
        AppSurface(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppText(title,Modifier.semantics { heading() },TextRole.Headline)
                AppTextField(field,stringResource(R.string.ui_parity_playlist_name),Modifier.focusRequester(focus)
                    .semantics { maxTextLength = MAX_NAME },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences,imeAction = ImeAction.Done),
                    onKeyboardAction = done)
                LaunchedEffect(Unit) { focus.requestFocus() }
                AppActionPair(LabeledAction(confirm,done,name.isNotEmpty()),
                    LabeledAction(stringResource(R.string.ui_parity_cancel),close))
            }
        }
    }
}

@Composable
internal fun MusicAddSongsPanel(songs: List<MusicTrackUi>,existing: Set<Long>, close: ()->Unit, add: (List<Long>)->Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val selected = rememberSaveable(saver = listSaver(
        save = { it.toList() }, restore = { it.toMutableStateList() },
    )) { mutableStateListOf<Long>() }
    val selection = remember(selected.toList()) { selected.toHashSet() }
    val matched by produceState<Pair<String,List<MusicTrackUi>>?>(null,songs,existing,query) {
        value = withContext(Dispatchers.Default) {
            val words = TagNormalizer.searchWords(query.trim())
            query to songs.filter { track ->
                track.id !in existing && (words.isEmpty() || TagNormalizer.searchKey("${track.title} ${track.artist} ${track.album}")
                    .let { key -> words.all { it in key } })
            }
        }
    }
    MusicModalPanel(stringResource(R.string.ui_parity_add_songs),close) {
        CollectionTextField(query,{ query = it.take(300) },stringResource(R.string.ui_music_search_hint))
        val rows = matched?.takeIf { it.first == query }?.second
        if (rows == null) AppStatus(StatusKind.Loading,stringResource(R.string.ui_music_search_loading))
        else if (rows.isEmpty()) AppStatus(StatusKind.Empty,stringResource(if (query.isBlank()) R.string.ui_parity_all_songs_added else R.string.ui_music_no_results))
        else LazyColumn(Modifier.weight(1f,fill = false)) {
            itemsIndexed(rows,key = { _, track -> track.id }) { i, track ->
                val checked = track.id in selection
                AppListRow(track.title,subtitle = stringResource(R.string.ui_music_two_parts,track.artist,track.album),
                    artwork = { MusicArtwork(track.artworkPath,Modifier.fillMaxSize(),title=track.album) },
                    selected = checked,groupPosition = GroupPosition(i,rows.size),
                    trailing = if (checked) ({ AppSymbol(UiSymbol.Check) }) else null,
                    onClick = { if (checked) selected.remove(track.id) else selected.add(track.id) })
                PlatformMusicRowGap(i,rows.size)
            }
        }
        AppButton(pluralStringResource(R.plurals.ui_parity_add_selected,selected.size,selected.size),
            { add(selected.toList()) },Modifier.fillMaxWidth(),enabled = selected.isNotEmpty())
    }
}

private fun safePlaylistFileName(name: String): String =
    name.map { ch -> if (ch == '/' || ch == '\\' || ch == '\r' || ch == '\n') '-' else ch }
        .joinToString("").take(100).ifBlank { "playlist" }

/** Original neutral handle; the current skin supplies the ink rather than OEM assets. */
@Composable
internal fun MusicDragGlyph() {
    val ink = Modemade.tokens.colors.secondaryText
    Canvas(Modifier.size(22.dp)) {
        val stroke = 2.dp.toPx()
        listOf(.32f,.50f,.68f).forEach { y ->
            drawLine(ink,Offset(size.width*.18f,size.height*y),Offset(size.width*.82f,size.height*y),stroke,cap = StrokeCap.Round)
        }
    }
}

internal fun canEnqueueCollection(playback:PlaybackState):Boolean = playback.connected && !playback.externalPlaying
internal fun canPlayStoredPlaylistSlot(detail:MusicPlaylistDetailUiState,entry:MusicPlaylistEntryUi):Boolean =
    detail.id>0 && detail.editable && detail.slotIds.getOrNull(entry.position)==entry.track.id
