package com.gregmking.modemade.music.ui.pages

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.ui.MusicModalPanel

/** Group actions preserve the actual collection's playback and ordered IDs. */
internal data class MusicGroupTarget(
    val title: String, val ids: List<Long>,
    val play: (Boolean)->Unit, val enqueue: (Boolean)->Unit,
    val openArtist: (() -> Unit)? = null,
)

@Composable
internal fun MusicGroupMenu(target: MusicGroupTarget, state: MusicPagesState, playback: PlaybackState,
    actions: MusicPageActions, close: ()->Unit, onMessage: (String)->Unit) {
    var step by rememberSaveable { mutableStateOf("menu") }
    if (step == "playlists") MusicPlaylistPicker(target.ids,state,actions,{ step = "menu" },close,onMessage)
    else MusicModalPanel(target.title,close) {
        AppListGroup {
            AppListRow(stringResource(R.string.ui_music_play),leading={AppSymbol(UiSymbol.Play)},
                enabled=playback.connected && target.ids.isNotEmpty(),onClick={target.play(false);close()})
            AppListRow(stringResource(R.string.ui_music_shuffle),leading={AppSymbol(UiSymbol.Shuffle)},
                enabled=playback.connected && target.ids.isNotEmpty(),onClick={target.play(true);close()})
            if (playback.connected && !playback.externalPlaying) {
                AppListRow(stringResource(R.string.ui_music_queue_next),leading={AppSymbol(UiSymbol.Queue)},
                    enabled=target.ids.isNotEmpty(),onClick={target.enqueue(true);close()})
                AppListRow(stringResource(R.string.ui_music_queue_add),leading={AppSymbol(UiSymbol.PlaylistsAdd)},
                    enabled=target.ids.isNotEmpty(),onClick={target.enqueue(false);close()})
            }
            target.openArtist?.let { open -> AppListRow(stringResource(R.string.ui_go_artist),leading={AppSymbol(UiSymbol.Artists)},onClick={close();open()}) }
            AppListRow(stringResource(R.string.ui_add_to_playlist),leading={AppSymbol(UiSymbol.PlaylistsAdd)},
                enabled=target.ids.isNotEmpty(),onClick={step="playlists"})
        }
    }
}

/** Puts [ids] in one of the listener's own playlists, or in a new one. */
@Composable
internal fun MusicPlaylistPicker(ids: List<Long>, state: MusicPagesState, actions: MusicPageActions,
    back: ()->Unit, close: ()->Unit, onMessage: (String)->Unit) {
    val resources = LocalResources.current
    var naming by rememberSaveable { mutableStateOf(false) }
    if (naming) {
        MusicNameDialog(stringResource(R.string.ui_new_playlist),"",stringResource(R.string.ui_create),{ naming = false }) {
            actions.createPlaylist(it,ids) { id ->
                onMessage(resources.getString(if (id == null) R.string.ui_operation_failed else R.string.ui_playlist_created))
            }
            close()
        }
        return
    }
    val lists = state.collections.playlists.filter { it.smart == null }
    MusicModalPanel(stringResource(R.string.ui_add_to_playlist),back) {
        LazyColumn(Modifier.weight(1f,fill = false)) {
            item("new") { AppListRow(stringResource(R.string.ui_new_playlist),leading = { AppSymbol(UiSymbol.Add) },onClick = { naming = true }) }
            itemsIndexed(lists,key = { _,list -> list.id }) { i,list ->
                AppListRow(list.name,groupPosition = GroupPosition(i,lists.size),onClick = {
                    actions.addPlaylistTracks(list.id,ids) { count ->
                        onMessage(when (count) {
                            null -> resources.getString(R.string.ui_operation_failed)
                            0 -> resources.getString(R.string.ui_already_in,list.name)
                            else -> resources.getQuantityString(R.plurals.ui_added_tracks,count,count)
                        })
                    }
                    close()
                })
            }
        }
    }
}
