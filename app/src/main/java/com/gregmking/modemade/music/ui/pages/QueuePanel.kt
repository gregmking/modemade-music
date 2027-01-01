@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gregmking.modemade.music.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.ui.*
import kotlinx.coroutines.delay
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** The whole queue as it plays, repeats included, without files opened from outside the library. */
internal fun savableQueueIds(playback: PlaybackState): List<Long> =
    playback.playOrder.mapNotNull(playback.queue::getOrNull).filter { !it.isExternal }.map { it.id }

/** The queue UI holds only a drag projection; the Media3 service owns its real canonical queue. */
@Composable
internal fun MusicQueuePanel(
    playback: PlaybackState, library: MusicLibraryUiState, basic: MusicActions, actions: MusicPageActions,
    onMessage: (String)->Unit, close: ()->Unit,
) = MusicQueue(playback,library,basic,actions,onMessage,close,asPanel = true) { title,_,body -> MusicModalPanel(title,close,body) }

/** [frame] puts the queue somewhere. It gets its name, "4/16" for the song that plays, and the list. A panel makes way for the name of a new playlist. */
@Composable
internal fun MusicQueue(
    playback: PlaybackState, library: MusicLibraryUiState, basic: MusicActions, actions: MusicPageActions,
    onMessage: (String)->Unit, close: ()->Unit, asPanel: Boolean = false,
    frame: @Composable (title: String, count: String, body: @Composable ColumnScope.()->Unit)->Unit,
) {
    val resources = LocalResources.current
    val current = playback.current ?: return
    val occurrence = playback.interactionKey()
    val server = remember(playback.playOrder,playback.currentIndex,playback.queue) {
        upcomingQueuePositions(playback.playOrder,playback.currentIndex,playback.queue.size)
    }
    var rows by remember(occurrence) { mutableStateOf(server) }
    var dragging by remember(occurrence) { mutableStateOf(false) }
    var busy by remember(occurrence) { mutableStateOf(false) }
    val latestPlayback by rememberUpdatedState(playback)
    val latestServer by rememberUpdatedState(server)
    val listState = rememberLazyListState()
    val haptics = rememberUiHaptics()
    val byId = remember(library.tracks) { library.tracks.associateBy { it.id } }
    var original by remember(occurrence) { mutableStateOf<List<QueuePosition>>(emptyList()) }
    var originalKey by remember(occurrence) { mutableStateOf<PlaybackInteractionKey?>(null) }
    var originalRevision by remember(occurrence) { mutableLongStateOf(0L) }
    var originalId by remember(occurrence) { mutableLongStateOf(-1L) }
    var originalIds by remember(occurrence) { mutableStateOf<List<Long>>(emptyList()) }
    var lifted by remember(occurrence) { mutableStateOf<QueuePosition?>(null) }
    fun key(row: QueuePosition): Pair<Int,Long> = row.canonicalIndex to (playback.queue.getOrNull(row.canonicalIndex)?.id ?: -1L)
    LaunchedEffect(server,occurrence,playback.queueRevision) {
        if (dragging && playback.queueRevision != originalRevision) {
            // A real queue/track change interrupted the gesture. Retire the drag before
            // it can issue a stale edit against different canonical occurrences.
            dragging = false; lifted = null
        }
        if (!dragging) { rows = server; busy = false }
    }
    LaunchedEffect(busy) { if (busy) { delay(3_000); busy = false; rows = latestServer } }
    val reorder = rememberReorderableLazyListState(listState) { from,to ->
        if (dragging && !busy) {
            val i = rows.indexOfFirst { key(it) == from.key }
            val j = rows.indexOfFirst { key(it) == to.key }
            if (i>=0 && j>=0 && i!=j) {
                rows = rows.toMutableList().apply { add(j,removeAt(i)) }
                haptics(UiHaptic.Select)
            }
        }
    }
    fun commitDrag() {
        val start = lifted
        val unchanged = originalKey == latestPlayback.interactionKey() && original == latestServer &&
            originalRevision == latestPlayback.queueRevision
        val targetIndex = start?.let(rows::indexOf) ?: -1
        dragging = false
        lifted = null
        if (unchanged && start != null && targetIndex in original.indices) {
            val destination = original[targetIndex]
            if (start.displayIndex != destination.displayIndex) {
                busy = true
                actions.moveQueue(start.displayIndex,destination.displayIndex,originalId,originalRevision,
                    originalIds.getOrNull(destination.canonicalIndex) ?: -1L)
                return
            }
        }
        rows = latestServer
    }
    HoldPlaceOnMove(listState,rows.map(::key),dragging)
    val saveable = remember(playback.queue,playback.playOrder) { savableQueueIds(playback) }
    var naming by rememberSaveable { mutableStateOf(false) }
    // Taken when asked: the queue may move on while a name is typed.
    var savedIds by rememberSaveable { mutableStateOf(longArrayOf()) }
    if (naming) {
        MusicNameDialog(stringResource(R.string.ui_queue_save),"",stringResource(R.string.ui_save),{ naming = false }) { name ->
            naming = false
            actions.createPlaylist(name,savedIds.toList()) { id ->
                onMessage(resources.getString(if (id == null) R.string.ui_operation_failed else R.string.ui_playlist_created))
            }
            close()
        }
        if (asPanel) return
    }
    frame(stringResource(R.string.ui_music_queue),
        stringResource(R.string.ui_music_queue_place,playback.playOrder.indexOf(playback.currentIndex) + 1,playback.playOrder.size)) {
        AppListRow(current.title,subtitle = current.artist,
            artwork = { MusicArtwork(byId[current.id]?.artworkPath ?: localArtworkPath(current.artworkUri), Modifier.fillMaxSize(), title = current.album ?: current.title) },
            artworkSize = if (asPanel) 56.dp else 44.dp,current = true,playing = playback.playing,
            // Inside the player it can be paused here too.
            onClick = if (asPanel || !playback.connected) null else basic::togglePlaying,
            trailing = if (asPanel) null else { { AppSymbol(if (playback.showPause) UiSymbol.Pause else UiSymbol.Play, stringResource(if (playback.showPause) R.string.ui_music_pause else R.string.ui_music_play)) } },
            stateDescription = stringResource(if (playback.playing) R.string.ui_music_playing else R.string.ui_music_paused))
        if (rows.isEmpty()) AppStatus(StatusKind.Empty,stringResource(R.string.ui_music_queue_empty))
        else MusicSwipeList(state = listState,modifier = Modifier.weight(1f,fill = false),verticalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(rows,key = { _,row -> key(row) }) { index,row ->
                val entry = playback.queue.getOrNull(row.canonicalIndex) ?: return@itemsIndexed
                val actionEnabled = playback.connected && !busy && !dragging
                // A row that loses its tap or swipe handler while touched cancels every touch inside
                // it, the drag included. So a drag leaves both in place, and they do nothing.
                val remove = if (playback.connected) LabeledAction(stringResource(R.string.ui_queue_remove),
                    { if (!busy && !dragging) actions.removeQueueIndex(row.canonicalIndex,entry.id,playback.queueRevision) },
                    icon = { AppSymbol(UiSymbol.QueueRemove) }, removes = true) else null
                ReorderableItem(reorder,key = key(row)) { held ->
                    // Inside the player a row has no ground of its own, and would show those it passes over.
                    AppListRow(entry.title,if (held && !asPanel) Modifier.background(Modemade.tokens.colors.page,Modemade.tokens.shapes.artwork) else Modifier,subtitle = entry.artist,
                        artwork = { MusicArtwork(byId[entry.id]?.artworkPath ?: localArtworkPath(entry.artworkUri), Modifier.fillMaxSize(), title = entry.album ?: entry.title) },
                        artworkSize = 44.dp,groupPosition = GroupPosition(index,rows.size),
                        interactionKey = Triple(row.canonicalIndex,entry.id,playback.queueRevision),
                        onClick = if (playback.connected) ({ if (!busy && !dragging) actions.playQueueIndex(row.canonicalIndex,entry.id,playback.queueRevision) }) else null,
                        swipeStart = remove,swipeEnd = remove,
                        trailing = {
                            fun moveTo(to: Int): (() -> Unit)? = rows.getOrNull(to)?.takeIf { actionEnabled }?.let { target -> {
                                actions.moveQueue(row.displayIndex,target.displayIndex,entry.id,playback.queueRevision,
                                    playback.queue.getOrNull(target.canonicalIndex)?.id ?: -1L)
                            } }
                            MusicDragHandle(Modifier.draggableHandle(enabled = !busy && playback.connected,
                                onDragStarted = {
                                    original = server; originalKey = occurrence; lifted = row
                                    originalRevision = playback.queueRevision; originalId = entry.id
                                    originalIds = playback.queue.map { it.id }
                                    dragging = true; haptics(UiHaptic.Select)
                                },
                                onDragStopped = { commitDrag(); haptics(UiHaptic.Confirm) }), moveTo(index-1), moveTo(index+1))
                        })
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (saveable.isNotEmpty()) AppButton(stringResource(R.string.ui_queue_save),
                { savedIds = saveable.toLongArray(); naming = true },
                kind = ButtonKind.Text,enabled = !busy && !dragging)
            val messages = LocalUiMessages.current
            val cleared = stringResource(R.string.ui_music_queue_cleared)
            if (rows.isNotEmpty()) AppButton(stringResource(R.string.ui_music_clear_queue),{ basic.clearUpNext(); messages?.show(cleared) },
                kind = ButtonKind.Text,enabled = playback.connected && !busy && !dragging)
        }
    }
}
