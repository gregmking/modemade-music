@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.gregmking.modemade.music.playback

import android.Manifest
import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.PowerManager
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Timeline
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.LibraryResult
import com.google.common.collect.ImmutableList
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.gregmking.modemade.music.MainActivity
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.di.ApplicationScope
import com.gregmking.modemade.music.library.UserDataRepository
import com.gregmking.modemade.music.settings.SettingsRepository
import com.gregmking.modemade.music.playback.loudness.AlbumTrack
import com.gregmking.modemade.music.playback.loudness.LoudnessStore
import com.gregmking.modemade.music.playback.loudness.LoudnessAnalyzer
import com.gregmking.modemade.music.playback.loudness.ReplayGainReader
import com.gregmking.modemade.music.playback.loudness.NormalizationProcessor
import com.gregmking.modemade.music.playback.widget.MusicWidget
import com.gregmking.modemade.music.playback.widget.WidgetState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.CancellationException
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
import javax.inject.Inject
import kotlin.random.Random

/**
 * The only player in the app. The activity/controller may disappear while this media session
 * keeps playing and supplies system media controls. All playlist construction stays here.
 */
@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {
    @Inject lateinit var queues: QueueBuilder
    @Inject lateinit var car: CarLibrary
    @Inject lateinit var store: QueueStore
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var userData: UserDataRepository
    @Inject lateinit var loudness: LoudnessStore
    @Inject lateinit var analyzer: LoudnessAnalyzer
    @Inject lateinit var replayGain: ReplayGainReader
    @Inject lateinit var levels: SoundLevelStore
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope
    private lateinit var player: ExoPlayer
    private var session: MediaLibrarySession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val enqueueLock = Mutex()
    private var pendingPlay: CompletableDeferred<Unit>? = null
    private var generation = 0L
    private var queueRevision = SystemClock.elapsedRealtimeNanos()
    private data class PendingInstall(val generation: Long, val ids: List<String>, val metadata: MediaMetadata,
        val shuffle: Boolean, val order: IntArray?, val repeat: Int?)
    private var pendingInstall: PendingInstall? = null
    private var touched = false
    private var saving: Job? = null
    private var positionSaving: Job? = null
    private var badItems = 0
    private var applyingOrder = false
    private var recovering = false
    private var error: String? = null
    private lateinit var crossfader: Crossfader
    private val measurer by lazy { UpcomingMeasurer(scope, loudness, analyzer, replayGain) }
    private val listen = ListenCounter()
    private var listenClock: Long? = null
    private var listenDuration = 0L
    private var listenRow: Deferred<Long?>? = null
    private var listening: Job? = null
    private var sleepTimer = SleepTimer.OFF
    private var sleeping: Job? = null
    private var sleepFading = false
    private var sleepGeneration = 0L
    private var announcedSession = C.AUDIO_SESSION_ID_UNSET
    private var destroying = false
    private var likedIds: Set<Long> = emptySet()
    private var lastWidget: WidgetState? = null
    private var widgetTime: Job? = null
    private val powerManager by lazy { getSystemService(PowerManager::class.java) }
    private val normalizationReady = CompletableDeferred<Unit>()
    private val crossfadeReady = CompletableDeferred<Unit>()

    override fun onCreate() {
        super.onCreate()
        MusicWidget.levels = levels::of
        player = newPlayer(main = true)
        player.addListener(listener)
        crossfader = Crossfader(
            initial = player, scope = scope, newPlayer = { newPlayer(main = false) },
            allowed = { loudness.albumInOrder == null && !sleepTimer.endOfSong && !sleepFading },
            handOver = ::handOver,
        )
        crossfader.start()
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).setAction("com.gregmking.modemade.music.OPEN_NOW_PLAYING")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaLibrarySession.Builder(this, player, Callback()).setSessionActivity(open).build()
        announceAudioSession()
        publishExtras()
        refreshButtons()
        scope.launch { userData.likedIds.collect { likedIds = it; refreshButtons(); if (player.currentMediaItem != null) updateWidget() } }
        scope.launch {
            try {
                settings.crossfadeSeconds.collect {
                    crossfader.fadeMs = it * 1_000L
                    crossfadeReady.complete(Unit)
                    publishExtras()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { Log.w("MusicPlayback", "Couldn't read crossfade preference") }
            finally { crossfadeReady.complete(Unit) }
        }
        scope.launch {
            try {
                loudness.load()
                settings.normalizeVolume.collect { enabled ->
                    loudness.enabled = enabled
                    normalizationReady.complete(Unit)
                    measureUpcoming()
                    publishExtras()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { Log.w("MusicPlayback", "Couldn't read normalization preference") }
            finally { normalizationReady.complete(Unit) }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onDestroy() {
        destroying = true
        player.removeListener(listener)
        saving?.cancel()
        positionSaving?.cancel()
        listening?.cancel()
        timeListen()
        saveListen()
        sleeping?.cancel()
        crossfader.release()
        if (announcedSession != C.AUDIO_SESSION_ID_UNSET) Equalizer.announce(this, announcedSession, open = false)
        if (touched) persistNow()
        if (!permitted() || currentExternalUri() != null) MusicWidget.clear(this)
        else widgetSnapshot()?.let { MusicWidget.updateAll(this, it.copy(playing = false)) } ?: MusicWidget.markStopped(this)
        session?.release()
        session = null
        player.release()
        scope.cancel()
        super.onDestroy()
    }

    private fun permitted(): Boolean = checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun publishError(message: Int?) {
        error = message?.let(::getString)
        publishExtras()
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
        if (!touched) return
        // QueueStore belongs to the process; a replacement service sees this submission before disk I/O.
        store.save(snapshot())
    }

    private fun saveSoon() {
        if (!touched || pendingInstall != null) return
        saving?.cancel()
        saving = scope.launch { delay(250); persistNow() }
    }

    private fun permissionLost() {
        saving?.cancel()
        if (touched) persistNow()
        touched = false // retain prior session for later permission re-grant
        generation++
        pendingInstall = null
        pendingPlay?.complete(Unit)
        pendingPlay = null
        setSleepTimer(SleepArgs.OFF)
        crossfader.cancel()
        player.pause()
        player.stop()
        player.clearMediaItems()
        lastWidget = null
        levels.clear()
        MusicWidget.clear(this)
        publishError(R.string.music_playback_permission)
    }

    private fun order(shuffle: Boolean, saved: IntArray? = null) {
        applyingOrder = true
        try {
            player.shuffleModeEnabled = shuffle
            if (shuffle) player.shuffleOrRestore(saved)
        } finally { applyingOrder = false }
    }

    private suspend fun awaitAudioPreferences() {
        normalizationReady.await()
        crossfadeReady.await()
    }

    private fun beginIndexed(queue: Queue, start: Int, shuffle: Boolean): SessionResult {
        publishError(null)
        badItems = 0
        crossfader.cancel()
        player.pause()
        player.setMediaItems(queue.items, start, 0L)
        player.playlistMetadata = queue.metadata
        order(shuffle)
        updateAlbumInOrder()
        measureUpcoming()
        touched = true
        player.prepare()
        player.play()
        saveSoon()
        return result()
    }

    private suspend fun playPlaylistSlot(id: Long, position: Int, expectedId: Long): SessionResult {
        val requested = ++generation
        pendingInstall = null
        pendingPlay?.complete(Unit)
        val barrier = CompletableDeferred<Unit>()
        pendingPlay = barrier
        try {
            awaitAudioPreferences()
            val selection = queues.playlistSlot(id, position, expectedId)
            if (requested != generation) return result(SessionError.ERROR_INVALID_STATE)
            if (!permitted()) { permissionLost(); return result(SessionError.ERROR_PERMISSION_DENIED) }
            if (selection == null) { publishError(R.string.music_playback_unavailable); return result(SessionError.ERROR_BAD_VALUE) }
            return beginIndexed(selection.first, selection.second, false)
        } finally {
            barrier.complete(Unit)
            if (pendingPlay === barrier) pendingPlay = null
        }
    }

    private suspend fun playContext(context: PlayContext, startId: Long?, shuffle: Boolean): SessionResult {
        val requested = ++generation
        pendingInstall = null
        pendingPlay?.complete(Unit)
        val barrier = CompletableDeferred<Unit>()
        pendingPlay = barrier
        try {
            awaitAudioPreferences()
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
            return beginIndexed(queue, start, shuffle)
        } finally {
            barrier.complete(Unit)
            if (pendingPlay === barrier) pendingPlay = null
        }
    }

    private data class Restorable(val saved: SavedPlayback, val plan: RestorePlan, val metadata: MediaMetadata)

    private suspend fun loadRestorable(): Restorable? {
        awaitAudioPreferences()
        val saved = withContext(Dispatchers.IO) { store.load() } ?: return null
        val items = queues.songs(saved.queue.songIds)
        var rebuilt: MediaMetadata? = null
        val plan = RestorePlan.choose(saved.currentId, saved.queue, items, saved.currentIndex) {
            queues.build(saved.context).also { rebuilt = it.metadata }.items
        } ?: return null
        val metadata = if (plan.fromSavedQueue) queues.metadata(saved.context) else rebuilt ?: queues.metadata(saved.context)
        return Restorable(saved, plan, metadata)
    }

    /** The old session never replaces a newer play request, and always restores paused in the app. */
    private suspend fun restore(): SessionResult {
        if (!permitted()) return result(SessionError.ERROR_PERMISSION_DENIED)
        if (player.mediaItemCount > 0 || pendingPlay != null || pendingInstall != null) return result()
        val requested = generation
        val restored = loadRestorable() ?: return result()
        if (requested != generation || player.mediaItemCount != 0 || pendingPlay != null || pendingInstall != null) return result()
        if (!permitted()) return result(SessionError.ERROR_PERMISSION_DENIED)
        val (saved, plan, metadata) = restored
        publishError(null)
        player.pause()
        player.setMediaItems(plan.items, plan.index, saved.positionMs)
        player.playlistMetadata = metadata
        player.repeatMode = saved.repeatMode
        order(saved.shuffle, plan.order)
        updateAlbumInOrder()
        measureUpcoming()
        touched = true
        player.prepare()
        saveSoon()
        return result()
    }

    /** The framework installs an Auto selection/resume after the callback returns. Apply queue
     * metadata and exact shuffle order only to the corresponding newly populated timeline. */
    private fun installForSession(requested: Long, items: List<MediaItem>, start: Int, position: Long,
        metadata: MediaMetadata, shuffle: Boolean, restoredOrder: IntArray? = null, repeat: Int? = null): MediaSession.MediaItemsWithStartPosition {
        check(requested == generation && permitted() && start in items.indices) { "Superseded or unavailable playback" }
        crossfader.cancel()
        publishError(null)
        badItems = 0
        pendingInstall = PendingInstall(requested, items.map { it.mediaId }, metadata, shuffle, restoredOrder, repeat)
        // Media3 handles the actual setMediaItems followed by prepare/play.
        return MediaSession.MediaItemsWithStartPosition(items, start, position)
    }

    private fun applyPendingSessionInstall() {
        val pending = pendingInstall ?: return
        if (pending.generation != generation) { pendingInstall = null; return }
        if ((0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId } != pending.ids) return
        pendingInstall = null
        player.playlistMetadata = pending.metadata
        pending.repeat?.let { player.repeatMode = it }
        order(pending.shuffle, pending.order)
        touched = true
        updateAlbumInOrder()
        measureUpcoming()
        saveSoon()
    }

    private fun startSessionRequest(): Long {
        pendingInstall = null
        pendingPlay?.complete(Unit)
        pendingPlay = null
        return ++generation
    }

    private suspend fun autoSelection(requested: Long, play: CarIds.Play): MediaSession.MediaItemsWithStartPosition {
        awaitAudioPreferences()
        if (play.playlistPosition != null) {
            val ctx = play.context as? PlayContext.Playlist ?: error("Invalid playlist slot")
            val selection = queues.playlistSlot(ctx.id, play.playlistPosition, play.startSongId ?: error("Missing ID")) ?: error("Stale playlist slot")
            return installForSession(requested, selection.first.items, selection.second, 0L, selection.first.metadata, false)
        }
        val queue = queues.build(play.context)
        val start = when {
            play.startSongId != null -> queue.items.indexOfFirst { it.mediaId == play.startSongId.toString() }
            play.shuffle && queue.items.isNotEmpty() -> Random.nextInt(queue.items.size)
            else -> 0
        }
        return installForSession(requested, queue.items, start, 0L, queue.metadata, play.shuffle)
    }

    /** Temporary file granted by an explicit Open With: never stored or measured. */
    private fun currentExternalUri(): Uri? = player.currentMediaItem
        ?.takeIf { it.mediaId.startsWith(EXTERNAL_PREFIX) }?.localConfiguration?.uri

    private fun grantedExternal(): Boolean = currentExternalUri()?.let { ExternalAudioAccess.hasReadGrant(this, it) } == true

    private suspend fun playExternal(args: Bundle): SessionResult {
        val raw = args.getString("uri") ?: return result(SessionError.ERROR_BAD_VALUE)
        if (raw.length > 8192) return result(SessionError.ERROR_BAD_VALUE)
        val uri = Uri.parse(raw)
        if (!ExternalAudioAccess.hasReadGrant(this, uri)) return result(SessionError.ERROR_PERMISSION_DENIED)
        val requested = startSessionRequest()
        val mime = withContext(Dispatchers.IO) {
            ExternalAudioAccess.acceptedMime(runCatching { contentResolver.getType(uri) }.getOrNull(), args.getString("mime"))
        }
        if (mime == null || requested != generation || !ExternalAudioAccess.hasReadGrant(this, uri)) return result(SessionError.ERROR_BAD_VALUE)
        awaitAudioPreferences()
        if (requested != generation || !ExternalAudioAccess.hasReadGrant(this, uri)) return result(SessionError.ERROR_PERMISSION_DENIED)
        // Preserve the last indexed session, never write the temporary URI or its title to storage.
        saving?.cancel()
        if (touched) persistNow()
        touched = false
        lastWidget = null
        MusicWidget.clear(this)
        crossfader.cancel()
        player.pause()
        player.setMediaItem(MediaItem.Builder().setMediaId(EXTERNAL_PREFIX + java.util.UUID.randomUUID())
            .setUri(uri).setMimeType(mime).setMediaMetadata(MediaMetadata.Builder()
                .setTitle(args.getString("title")?.take(256)?.ifBlank { null } ?: getString(R.string.music_shared_audio))
                .setIsPlayable(true).setIsBrowsable(false).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).build()).build())
        player.playlistMetadata = MediaMetadata.EMPTY
        order(false)
        updateAlbumInOrder()
        measureUpcoming()
        publishError(null)
        badItems = 0
        player.prepare()
        player.play()
        return result()
    }

    private suspend fun voiceRequest(query: String, extras: Bundle?): SessionResult {
        if (!CarLibrary.validVoiceRequest(query, extras)) return result(SessionError.ERROR_BAD_VALUE)
        val requested = startSessionRequest()
        val play = car.search(query, extras)
        if (requested != generation) return result(SessionError.ERROR_INVALID_STATE)
        if (play != null) return playContext(play.context, play.startSongId, play.shuffle)
        if (query.isBlank() && !CarLibrary.hasVoiceExtras(extras)) {
            val restored = restore()
            if (player.mediaItemCount > 0 && requested == generation) togglePlayingIfPaused()
            return restored
        }
        publishError(R.string.music_car_no_match)
        return result(SessionError.ERROR_BAD_VALUE)
    }

    private fun togglePlayingIfPaused() {
        if (player.mediaItemCount > 0 && !shouldShowPause(player.playWhenReady, player.playbackState, true)) togglePlaying()
    }

    private suspend fun enqueue(kind: String?, id: Long, next: Boolean): SessionResult {
        val requested = generation
        return enqueueLock.withLock {
            pendingPlay?.await()
            if (requested != generation || pendingInstall != null || currentExternalUri() != null || !permitted()) return@withLock result(SessionError.ERROR_INVALID_STATE)
            val context = if (kind == EnqueueArgs.KIND_SONG) PlayContext.AllSongs else PlayContext.of(kind, id)
                ?: return@withLock result(SessionError.ERROR_BAD_VALUE)
            awaitAudioPreferences()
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
                updateAlbumInOrder()
                measureUpcoming()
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
        if (shouldShowPause(player.playWhenReady, player.playbackState, player.mediaItemCount > 0)) player.pause()
        else {
            badItems = 0
            publishError(null)
            Util.handlePlayButtonAction(player)
        }
    }


    private fun newPlayer(main: Boolean): ExoPlayer {
        // Normalization runs inside the audio sink, after its usual processors (see NormalizationProcessor).
        val normalizer = NormalizationProcessor(loudness, levels)
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context).setAudioProcessorChain(NormalizationProcessor.chain(normalizer)).build()
        }
        return ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(MUSIC, main)
            .setHandleAudioBecomingNoisy(main) // pause when headphones disconnect
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
    }


    /** Only this incoming player becomes authoritative; the outgoing overlap has no focus or session. */
    private fun handOver(incoming: ExoPlayer, outgoing: ExoPlayer) {
        timeListen(songChanged = true)
        listening?.cancel()
        listenClock = null
        positionSaving?.cancel()
        outgoing.removeListener(listener)
        outgoing.setAudioAttributes(MUSIC, false)
        outgoing.setHandleAudioBecomingNoisy(false)
        incoming.setAudioAttributes(MUSIC, true)
        incoming.setHandleAudioBecomingNoisy(true)
        incoming.pauseAtEndOfMediaItems = sleepTimer.endOfSong
        player = incoming
        incoming.addListener(listener)
        session?.player = incoming
        refreshButtons()
        bumpQueueRevision()
        announceAudioSession()
        updateAlbumInOrder()
        newListen()
        saveSoon()
        updateWidget(playing = true)
        measureUpcoming()
    }

    private fun updateAlbumInOrder(): Boolean {
        val before = loudness.albumInOrder
        val id = player.playlistMetadata.extras?.takeIf {
            !player.shuffleModeEnabled && it.getString(PlaybackExtras.CONTEXT_KIND) == PlayContext.KIND_ALBUM
        }?.getLong(PlaybackExtras.CONTEXT_ID)
        val tracks = if (id == null) emptyList() else (0 until player.mediaItemCount).mapNotNull { i ->
            val item = player.getMediaItemAt(i)
            val extras = item.mediaMetadata.extras
            if (extras?.getLong(PlaybackExtras.ALBUM_ID) != id) return@mapNotNull null
            AlbumTrack(item.mediaId, extras.getLong(PlaybackExtras.FILE_SIZE).takeIf { it > 0 }, item.mediaMetadata.durationMs)
        }.distinctBy { it.mediaId }
        loudness.setAlbumInOrder(id, tracks)
        return id != before
    }

    private fun measureUpcoming() = measurer.measure(player)


    private fun widgetSnapshot(playing: Boolean = shouldShowPause(player.playWhenReady, player.playbackState, player.mediaItemCount > 0)): WidgetState? {
        val item = player.currentMediaItem ?: return null
        val id = item.mediaId.toLongOrNull() ?: return null
        if (!permitted()) return null
        val meta = item.mediaMetadata
        return WidgetState(meta.title?.toString(), meta.artist?.toString(), meta.albumTitle?.toString(),
            meta.artworkUri?.takeIf { it.scheme == "file" }?.path, playing, id in likedIds, true,
            player.shuffleModeEnabled, player.repeatMode,
            player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS), player.hasNextMediaItem(),
            player.currentPosition, meta.durationMs ?: player.duration.coerceAtLeast(0L), SystemClock.elapsedRealtime(), item.mediaId)
    }

    /** Moves the widget's progress along while there's one to see. Its clock runs by itself. */
    private fun keepWidgetTime(playing: Boolean) {
        widgetTime?.cancel()
        widgetTime = if (!playing) null else scope.launch {
            while (true) {
                delay(WIDGET_STEP_MS)
                if (powerManager.isInteractive && MusicWidget.isPinned(this@PlaybackService)) updateWidget(moved = true)
            }
        }
    }

    private fun updateWidget(playing: Boolean = shouldShowPause(player.playWhenReady, player.playbackState, player.mediaItemCount > 0), moved: Boolean = false) {
        val next = widgetSnapshot(playing)
        if (!moved && next?.still() == lastWidget?.still()) return
        lastWidget = next
        if (next == null) MusicWidget.clear(this) else MusicWidget.updateAll(this, next)
    }

    private suspend fun toggleLike(): SessionResult {
        val id = player.currentMediaItem?.mediaId?.toLongOrNull() ?: return result(SessionError.ERROR_BAD_VALUE)
        if (queues.songs(listOf(id)).isEmpty() || player.currentMediaItem?.mediaId != id.toString() || !permitted())
            return result(SessionError.ERROR_BAD_VALUE)
        userData.setLiked(id, id !in likedIds)
        return result()
    }

    private fun refreshButtons() { session?.setMediaButtonPreferences(player.mediaButtons(this, likedIds)) }

    private fun publishExtras() {
        session?.setSessionExtras(SessionExtras.bundle(sleepTimer, player.audioSessionId).apply {
            putString(ERROR_EXTRA, error)
            putBoolean(NORMALIZATION_EXTRA, loudness.enabled)
            putInt(CROSSFADE_EXTRA, if (::crossfader.isInitialized) (crossfader.fadeMs / 1_000L).toInt() else 0)
            putLong(QUEUE_REVISION_EXTRA, queueRevision)
        })
    }

    private fun bumpQueueRevision() { queueRevision++; publishExtras() }

    private fun announceAudioSession() {
        val id = player.audioSessionId
        if (id == announcedSession || id == C.AUDIO_SESSION_ID_UNSET) return
        if (announcedSession != C.AUDIO_SESSION_ID_UNSET) Equalizer.announce(this, announcedSession, open = false)
        Equalizer.announce(this, id, open = true)
        announcedSession = id
        publishExtras()
    }

    private fun setSleepTimer(minutes: Int) {
        val requested = ++sleepGeneration
        sleeping?.cancel()
        sleeping = null
        player.pauseAtEndOfMediaItems = minutes == SleepArgs.END_OF_SONG
        sleepTimer = sleepTimer.next(minutes, System.currentTimeMillis())
        if (sleepTimer.endOfSong) crossfader.cancel()
        if (sleepTimer.endsAt > 0) {
            sleeping = scope.launch {
                while (true) {
                    val left = sleepTimer.endsAt - System.currentTimeMillis()
                    if (left <= 0) break
                    delay(left.coerceAtMost(30_000))
                }
                crossfader.cancel()
                val faded = player
                val volume = faded.volume
                sleepFading = true
                try {
                    if (faded.isPlaying) {
                        for (step in 1..FADE_STEPS) {
                            faded.volume = volume * (1f - step.toFloat() / FADE_STEPS)
                            delay(FADE_MS / FADE_STEPS)
                        }
                    }
                    faded.pause()
                } finally {
                    // Also on a canceled/replaced timer. The player cannot stay near silent.
                    if (!destroying) faded.volume = volume
                    sleepFading = false
                }
                if (sleepGeneration == requested) {
                    sleeping = null
                    sleepTimer = SleepTimer.OFF
                    publishExtras()
                }
            }
        }
        publishExtras()
    }

    /**
     * Listen time is elapsed real playing time, not a seek position. Save counted rows from
     * application scope so a service shutdown cannot drop the final history write.
     */
    private fun whileListening(playing: Boolean) {
        listening?.cancel()
        timeListen()
        listenClock = if (playing) SystemClock.elapsedRealtime() else null
        if (!playing) saveListen()
        listening = if (!playing) null else scope.launch {
            var ticks = 0
            while (true) {
                delay(2_000)
                timeListen()
                if (++ticks % 5 == 0) saveListen()
            }
        }
    }

    private fun timeListen(songChanged: Boolean = false) {
        val since = listenClock ?: return
        val now = SystemClock.elapsedRealtime()
        listenClock = now
        val elapsed = now - since
        if (!songChanged) {
            val currentId = player.currentMediaItem?.mediaId?.toLongOrNull()
            if (listen.songId == null && currentId != null) newListen()
            else if (listen.songId != currentId) {
                creditListen(elapsed, listenDuration)
                newListen()
                return
            }
            val d = currentDurationMs()
            if (d > 0) listenDuration = d
        }
        creditListen(elapsed, listenDuration)
    }

    private fun creditListen(elapsedMs: Long, durationMs: Long) {
        val id = listen.songId ?: return
        if (listen.add(elapsedMs, durationMs)) {
            val playedMs = listen.playedMs
            listenRow = appScope.async(Dispatchers.IO) {
                try { userData.recordPlay(id, playedMs) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { Log.w("MusicPlayback", "Couldn't record listen"); null }
            }
        }
    }

    private fun currentDurationMs(): Long {
        val d = player.duration
        return d.takeIf { it > 0 && it != C.TIME_UNSET }
            ?: player.currentMediaItem?.mediaMetadata?.durationMs?.takeIf { it > 0 } ?: 0L
    }

    private fun saveListen() {
        val row = listenRow ?: return
        val playedMs = listen.playedMs
        appScope.launch(Dispatchers.IO) {
            try { row.await()?.let { userData.extendPlay(it, playedMs) } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { Log.w("MusicPlayback", "Couldn't extend listen") }
        }
    }

    private fun newListen() {
        saveListen()
        listenRow = null
        listen.begin(player.currentMediaItem?.mediaId?.toLongOrNull())
        listenDuration = currentDurationMs()
    }

    private val listener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) = announceAudioSession()

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && sleepTimer.endOfSong) setSleepTimer(SleepArgs.OFF)
        }

        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            bumpQueueRevision()
            timeListen(songChanged = true)
            newListen()
            measureUpcoming()
        }

        override fun onPlaylistMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
            if (updateAlbumInOrder()) measureUpcoming()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                applyPendingSessionInstall()
                bumpQueueRevision()
                updateAlbumInOrder()
                measureUpcoming()
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled && !applyingOrder) player.reshuffle()
            bumpQueueRevision()
            if (updateAlbumInOrder()) measureUpcoming()
            saveSoon()
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED)) saveSoon()
            if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) { updateWidget(); refreshButtons() }
            if (events.contains(Player.EVENT_POSITION_DISCONTINUITY)) updateWidget(moved = true)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            whileListening(isPlaying)
            keepWidgetTime(isPlaying)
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
            crossfader.cancel()
            if (!permitted() && !grantedExternal()) {
                if (currentExternalUri() != null) {
                    player.pause(); player.stop(); player.clearMediaItems()
                    publishError(R.string.music_shared_audio_unavailable)
                } else permissionLost()
                return
            }
            if (currentExternalUri() != null) {
                player.pause()
                publishError(R.string.music_shared_audio_unavailable)
                return
            }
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

    private inner class Callback : MediaLibrarySession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            connectionResult(this@PlaybackService, session, controller)

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand, args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (!controller.isOwnApp(this@PlaybackService) &&
                !(customCommand.customAction in presentationCommands && controller.mayUsePresentation(this@PlaybackService, session)))
                return Futures.immediateFuture(result(SessionError.ERROR_PERMISSION_DENIED))
            if (customCommand.customAction == Commands.PERMISSION_LOST) {
                if (!permitted() && !grantedExternal()) permissionLost()
                return Futures.immediateFuture(result())
            }
            val externalCommand = customCommand.customAction == Commands.PLAY_EXTERNAL ||
                (grantedExternal() && customCommand.customAction in listOf(Commands.TOGGLE_PLAY_PAUSE, Commands.CYCLE_REPEAT, Commands.SET_SLEEP_TIMER))
            if (!permitted() && !externalCommand) {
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
                        Commands.PLAY_FROM_SEARCH -> voiceRequest(args.getString("query").orEmpty(), args)
                        Commands.PLAY_EXTERNAL -> playExternal(args)
                        Commands.PLAY_PLAYLIST_SLOT -> playPlaylistSlot(args.getLong("playlistId", -1), args.getInt("position", -1), args.getLong("songId", -1))
                        Commands.SET_SLEEP_TIMER -> {
                            val minutes = SleepArgs.minutes(args)
                            if (!SleepArgs.isValid(minutes)) {
                                result(SessionError.ERROR_BAD_VALUE)
                            } else if (minutes != SleepArgs.OFF && player.mediaItemCount == 0) {
                                result(SessionError.ERROR_INVALID_STATE)
                            } else { setSleepTimer(minutes); result() }
                        }
                        Commands.ENQUEUE -> enqueue(EnqueueArgs.kind(args), EnqueueArgs.id(args), EnqueueArgs.next(args))
                        Commands.MOVE_IN_QUEUE -> {
                            val from = args.getInt(QueueArgs.FROM,-1)
                            val to = args.getInt(QueueArgs.TO,-1)
                            val display = player.playOrder()
                            val source = display.getOrNull(from)
                            val target = display.getOrNull(to)
                            val revision = args.getLong("queueRevision", -1L)
                            val expected = args.getLong("songId", -1L).toString()
                            val expectedTarget = args.getLong("targetSongId", -1L)
                            if (revision != queueRevision || source == null || target == null ||
                                !isUpcomingIndex(display, player.currentMediaItemIndex, source) ||
                                !isUpcomingIndex(display, player.currentMediaItemIndex, target) ||
                                player.getMediaItemAt(source).mediaId != expected ||
                                (expectedTarget >= 0 && player.getMediaItemAt(target).mediaId != expectedTarget.toString())) {
                                result(SessionError.ERROR_BAD_VALUE)
                            } else {
                                queueRevision++ // invalidate concurrent stale commands before mutation/event dispatch
                                val moved = player.moveInPlayOrder(from, to)
                                publishExtras()
                                result(if (moved) SessionResult.RESULT_SUCCESS else SessionError.ERROR_BAD_VALUE)
                            }
                        }
                        Commands.REMOVE_QUEUE_INDEX -> {
                            val index = args.getInt("index", -1)
                            val expected = args.getLong("songId", -1L).toString()
                            val display = player.playOrder()
                            if (args.getLong("queueRevision",-1L) != queueRevision || index !in 0 until player.mediaItemCount ||
                                !isUpcomingIndex(display, player.currentMediaItemIndex, index) ||
                                player.getMediaItemAt(index).mediaId != expected) result(SessionError.ERROR_BAD_VALUE)
                            else {
                                queueRevision++
                                player.removeMediaItem(index)
                                publishExtras()
                                saveSoon()
                                result()
                            }
                        }
                        Commands.CLEAR_UP_NEXT -> { player.clearUpNext(); result() }
                        Commands.REMOVE_SONG -> {
                            val id = args.getLong("songId", -1L)
                            if (id < 0L) result(SessionError.ERROR_BAD_VALUE)
                            else {
                                // The UI only calls this after MediaStore consent; no file is deleted here.
                                generation++
                                pendingInstall = null
                                pendingPlay?.complete(Unit)
                                pendingPlay = null
                                crossfader.cancel()
                                matchingQueueIndices((0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }, id)
                                    .forEach(player::removeMediaItem)
                                if (player.mediaItemCount == 0) { player.pause(); player.stop() }
                                saveSoon()
                                result()
                            }
                        }
                        Commands.TOGGLE_PLAY_PAUSE -> { togglePlaying(); result() }
                        Commands.TOGGLE_LIKE -> toggleLike()
                        Commands.SKIP_NEXT -> { if (player.hasNextMediaItem()) player.seekToNext(); result() }
                        Commands.SKIP_PREVIOUS -> { if (player.mediaItemCount > 0) player.seekToPrevious(); result() }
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
                            if (args.getLong("queueRevision", -1L) != queueRevision || target !in 0 until player.mediaItemCount ||
                                player.getMediaItemAt(target).mediaId != args.getLong("songId", -1L).toString()) result(SessionError.ERROR_BAD_VALUE)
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
        /** Only a verified car can choose indexed content through the Media3 library protocol. */
        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
            startIndex: Int, startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            if (!controller.isVerifiedCar(this@PlaybackService) || !permitted()) throw SecurityException("Not authorized to choose library items")
            val request = mediaItems.singleOrNull() ?: error("One item at a time")
            if (request.localConfiguration != null || request.requestMetadata.mediaUri != null) error("Indexed ID or search only")
            val query = request.requestMetadata.searchQuery.orEmpty()
            val extras = request.requestMetadata.extras
            if (!CarLibrary.validVoiceRequest(query, extras)) error("Invalid search")
            val requested = startSessionRequest()
            val play = when {
                request.mediaId.isNotEmpty() -> CarIds.play(request.mediaId)
                    ?: error("Unknown library item")
                query.isBlank() && !CarLibrary.hasVoiceExtras(extras) -> null
                else -> car.search(query, extras) ?: error("No matching library item")
            }
            if (play != null) return@future autoSelection(requested, play)
            val (saved, plan, metadata) = loadRestorable() ?: error("Nothing to resume")
            installForSession(requested, plan.items, plan.index, saved.positionMs, metadata, saved.shuffle, plan.order, saved.repeatMode)
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = scope.future {
            if (!controller.isVerifiedCar(this@PlaybackService) || !permitted()) throw SecurityException("Not authorized to add library items")
            if (mediaItems.size !in 1..CarLibrary.MAX_PAGE_SIZE || player.mediaItemCount == 0 || currentExternalUri() != null) error("Invalid addition")
            val requested = generation
            val ids = mediaItems.map { item ->
                if (item.localConfiguration != null || item.requestMetadata.mediaUri != null) error("Indexed IDs only")
                val slot = CarIds.slot(item.mediaId)
                if (slot != null) {
                    queues.playlistSlot(slot.playlistId, slot.position, slot.songId) ?: error("Stale slot")
                    slot.songId
                } else CarIds.song(item.mediaId)?.first ?: error("Unknown library item")
            }
            val resolved = queues.songs(ids)
            if (requested != generation || !permitted() || resolved.size != ids.size) error("Unavailable library items")
            resolved.toMutableList()
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            if (!controller.mayResume(this@PlaybackService) || !permitted()) throw SecurityException("Not authorized to resume")
            val requested = if (isForPlayback) startSessionRequest() else generation
            val (saved, plan, metadata) = loadRestorable() ?: error("Nothing to resume")
            if (!permitted() || requested != generation) error("Unavailable playback")
            if (!isForPlayback) MediaSession.MediaItemsWithStartPosition(plan.items, plan.index, saved.positionMs)
            else installForSession(requested, plan.items, plan.index, saved.positionMs, metadata, saved.shuffle, plan.order, saved.repeatMode)
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val recent = params?.isRecent == true
            if (!permitted() || !(if (recent) browser.mayResume(this@PlaybackService) else browser.mayBrowse(this@PlaybackService))) {
                return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
            }
            val root = MediaItem.Builder().setMediaId(if (recent) RECENT_ROOT else CarIds.ROOT)
                .setMediaMetadata(MediaMetadata.Builder().setIsBrowsable(true).setIsPlayable(false).build()).build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            if (!permitted() || !(if (parentId == RECENT_ROOT) browser.mayResume(this@PlaybackService) else browser.mayBrowse(this@PlaybackService))) {
                return@future LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)
            }
            if (parentId.length > 128 || page < 0 || pageSize < 1) return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            val items = if (parentId == RECENT_ROOT) {
                if (page != 0) emptyList()
                else {
                    val current = player.currentMediaItem?.takeIf { it.mediaId.toLongOrNull() != null }
                    val item = current ?: loadRestorable()?.let { it.plan.items[it.plan.index] }
                    item?.let { listOf(car.forCar(it)) }.orEmpty()
                }
            } else car.children(parentId, page, pageSize)
            if (!permitted()) return@future LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)
            LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
            if (!permitted() || !browser.mayBrowse(this@PlaybackService)) return@future LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)
            if (mediaId.length > 128) return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            val item = car.item(mediaId)
            if (!permitted()) return@future LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)
            item?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

    }

    internal companion object {
        internal const val EXTERNAL_PREFIX = "external:"
        private const val RECENT_ROOT = "recent"
        const val ERROR_EXTRA = "musicPlaybackError"
        const val NORMALIZATION_EXTRA = "musicNormalizationEnabled"
        const val CROSSFADE_EXTRA = "musicCrossfadeSeconds"
        const val QUEUE_REVISION_EXTRA = "musicQueueRevision"
        private const val FADE_MS = 4_000L
        private const val WIDGET_STEP_MS = 8_000L
        private const val FADE_STEPS = 30
        private val MUSIC = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
        private const val MAX_BAD_ITEMS = 4
    }
}
