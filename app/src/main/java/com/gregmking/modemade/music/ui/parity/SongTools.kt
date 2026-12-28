package com.gregmking.modemade.music.ui.parity

import android.app.Activity
import android.content.ActivityNotFoundException
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.*
import com.gregmking.modemade.music.ui.MusicActions
import com.gregmking.modemade.music.ui.MusicModalPanel
import com.gregmking.modemade.music.ui.mediaTime
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Song actions are local ID-based commands, never arbitrary URI operations. */
@Composable
internal fun MusicSongToolsPanel(
    track: MusicTrackUi, library: MusicLibraryUiState, playback: PlaybackState, state: MusicParityState,
    basic: MusicActions, actions: MusicParityActions, play: ()->Unit,
    goAlbum: (Long)->Unit, goArtist: (Long)->Unit, onDismiss: ()->Unit, onMessage: (String)->Unit,
    showPlay: Boolean = true,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var screen by rememberSaveable(track.id) { mutableStateOf("menu") }
    var busy by remember { mutableStateOf(false) }
    val requestDelete = LocalMusicParity.current?.requestDelete
    if (screen == "info") {
        val metadata by produceState<Pair<Boolean,MusicTrackMetadata?>>(false to null,track.id) {
            value = true to actions.metadata(track.id)
        }
        MusicModalPanel(stringResource(R.string.ui_parity_song_info),{ screen = "menu" }) {
            val info = metadata.second
            if (!metadata.first) AppStatus(StatusKind.Loading,stringResource(R.string.ui_music_loading))
            else if (info == null) AppStatus(StatusKind.Empty,stringResource(R.string.ui_parity_song_unavailable))
            else SongMetadataRows(info)
        }
        return
    }
    if (screen == "playlists") {
        MusicModalPanel(stringResource(R.string.ui_parity_add_to_playlist),{ screen = "menu" }) {
            val lists = state.collections.playlists.filter { it.smart == null }
            LazyColumn(Modifier.weight(1f,fill = false)) {
                item("new") {
                    AppListRow(stringResource(R.string.ui_parity_new_playlist),leading = { AppSymbol(UiSymbol.Add) },
                        onClick = { screen = "new" })
                }
                itemsIndexed(lists,key = { _, list -> list.id }) { i,list ->
                    AppListRow(list.name,groupPosition = GroupPosition(i,lists.size),onClick = {
                        actions.addPlaylistTracks(list.id,listOf(track.id)) { count ->
                            onMessage(if (count == null) resources.getString(R.string.ui_parity_operation_failed)
                                else if (count == 0) resources.getString(R.string.ui_parity_already_in,list.name)
                                else resources.getQuantityString(R.plurals.ui_parity_added_tracks,count,count))
                        }
                        onDismiss()
                    })
                }
            }
        }
        return
    }
    if (screen == "new") {
        MusicNameDialog(stringResource(R.string.ui_parity_new_playlist),"",stringResource(R.string.ui_parity_create),{ screen = "menu" }) { name ->
            actions.createPlaylist(name,listOf(track.id)) { id ->
                onMessage(resources.getString(if (id == null) R.string.ui_parity_operation_failed else R.string.ui_parity_playlist_created))
            }
            onDismiss()
        }
        return
    }
    val liked = track.id in library.likedIds
    MusicModalPanel(track.title,onDismiss) {
        LazyColumn(Modifier.weight(1f,fill = false),verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item("actions") {
                AppListGroup {
                    if (showPlay) AppListRow(stringResource(R.string.ui_music_play),leading = { AppSymbol(UiSymbol.Play) },enabled = playback.connected,
                        onClick = { play(); onDismiss() })
                    if (playback.connected && !playback.externalPlaying) {
                        AppListRow(stringResource(R.string.ui_music_queue_next),leading = { AppSymbol(UiSymbol.Queue) },
                            onClick = { basic.enqueue(track.id,true); onDismiss() })
                        AppListRow(stringResource(R.string.ui_music_queue_add),leading = { AppSymbol(UiSymbol.PlaylistsAdd) },
                            onClick = { basic.enqueue(track.id,false); onDismiss() })
                    }
                    AppListRow(stringResource(if (liked) R.string.ui_music_unlike else R.string.ui_music_like),
                        leading = { AppSymbol(if (liked) UiSymbol.Like else UiSymbol.LikeFilled) },
                        onClick = { basic.setLiked(track.id,!liked); onDismiss() })
                    AppListRow(stringResource(R.string.ui_parity_add_to_playlist),leading = { AppSymbol(UiSymbol.PlaylistsAdd) },onClick = { screen = "playlists" })
                    AppListRow(stringResource(R.string.ui_parity_go_album),leading = { AppSymbol(UiSymbol.Albums) },
                        onClick = { onDismiss(); goAlbum(track.albumId) })
                    AppListRow(stringResource(R.string.ui_parity_go_artist),leading = { AppSymbol(UiSymbol.Artists) },
                        onClick = { onDismiss(); goArtist(track.artistId) })
                    AppListRow(stringResource(R.string.ui_parity_song_info),leading = { AppSymbol(UiSymbol.Info) },onClick = { screen = "info" })
                    AppListRow(stringResource(R.string.ui_parity_share_track),leading = { AppSymbol(UiSymbol.Share) },enabled = !busy,onClick = {
                        busy = true
                        scope.launch {
                            val intent = actions.shareTrack(track.id)
                            val ok = if (intent == null) false else try { context.startActivity(intent); true }
                                catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
                            busy = false
                            if (ok) onDismiss() else onMessage(resources.getString(R.string.ui_parity_share_failed))
                        }
                    })
                    AppListRow(stringResource(R.string.ui_parity_delete_track),leading = { AppSymbol(UiSymbol.Delete) },enabled = !busy,onClick = { screen = "delete" })
                }
            }
        }
    }
    if (screen == "delete") AppDialog(
        stringResource(R.string.ui_parity_delete_track),stringResource(R.string.ui_parity_delete_track_confirm,track.title),
        stringResource(R.string.ui_parity_delete),stringResource(R.string.ui_parity_cancel),
        onConfirm = {
            screen = "menu"; busy = true
            scope.launch {
                val request = actions.deleteTrackRequest(track.id)
                if (request == null) {
                    busy = false; onMessage(resources.getString(R.string.ui_parity_delete_failed))
                } else {
                    val launched = requestDelete?.invoke(track.id,request)==true
                    busy = false
                    if(launched) onDismiss() else onMessage(resources.getString(R.string.ui_parity_delete_failed))
                }
            }
        },onDismiss = { screen = "menu" })
}

