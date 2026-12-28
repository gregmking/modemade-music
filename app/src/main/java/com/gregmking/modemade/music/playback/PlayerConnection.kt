@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.gregmking.modemade.music.playback

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.di.ApplicationScope
import com.gregmking.modemade.music.settings.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** One main-thread MediaController per process, independent of the chosen UI renderer. */
@Singleton
class PlayerConnection @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val settings: SettingsRepository,
) {
    private val controller = MutableStateFlow<MediaController?>(null)
    val player: StateFlow<Player?> = controller.asStateFlow()
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()
    private var connecting: Job? = null
    private var progress: Job? = null
    private var epoch = 0L
    private val interactionRevision = MediaInteractionRevision()
    private var active = false

    private fun permitted(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun connect() {
        if (!permitted()) return
        active = true
        if (controller.value != null || connecting?.isActive == true) return
        val requested = epoch
        connecting = scope.launch(Dispatchers.Main.immediate) {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            var wait = 500L
            while (active && requested == epoch && permitted()) {
                val future = MediaController.Builder(context, token)
                    .setListener(object : MediaController.Listener {
                        override fun onDisconnected(disconnected: MediaController) {
                            if (controller.value !== disconnected) return
                            detach()
                            connecting = null
                            if (active && permitted()) connect()
                        }

                        override fun onExtrasChanged(updated: MediaController, extras: Bundle) {
                            if (controller.value === updated) publish(updated)
                        }
                    }).buildAsync()
                try {
                    val found = future.await()
                    if (!active || requested != epoch || !permitted() || !found.isConnected) {
                        found.release()
                        if (!active || requested != epoch || !permitted()) return@launch
                    } else {
                        found.addListener(listener)
                        // Dispatch restore before waking UI commands waiting for controller connection.
                        if (found.mediaItemCount == 0) found.sendCustomCommand(SessionCommand(Commands.RESTORE, Bundle.EMPTY), Bundle.EMPTY)
                        interactionRevision.attachmentChanged()
                        controller.value = found
                        publish(found)
                        startProgress(found)
                        return@launch
                    }
                } catch (e: CancellationException) {
                    MediaController.releaseFuture(future)
                    throw e
                } catch (_: Exception) {
                    MediaController.releaseFuture(future)
                }
                _state.value = PlaybackState(interactionRevision = interactionRevision.value, error = context.getString(R.string.music_playback_not_connected))
                delay(wait)
                wait = (wait * 2).coerceAtMost(10_000)
            }
        }
    }

    private fun startProgress(found: MediaController) {
        progress?.cancel()
        progress = scope.launch(Dispatchers.Main.immediate) {
            while (controller.value === found && active) {
                if (!permitted()) { permissionLost(); return@launch }
                if (found.isPlaying) {
                    val current = found.currentPosition.coerceAtLeast(0)
                    if (current != _state.value.positionMs) _state.value = _state.value.copy(positionMs = current)
                }
                delay(250)
            }
        }
    }

    private fun detach() {
        progress?.cancel()
        progress = null
        val old = controller.value
        controller.value = null
        interactionRevision.attachmentChanged()
        old?.removeListener(listener)
        old?.release()
        _state.value = PlaybackState(interactionRevision = interactionRevision.value)
    }

    /** Release the UI binding; the service and active notification remain independent. */
    fun close() {
        active = false
        epoch++
        connecting?.cancel()
        connecting = null
        detach()
    }

    /** No playback or scan-derived URI resolution when the library permission goes away. */
    fun permissionLost() {
        active = false
        epoch++
        connecting?.cancel()
        connecting = null
        progress?.cancel()
        progress = null
        val old = controller.value
        controller.value = null
        old?.removeListener(listener)
        _state.value = PlaybackState(interactionRevision = interactionRevision.value)
        if (old != null) {
            // Once the service has handled the request, release the old binding. New grants can
            // reconnect immediately, and the service rechecks permission before clearing.
            scope.launch(Dispatchers.Main.immediate) {
                try {
                    withTimeoutOrNull(2_000) {
                        old.sendCustomCommand(SessionCommand(Commands.PERMISSION_LOST, Bundle.EMPTY), Bundle.EMPTY).await()
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { }
                finally { old.release() }
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            interactionRevision.mediaTransition()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            interactionRevision.timelineChanged(reason)
        }

        override fun onEvents(player: Player, events: Player.Events) {
            controller.value?.let(::publish)
        }
    }

    private fun publish(found: MediaController) {
        val queue = (0 until found.mediaItemCount).map { i ->
            val item = found.getMediaItemAt(i)
            val meta = item.mediaMetadata
            PlaybackTrack(
                id = item.mediaId.toLongOrNull() ?: -1L,
                uri = item.localConfiguration?.uri?.toString(),
                title = meta.title?.toString().orEmpty(),
                artist = meta.artist?.toString().orEmpty(),
                album = meta.albumTitle?.toString(),
                durationMs = meta.durationMs?.coerceAtLeast(0) ?: 0,
                artworkUri = meta.artworkUri?.toString(),
            )
        }
        val index = found.currentMediaItemIndex.takeIf { it in queue.indices } ?: -1
        val duration = found.duration.takeIf { it != C.TIME_UNSET && it >= 0 }
            ?: queue.getOrNull(index)?.durationMs ?: 0
        val label = listOfNotNull(found.playlistMetadata.subtitle?.toString(), found.playlistMetadata.title?.toString())
            .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null }
        _state.value = PlaybackState(
            connected = true, queue = queue, playOrder = found.playOrder(), currentIndex = index,
            interactionRevision = interactionRevision.value,
            positionMs = found.currentPosition.coerceAtLeast(0), durationMs = duration,
            playing = found.isPlaying, playWhenReady = found.playWhenReady,
            buffering = found.playbackState == Player.STATE_BUFFERING,
            shuffle = found.shuffleModeEnabled,
            repeat = when (found.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.All
                Player.REPEAT_MODE_ONE -> RepeatMode.One
                else -> RepeatMode.Off
            },
            canPrevious = found.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS) && index >= 0,
            canNext = found.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT) && found.hasNextMediaItem(),
            contextLabel = label,
            sleepTimer = SessionExtras.sleepTimer(found.sessionExtras),
            audioSessionId = SessionExtras.audioSession(found.sessionExtras),
            normalizationEnabled = found.sessionExtras.getBoolean(PlaybackService.NORMALIZATION_EXTRA),
            crossfadeSeconds = found.sessionExtras.getInt(PlaybackService.CROSSFADE_EXTRA),
            error = found.sessionExtras.getString(PlaybackService.ERROR_EXTRA)
                ?: found.playerError?.let { context.getString(R.string.music_playback_failed) },
        )
    }

    /** App methods are main-thread UI actions. Pending requests cannot survive permission loss or close. */
    private fun withController(block: (MediaController) -> Unit) {
        if (!permitted()) return
        connect()
        val requested = epoch
        scope.launch(Dispatchers.Main.immediate) {
            val found = withTimeoutOrNull(10_000) { controller.filterNotNull().first() }
            if (found != null && requested == epoch && active && permitted()) block(found)
        }
    }

    private fun send(command: String, args: Bundle = Bundle.EMPTY) = withController {
        it.sendCustomCommand(SessionCommand(command, Bundle.EMPTY), args)
    }

    /** Voice requests are local library searches; the service resolves the actual queue. */
    fun playFromSearch(query: String, extras: Bundle = Bundle.EMPTY) {
        if (!CarLibrary.validVoiceRequest(query, extras)) return
        val args = Bundle().apply {
            putString("query", query)
            for (key in listOf(MediaStore.EXTRA_MEDIA_ARTIST, MediaStore.EXTRA_MEDIA_ALBUM, MediaStore.EXTRA_MEDIA_TITLE)) {
                extras.getString(key)?.let { putString(key, it) }
            }
        }
        send(Commands.PLAY_FROM_SEARCH, args)
    }

    fun play(playContext: PlayContext, startSongId: Long? = null, shuffle: Boolean = false) =
        send(Commands.PLAY_CONTEXT, PlayArgs.bundle(playContext, startSongId, shuffle))
    fun enqueue(kind: String, id: Long, next: Boolean) = send(Commands.ENQUEUE, EnqueueArgs.bundle(kind, id, next))
    fun clearUpNext() = send(Commands.CLEAR_UP_NEXT)
    fun togglePlaying() = send(Commands.TOGGLE_PLAY_PAUSE)
    fun pause() = withController { it.pause() }
    fun seekTo(positionMs: Long) = withController {
        if (it.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) && it.mediaItemCount > 0) {
            val duration = it.duration.takeIf { d -> d != C.TIME_UNSET && d >= 0 } ?: Long.MAX_VALUE
            it.seekTo(positionMs.coerceIn(0, duration))
        }
    }
    fun previous() = withController { if (it.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS)) it.seekToPrevious() }
    fun next() = withController { if (it.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT) && it.hasNextMediaItem()) it.seekToNext() }
    fun toggleShuffle() = send(Commands.TOGGLE_SHUFFLE)
    fun cycleRepeat() = send(Commands.CYCLE_REPEAT)
    fun playQueueIndex(index: Int) = send(Commands.PLAY_QUEUE_INDEX, Bundle().apply { putInt("index", index) })
    fun moveQueue(from: Int, to: Int) = send(Commands.MOVE_IN_QUEUE, QueueArgs.bundle(from, to))
    fun removeSong(id: Long) = send(Commands.REMOVE_SONG, Bundle().apply { putLong("songId", id) })
    fun setSleepTimer(minutes: Int) = send(Commands.SET_SLEEP_TIMER, SleepArgs.bundle(minutes))
    fun audioSession(): Int = state.value.audioSessionId
    fun setNormalization(enabled: Boolean) { scope.launch { settings.setNormalizeVolume(enabled) } }
    fun setCrossfadeSeconds(seconds: Int) { scope.launch { settings.setCrossfadeSeconds(seconds) } }
}
