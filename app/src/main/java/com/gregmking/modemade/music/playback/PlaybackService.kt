@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.gregmking.modemade.music.playback

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.gregmking.modemade.music.MainActivity
import com.gregmking.modemade.music.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlin.random.Random

/**
 * The only player in the app. The activity/controller may disappear while this media session
 * keeps playing and supplies system media controls. All playlist construction stays here.
 */
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {
    @Inject lateinit var queues: QueueBuilder
    @Inject lateinit var store: QueueStore
    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val persistence = Executors.newSingleThreadExecutor()
    private val enqueueLock = Mutex()
    private var pendingPlay: CompletableDeferred<Unit>? = null
    private var generation = 0L
    private var touched = false
    private var saving: Job? = null
    private var positionSaving: Job? = null
    private var badItems = 0
    private var applyingOrder = false
    private var recovering = false
    private var error: String? = null

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.addListener(listener)
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).setAction("com.gregmking.modemade.music.OPEN_NOW_PLAYING")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, player).setCallback(Callback()).setSessionActivity(open).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        saving?.cancel()
        positionSaving?.cancel()
        if (touched) persistNow()
        player.removeListener(listener)
        session?.release()
        session = null
        player.release()
        scope.cancel()
        // The final immutable snapshot is queued behind previous writes, not canceled with the player.
        persistence.shutdown()
        super.onDestroy()
    }

    private fun permitted(): Boolean = checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun publishError(message: Int?) {
        error = message?.let(::getString)
        session?.setSessionExtras(Bundle().apply { putString(ERROR_EXTRA, error) })
    }

    private fun snapshot(): SavedPlayback? {
        val queue = player.queueSnapshot() ?: return null
        val current = player.currentMediaItem?.mediaId?.toLongOrNull() ?: return null
        val index = player.currentMediaItemIndex
        if (queue.songIds.getOrNull(index) != current) return null
        val extras = player.playlistMetadata.extras ?: return null
        val context = PlayContext.of(extras.getString(PlaybackExtras.CONTEXT_KIND), extras.getLong(PlaybackExtras.CONTEXT_ID))
            ?: return null
        return SavedPlayback(queue, context, current, index, player.currentPosition.coerceAtLeast(0),
            player.shuffleModeEnabled, player.repeatMode)
    }

    private fun persistNow() {
        if (!touched || persistence.isShutdown) return
        val value = snapshot()
        persistence.execute { store.save(value) }
    }

    private fun saveSoon() {
        if (!touched) return
        saving?.cancel()
        saving = scope.launch { delay(250); persistNow() }
    }

    private fun permissionLost() {
        saving?.cancel()
        if (touched) persistNow()
        touched = false // retain prior session for later permission re-grant
        generation++
        pendingPlay?.complete(Unit)
        pendingPlay = null
        player.pause()
        player.stop()
        player.clearMediaItems()
        publishError(R.string.music_playback_permission)
    }

    private fun order(shuffle: Boolean, saved: IntArray? = null) {
        applyingOrder = true
        try {
            player.shuffleModeEnabled = shuffle
            if (shuffle) player.shuffleOrRestore(saved)
        } finally { applyingOrder = false }
    }

    private suspend fun playContext(context: PlayContext, startId: Long?, shuffle: Boolean): SessionResult {
        val requested = ++generation
        pendingPlay?.complete(Unit)
        val barrier = CompletableDeferred<Unit>()
        pendingPlay = barrier
        try {
            val queue = queues.build(context)
            if (requested != generation) return result(SessionError.ERROR_INVALID_STATE)
            if (!permitted()) { permissionLost(); return result(SessionError.ERROR_PERMISSION_DENIED) }
            if (queue.items.isEmpty()) {
                publishError(R.string.music_playback_unavailable)
                return result(SessionError.ERROR_BAD_VALUE)
            }
            val start = when {
                startId != null -> queue.items.indexOfFirst { it.mediaId == startId.toString() }
                shuffle -> Random.nextInt(queue.items.size)
                else -> 0
            }
            if (start < 0) {
                publishError(R.string.music_playback_unavailable)
                return result(SessionError.ERROR_BAD_VALUE)
            }
            publishError(null)
            badItems = 0
            player.pause()
            player.setMediaItems(queue.items, start, 0L)
            player.playlistMetadata = queue.metadata
            order(shuffle)
            touched = true
            player.prepare()
            player.play()
            saveSoon()
            return result()
        } finally {
            barrier.complete(Unit)
            if (pendingPlay === barrier) pendingPlay = null
        }
    }

    /** The old session never replaces a newer play request, and always restores paused. */
    private suspend fun restore(): SessionResult {
        if (!permitted()) return result(SessionError.ERROR_PERMISSION_DENIED)
        if (player.mediaItemCount > 0 || pendingPlay != null) return result()
        val requested = generation
        val saved = withContext(Dispatchers.IO) { store.load() } ?: return result()
        val items = queues.songs(saved.queue.songIds)
        var rebuilt: androidx.media3.common.MediaMetadata? = null
        val plan = RestorePlan.choose(saved.currentId, saved.queue, items, saved.currentIndex) {
            queues.build(saved.context).also { rebuilt = it.metadata }.items
        } ?: return result()
        val metadata = if (plan.fromSavedQueue) queues.metadata(saved.context) else rebuilt ?: queues.metadata(saved.context)
        if (requested != generation || player.mediaItemCount != 0 || pendingPlay != null) return result()
        if (!permitted()) return result(SessionError.ERROR_PERMISSION_DENIED)
        publishError(null)
        player.pause()
        player.setMediaItems(plan.items, plan.index, saved.positionMs)
        player.playlistMetadata = metadata
        player.repeatMode = saved.repeatMode
        order(saved.shuffle, plan.order)
        touched = true
        player.prepare()
        saveSoon()
        return result()
    }

    private suspend fun enqueue(kind: String?, id: Long, next: Boolean): SessionResult {
        val requested = generation
        return enqueueLock.withLock {
            pendingPlay?.await()
            if (requested != generation || !permitted()) return@withLock result(SessionError.ERROR_INVALID_STATE)
            val context = if (kind == EnqueueArgs.KIND_SONG) PlayContext.AllSongs else PlayContext.of(kind, id)
                ?: return@withLock result(SessionError.ERROR_BAD_VALUE)
            val items = if (kind == EnqueueArgs.KIND_SONG) queues.songs(listOf(id)) else queues.build(context).items
            val metadata = queues.metadata(context)
            if (requested != generation || !permitted()) return@withLock result(SessionError.ERROR_INVALID_STATE)
            if (items.isEmpty()) {
                publishError(R.string.music_playback_unavailable)
                return@withLock result(SessionError.ERROR_BAD_VALUE)
            }
            if (player.mediaItemCount == 0) {
                generation++
                publishError(null)
                badItems = 0
                player.setMediaItems(items)
                player.playlistMetadata = metadata
                order(false)
                touched = true
                player.prepare()
                player.play()
            } else player.addInPlayOrder(items, next)
            saveSoon()
            result()
        }
    }

    private fun togglePlaying() {
        if (player.mediaItemCount == 0) return
        if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) player.pause()
        else {
            badItems = 0
            publishError(null)
            Util.handlePlayButtonAction(player)
        }
    }

    private val listener = object : Player.Listener {
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled && !applyingOrder) player.reshuffle()
            saveSoon()
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED)) saveSoon()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            positionSaving?.cancel()
            if (isPlaying) {
                // Preparing/briefly starting a broken file must not reset the circuit breaker.
                positionSaving = scope.launch {
                    delay(2_000)
                    if (player.isPlaying) badItems = 0
                    while (player.isPlaying) {
                        delay(8_000)
                        if (player.isPlaying) persistNow()
                    }
                }
            } else saveSoon()
        }

        override fun onPlayerError(error: PlaybackException) {
            if (recovering) return
            if (!permitted()) { permissionLost(); return }
            if (!error.isTheSong() || ++badItems > MAX_BAD_ITEMS) {
                player.pause()
                publishError(R.string.music_playback_failed)
                saveSoon()
                return
            }
            val failed = player.currentMediaItemIndex
            if (failed !in 0 until player.mediaItemCount) {
                player.pause()
                publishError(R.string.music_playback_failed)
                return
            }
            val next = player.nextMediaItemIndex
            val keepPlaying = player.playWhenReady
            recovering = true
            try {
                publishError(R.string.music_playback_skipped)
                if (player.mediaItemCount == 1) {
                    player.stop()
                    player.clearMediaItems()
                } else {
                    val target = QueueOrder.nextIndexAfterRemoving(failed, next)
                    player.removeMediaItem(failed)
                    if (target == null) {
                        player.pause()
                        player.stop()
                    } else {
                        player.seekTo(target, 0L)
                        player.prepare()
                        player.playWhenReady = keepPlaying
                    }
                }
            } finally { recovering = false }
            saveSoon()
        }
    }

    private fun result(code: Int = SessionResult.RESULT_SUCCESS) = SessionResult(code)

    private inner class Callback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            connectionResult(this@PlaybackService, session, controller)

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand, args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (!controller.isOwnApp(this@PlaybackService)) return Futures.immediateFuture(result(SessionError.ERROR_PERMISSION_DENIED))
            if (customCommand.customAction == Commands.PERMISSION_LOST) {
                if (!permitted()) permissionLost()
                return Futures.immediateFuture(result())
            }
            if (!permitted()) {
                permissionLost()
                return Futures.immediateFuture(result(SessionError.ERROR_PERMISSION_DENIED))
            }
            return scope.future {
                try {
                    when (customCommand.customAction) {
                        Commands.PLAY_CONTEXT -> {
                            val context = PlayArgs.context(args) ?: return@future result(SessionError.ERROR_BAD_VALUE)
                            playContext(context, PlayArgs.start(args), PlayArgs.shuffle(args))
                        }
                        Commands.RESTORE -> restore()
                        Commands.ENQUEUE -> enqueue(EnqueueArgs.kind(args), EnqueueArgs.id(args), EnqueueArgs.next(args))
                        Commands.MOVE_IN_QUEUE -> result(if (player.moveInPlayOrder(args.getInt(QueueArgs.FROM,-1), args.getInt(QueueArgs.TO,-1)))
                            SessionResult.RESULT_SUCCESS else SessionError.ERROR_BAD_VALUE)
                        Commands.CLEAR_UP_NEXT -> { player.clearUpNext(); result() }
                        Commands.TOGGLE_PLAY_PAUSE -> { togglePlaying(); result() }
                        Commands.TOGGLE_SHUFFLE -> { order(!player.shuffleModeEnabled); saveSoon(); result() }
                        Commands.CYCLE_REPEAT -> {
                            player.repeatMode = when (player.repeatMode) {
                                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                else -> Player.REPEAT_MODE_OFF
                            }
                            result()
                        }
                        Commands.PLAY_QUEUE_INDEX -> {
                            val target = args.getInt("index", -1)
                            if (target !in 0 until player.mediaItemCount) result(SessionError.ERROR_BAD_VALUE)
                            else {
                                publishError(null)
                                player.seekTo(target, 0L)
                                if (player.playbackState == Player.STATE_IDLE) player.prepare()
                                player.play()
                                result()
                            }
                        }
                        else -> result(SessionError.ERROR_BAD_VALUE)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    publishError(R.string.music_playback_failed)
                    result(SessionError.ERROR_INVALID_STATE)
                }
            }
        }
    }

    internal companion object {
        const val ERROR_EXTRA = "musicPlaybackError"
        private const val MAX_BAD_ITEMS = 4
    }
}