@Composable
internal fun SongMetadataRows(metadata: MusicTrackMetadata) {
    val context = LocalContext.current
    val track = metadata.track
    val rows = buildList {
        add(stringResource(R.string.ui_parity_meta_title) to track.title)
        add(stringResource(R.string.ui_music_artists) to track.artist)
        add(stringResource(R.string.ui_music_albums) to track.album)
        add(stringResource(R.string.ui_parity_meta_file) to metadata.fileName)
        add(stringResource(R.string.ui_parity_meta_folder) to metadata.relativePath)
        add(stringResource(R.string.ui_parity_meta_size) to Formatter.formatFileSize(context,metadata.sizeBytes))
        add(stringResource(R.string.ui_parity_meta_duration) to mediaTime(track.durationMs))
        metadata.mime?.let { add(stringResource(R.string.ui_parity_meta_format) to it) }
        metadata.year?.let { add(stringResource(R.string.ui_parity_meta_year) to it.toString()) }
        metadata.albumArtistTag?.let { add(stringResource(R.string.ui_parity_meta_album_artist) to it) }
        metadata.trackNo?.let { add(stringResource(R.string.ui_parity_meta_track_no) to it.toString()) }
        metadata.discNo?.let { add(stringResource(R.string.ui_parity_meta_disc_no) to it.toString()) }
        metadata.addedSeconds?.let { add(stringResource(R.string.ui_parity_meta_added) to DateFormat.getDateTimeInstance().format(Date(it*1000L))) }
        metadata.genre?.let { add(stringResource(R.string.ui_parity_genres) to it) }
        metadata.sampleRateHz?.let { add(stringResource(R.string.ui_parity_meta_sample_rate) to stringResource(R.string.ui_parity_meta_hz,it)) }
        metadata.bitsPerSample?.let { add(stringResource(R.string.ui_parity_meta_depth) to stringResource(R.string.ui_parity_meta_bits,it)) }
        metadata.bitrate?.let { add(stringResource(R.string.ui_parity_meta_bitrate) to stringResource(R.string.ui_parity_meta_kbps,it/1000)) }
        if (metadata.modifiedSeconds > 0L) add(stringResource(R.string.ui_parity_meta_modified) to
            DateFormat.getDateTimeInstance().format(Date(metadata.modifiedSeconds*1000L)))
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
        itemsIndexed(rows) { i,(label,value) ->
            AppListRow(label,subtitle = value,groupPosition = GroupPosition(i,rows.size))
        }
    }
}
