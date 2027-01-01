package com.gregmking.modemade.music.ui.pages

import android.content.ActivityNotFoundException
import android.text.format.Formatter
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
import com.gregmking.modemade.music.ui.MusicPanelLoading
import com.gregmking.modemade.music.ui.PlatformSongMenu
import com.gregmking.modemade.music.ui.mediaTime
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

/** Something to do with a song. The player has buttons of its own for those that are [inPlayer], or they say little about the song that plays. */
internal class SongTool(val label: String, val symbol: UiSymbol, val onClick: () -> Unit, val detail: String? = null, val enabled: Boolean = true,
    val removes: Boolean = false, val inPlayer: Boolean = false)

/** All of it, in a panel. */
@Composable
internal fun MusicSongPanel(title: String, tools: List<SongTool>, close: () -> Unit) = MusicModalPanel(title,close) {
    LazyColumn(Modifier.weight(1f,fill = false),verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item("actions") {
            AppListGroup {
                for (tool in tools) AppListRow(tool.label,subtitle = tool.detail,leading = { AppSymbol(tool.symbol) },enabled = tool.enabled,onClick = tool.onClick)
            }
        }
    }
}

/** Song actions are local ID-based commands, never arbitrary URI operations. */
@Composable
internal fun MusicSongToolsPanel(
    track: MusicTrackUi, library: MusicLibraryUiState, playback: PlaybackState, state: MusicPagesState,
    basic: MusicActions, actions: MusicPageActions, play: ()->Unit,
    goAlbum: (Long)->Unit, goArtist: (Long)->Unit, onDismiss: ()->Unit, onMessage: (String)->Unit,
    showPlay: Boolean = true,
    /** What is about the player itself, before what is about the song. */
    playerTools: List<SongTool> = emptyList(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var screen by rememberSaveable(track.id) { mutableStateOf("menu") }
    var busy by remember { mutableStateOf(false) }
    val requestDelete = LocalMusicPages.current.requestDelete
    if (screen == "info") {
        val metadata by produceState<Pair<Boolean,MusicTrackMetadata?>>(false to null,track.id) {
            value = true to actions.metadata(track.id)
        }
        MusicModalPanel(stringResource(R.string.ui_song_info),{ screen = "menu" }) {
            val info = metadata.second
            if (!metadata.first) MusicPanelLoading(stringResource(R.string.ui_music_loading_info))
            else if (info == null) AppStatus(StatusKind.Empty,stringResource(R.string.ui_song_unavailable))
            else SongMetadataRows(info)
        }
        return
    }
    if (screen == "playlists") {
        MusicPlaylistPicker(listOf(track.id),state,actions,{ screen = "menu" },onDismiss,onMessage)
        return
    }
    val liked = track.id in library.likedIds
    val queued = playback.connected && !playback.externalPlaying
    val tools = playerTools + listOfNotNull(
        if (showPlay) SongTool(stringResource(R.string.ui_music_play),UiSymbol.Play,{ play(); onDismiss() },enabled = playback.connected) else null,
        if (queued) SongTool(stringResource(R.string.ui_music_queue_next),UiSymbol.Queue,{ basic.enqueue(track.id,true); onDismiss() },inPlayer = true) else null,
        if (queued) SongTool(stringResource(R.string.ui_music_queue_add),UiSymbol.PlaylistsAdd,{ basic.enqueue(track.id,false); onDismiss() },inPlayer = true) else null,
        SongTool(stringResource(if (liked) R.string.ui_music_unlike else R.string.ui_music_like),if (liked) UiSymbol.Like else UiSymbol.LikeFilled,
            { basic.setLiked(track.id,!liked); onDismiss() },inPlayer = true),
        SongTool(stringResource(R.string.ui_add_to_playlist),UiSymbol.PlaylistsAdd,{ screen = "playlists" },inPlayer = true),
        SongTool(stringResource(R.string.ui_go_album),UiSymbol.Albums,{ onDismiss(); goAlbum(track.albumId) }),
        SongTool(stringResource(R.string.ui_go_artist),UiSymbol.Artists,{ onDismiss(); goArtist(track.artistId) }),
        SongTool(stringResource(R.string.ui_song_info),UiSymbol.Info,{ screen = "info" }),
        SongTool(stringResource(R.string.ui_share_track),UiSymbol.Share,{
            busy = true
            scope.launch {
                val intent = actions.shareTrack(track.id)
                val ok = if (intent == null) false else try { context.startActivity(intent); true }
                    catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
                busy = false
                if (ok) onDismiss() else onMessage(resources.getString(R.string.ui_share_failed))
            }
        },enabled = !busy),
        SongTool(stringResource(R.string.ui_delete_track),UiSymbol.Delete,{ screen = "delete" },enabled = !busy,removes = true),
    )
    PlatformSongMenu(track.title,tools,overPlayer = !showPlay,onDismiss)
    if (screen == "delete") AppDialog(
        stringResource(R.string.ui_delete_track),stringResource(R.string.ui_delete_track_confirm,track.title),
        stringResource(R.string.ui_delete),stringResource(R.string.ui_cancel),
        onConfirm = {
            screen = "menu"; busy = true
            scope.launch {
                val request = actions.deleteTrackRequest(track.id)
                if (request == null) {
                    busy = false; onMessage(resources.getString(R.string.ui_delete_failed))
                } else {
                    val launched = requestDelete(track.id,request)
                    busy = false
                    if(launched) onDismiss() else onMessage(resources.getString(R.string.ui_delete_failed))
                }
            }
        },onDismiss = { screen = "menu" },destructive = true)
}

@Composable
internal fun SongMetadataRows(metadata: MusicTrackMetadata) {
    val context = LocalContext.current
    val track = metadata.track
    val rows = buildList {
        add(stringResource(R.string.ui_meta_title) to track.title)
        add(stringResource(R.string.ui_music_artists) to track.artist)
        add(stringResource(R.string.ui_music_albums) to track.album)
        add(stringResource(R.string.ui_meta_file) to metadata.fileName)
        add(stringResource(R.string.ui_meta_folder) to metadata.relativePath)
        add(stringResource(R.string.ui_meta_size) to Formatter.formatFileSize(context,metadata.sizeBytes))
        add(stringResource(R.string.ui_meta_duration) to mediaTime(track.durationMs))
        metadata.mime?.let { add(stringResource(R.string.ui_meta_format) to it) }
        metadata.year?.let { add(stringResource(R.string.ui_meta_year) to it.toString()) }
        metadata.albumArtistTag?.let { add(stringResource(R.string.ui_meta_album_artist) to it) }
        metadata.trackNo?.let { add(stringResource(R.string.ui_meta_track_no) to it.toString()) }
        metadata.discNo?.let { add(stringResource(R.string.ui_meta_disc_no) to it.toString()) }
        metadata.addedSeconds?.let { add(stringResource(R.string.ui_meta_added) to DateFormat.getDateTimeInstance().format(Date(it*1000L))) }
        metadata.genre?.let { add(stringResource(R.string.ui_genres) to it) }
        metadata.sampleRateHz?.let { add(stringResource(R.string.ui_meta_sample_rate) to stringResource(R.string.ui_meta_hz,it)) }
        metadata.bitsPerSample?.let { add(stringResource(R.string.ui_meta_depth) to stringResource(R.string.ui_meta_bits,it)) }
        metadata.bitrate?.let { add(stringResource(R.string.ui_meta_bitrate) to stringResource(R.string.ui_meta_kbps,it/1000)) }
        if (metadata.modifiedSeconds > 0L) add(stringResource(R.string.ui_meta_modified) to
            DateFormat.getDateTimeInstance().format(Date(metadata.modifiedSeconds*1000L)))
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
        itemsIndexed(rows) { i,(label,value) ->
            AppListRow(label,subtitle = value,groupPosition = GroupPosition(i,rows.size))
        }
    }
}
