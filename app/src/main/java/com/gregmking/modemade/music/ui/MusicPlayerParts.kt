package com.gregmking.modemade.music.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.playback.PlaybackTrack
import com.gregmking.modemade.music.playback.RepeatMode
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicTrackUi
import com.gregmking.modemade.music.ui.parity.LocalMusicParity
import com.gregmking.modemade.music.ui.parity.MusicLyricsStage
import com.gregmking.modemade.music.ui.parity.MusicOutput
import com.gregmking.modemade.music.ui.parity.rememberMusicOutput
import kotlin.math.roundToLong

/** The levels recorded for a song by its media ID. Null in previews, where the bar stays even. */
internal val LocalSongLevels = compositionLocalOf<((Long) -> RecordedLevels)?> { null }

/** The levels of what's playing, ready to draw. */
@Composable
internal fun rememberSongLevels(playback: PlaybackState, position: () -> Long): SoundLevels? {
    val levels = LocalSongLevels.current
    val id = playback.current?.takeIf { !it.isExternal }?.id
    val recorded = remember(levels, id) { if (id == null) null else levels?.invoke(id) }
    return rememberSoundLevels(recorded, position, playback.durationMs, playback.playing)
}

/** What there is to say about a song besides its name. Anything the file doesn't tell is null. */
internal data class SongFacts(val number: Int?, val count: Int?, val length: String?, val format: String?, val quality: String?, val year: String?)

/** A cover on its own, so the last song's can leave while the next arrives. [order] is its place in the play order. */
internal data class SongCover(val id: Long, val order: Int, val path: String?, val title: String)

@Composable
internal fun MusicCover(cover: SongCover, modifier: Modifier = Modifier) = MusicArtwork(cover.path, modifier, title = cover.title)

/**
 * Everything a player page draws, worked out once and the same for every skin. A skin only decides where
 * each piece goes and how big it is.
 */
@Stable
internal class MusicPlayerParts(
    val track: PlaybackTrack,
    val known: MusicTrackUi?,
    val playback: PlaybackState,
    val actions: MusicActions,
    val nav: MusicNavigation,
    val facts: SongFacts,
    val liked: Boolean,
    private val position: () -> Long,
    private val levels: SoundLevels?,
    private val previewed: State<Float?>,
    private val onPreview: (Float?) -> Unit,
    private val output: MusicOutput?,
    private val elapsedText: State<String>,
    private val remainingText: State<String?>,
    val hasLyrics: Boolean,
    val canOpenMore: Boolean,
) {
    val duration get() = playback.durationMs
    val artworkPath = known?.largeArtworkPath ?: known?.artworkPath ?: localArtworkPath(track.artworkUri)
    /** A finger is on the progress bar. */
    val scrubbing get() = previewed.value != null
    /** The time played, or the time under the finger. */
    val elapsed get() = elapsedText.value
    /** Null when the length isn't known. */
    val remaining get() = remainingText.value

    val cover = SongCover(track.id, playback.playOrder.indexOf(playback.currentIndex), artworkPath, track.album ?: track.title)

    @Composable
    fun Close(modifier: Modifier = Modifier) {
        val action = if (nav.lyricsOpen) PlayerAction(stringResource(R.string.ui_music_close_lyrics), UiSymbol.Down, { nav.lyricsOpen = false })
            else PlayerAction(stringResource(R.string.ui_music_close_player), UiSymbol.Down, nav::closePlayer)
        AppIconGroup(listOf(action), modifier)
    }

    /** Queue and more. A running sleep timer shows here too, so it's never a surprise. */
    @Composable
    fun topActions(): List<PlayerAction> = buildList {
        if (playback.sleepTimer.on || (track.isExternal && LocalMusicParity.current != null))
            add(PlayerAction(stringResource(if (playback.sleepTimer.on) R.string.ui_parity_timer_active else R.string.ui_parity_sleep_timer),
                UiSymbol.Timer, { nav.timerOpen = true }, checked = playback.sleepTimer.on.takeIf { it }))
        if (!track.isExternal) add(PlayerAction(stringResource(R.string.ui_music_queue), UiSymbol.Queue, { nav.queueOpen = true },
            enabled = playback.queue.isNotEmpty()))
        if (canOpenMore) add(PlayerAction(stringResource(R.string.ui_parity_more_options), UiSymbol.More, { nav.playerMore = true }))
    }

    /** Only what needs saying; nothing at all while everything works. */
    @Composable
    fun Problems(modifier: Modifier = Modifier) {
        if (playback.connected && playback.error == null) return
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText(playback.error ?: stringResource(R.string.ui_music_playback_unavailable), Modifier.weight(1f), TextRole.Supporting, TextTone.Error, maxLines = 2)
            if (!playback.connected) AppButton(stringResource(R.string.ui_music_retry), actions::connectPlayback, kind = ButtonKind.Text)
        }
    }

    /** The artist, or that it is loading; the line is the same height either way. */
    @Composable
    fun artistLine() = if (playback.buffering) stringResource(R.string.ui_music_buffering) else track.artist

    @Composable
    fun artistLink(modifier: Modifier = Modifier): Modifier = if (known == null || LocalMusicParity.current == null) modifier
        else modifier.clip(Modemade.tokens.shapes.control).clickable(role = Role.Button, onClickLabel = stringResource(R.string.ui_parity_go_artist)) {
            nav.closePlayer(); nav.open(MusicRoute.Artist, known.artistId)
        }

    @Composable
    fun Like(modifier: Modifier = Modifier) {
        if (known != null) AppLikeButton(liked, stringResource(if (liked) R.string.ui_music_unlike else R.string.ui_music_like),
            { actions.setLiked(track.id, !liked) }, modifier)
    }

    @Composable
    fun Seek(modifier: Modifier = Modifier) = AppSeekBar(
        position = { mediaFraction(position(), duration) }, label = stringResource(R.string.ui_music_seek),
        onCommit = { if (duration > 0L) actions.seekTo((it * duration).roundToLong().coerceIn(0L, duration)) },
        modifier = modifier, enabled = playback.connected && duration > 0L,
        positionLabel = { mediaTime((it * duration).roundToLong()) }, playing = playback.playing,
        interactionKey = playback.interactionKey(), onPreviewChange = onPreview, levels = levels, durationMs = duration,
    )

    val toggleLabel @Composable get() = stringResource(if (playback.showPause) R.string.ui_music_pause else R.string.ui_music_play)

    @Composable
    fun Transport(modifier: Modifier = Modifier) = AppTransport(playing = playback.showPause, toggleLabel = toggleLabel,
        onToggle = actions::togglePlaying, modifier = modifier, enabled = playback.connected,
        before = if (!track.isExternal) LabeledAction(stringResource(R.string.ui_music_previous), actions::previous, playback.canPrevious) else null,
        after = if (!track.isExternal) LabeledAction(stringResource(R.string.ui_music_next), actions::next, playback.canNext) else null)

    @Composable
    fun shuffle(): PlayerAction? = if (track.isExternal) null else PlayerAction(
        stringResource(if (playback.shuffle) R.string.ui_music_shuffle_on else R.string.ui_music_shuffle_off), UiSymbol.Shuffle, actions::toggleShuffle,
        checked = playback.shuffle, value = stringResource(if (playback.shuffle) R.string.ui_music_on else R.string.ui_music_off),
        enabled = playback.connected, name = stringResource(R.string.ui_music_shuffle))

    @Composable
    fun repeat(): PlayerAction? = if (track.isExternal) null else PlayerAction(
        stringResource(when (playback.repeat) {
            RepeatMode.Off -> R.string.ui_music_repeat_off
            RepeatMode.All -> R.string.ui_music_repeat_all
            RepeatMode.One -> R.string.ui_music_repeat_one
        }), if (playback.repeat == RepeatMode.One) UiSymbol.RepeatOne else UiSymbol.Repeat, actions::cycleRepeat,
        checked = playback.repeat != RepeatMode.Off, value = stringResource(when (playback.repeat) {
            RepeatMode.Off -> R.string.ui_music_off
            RepeatMode.All -> R.string.ui_music_repeat_value_all
            RepeatMode.One -> R.string.ui_music_repeat_value_one
        }), enabled = playback.connected, name = stringResource(R.string.ui_music_repeat))

    @Composable
    fun lyrics(): PlayerAction? = if (!hasLyrics) null else
        PlayerAction(stringResource(R.string.ui_parity_lyrics), UiSymbol.Lyrics, { nav.lyricsOpen = !nav.lyricsOpen })

    @Composable
    fun output(): PlayerAction? = output?.let {
        PlayerAction(stringResource(R.string.ui_music_output_on, it.name), UiSymbol.Output, it.open, name = stringResource(R.string.ui_music_output))
    }

    @Composable
    fun Lyrics(modifier: Modifier = Modifier) = MusicLyricsStage(playback, position, actions, modifier)
}

/** Slides from one song's cover to the next, the way the skip went. */
@Composable
internal fun MusicSkipSlide(cover: SongCover, spec: FiniteAnimationSpec<IntOffset>, modifier: Modifier = Modifier,
    content: @Composable (SongCover) -> Unit) = AnimatedContent(cover, modifier, transitionSpec = {
        val ahead = targetState.order >= initialState.order
        slideInHorizontally(spec) { if (ahead) it else -it } togetherWith slideOutHorizontally(spec) { if (ahead) -it else it }
    }, contentKey = { it.id }, label = "skip") { content(it) }

/** The player. A phone gets the skin's own page; a wide or short window, or large text, gets one that fits. */
@Composable
internal fun MusicPlayerPage(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation, position: () -> Long) {
    val track = playback.current ?: return
    val parity = LocalMusicParity.current
    val known = remember(track.id, track.isExternal, library.tracks) { if (track.isExternal) null else library.tracks.firstOrNull { it.id == track.id } }
    val occurrence = playback.interactionKey()
    val preview = remember(occurrence) { mutableStateOf<Float?>(null) }
    val duration = playback.durationMs
    val latestPosition by rememberUpdatedState(position)
    fun shown(): Long = preview.value?.takeIf { duration > 0L }?.let { (it * duration).roundToLong().coerceIn(0L, duration) } ?: latestPosition().coerceAtLeast(0L)
    val elapsed = remember(occurrence, duration) { derivedStateOf { mediaTime(shown()) } }
    val remaining = remember(occurrence, duration) { derivedStateOf {
        if (duration <= 0L) null else "\u2212" + mediaTime(duration / 1000L * 1000L - (shown() / 1000L * 1000L).coerceAtMost(duration / 1000L * 1000L))
    } }
    val unavailable = LocalResources.current.getString(R.string.ui_parity_output_unavailable)
    val output = rememberMusicOutput { parity?.onMessage?.invoke(unavailable) }
    val parts = MusicPlayerParts(track, known, playback, actions, nav, rememberSongFacts(track, known, library), track.id in library.likedIds, position,
        rememberSongLevels(playback, position), preview, { preview.value = it }, output, elapsed, remaining,
        hasLyrics = parity != null, canOpenMore = parity != null && known != null)
    val lyrics = nav.lyricsOpen && parts.hasLyrics
    PlatformMusicBackdrop(parts, lyrics) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val wide = maxWidth >= 600.dp && maxWidth > maxHeight
            val large = LocalDensity.current.fontScale >= 1.3f
            val roomy = !wide && !large && maxWidth in 340.dp..600.dp && maxHeight >= 700.dp
            AnimatedContent(lyrics, transitionSpec = { playerFade() }, label = "lyrics") { showLyrics ->
                when {
                    roomy && showLyrics -> PlatformMusicLyrics(parts)
                    roomy -> PlatformMusicPlayer(parts)
                    wide -> MusicWidePlayer(parts, showLyrics)
                    else -> MusicScrollingPlayer(parts, showLyrics)
                }
            }
        }
    }
}

private fun playerFade() = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160, 60)) togetherWith
    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(90))

@Composable
private fun rememberSongFacts(track: PlaybackTrack, known: MusicTrackUi?, library: MusicLibraryUiState): SongFacts {
    val parity = LocalMusicParity.current
    val metadata by produceState<com.gregmking.modemade.music.presentation.MusicTrackMetadata?>(null, known?.id, parity?.actions) {
        value = null
        value = known?.let { parity?.actions?.metadata(it.id) }
    }
    val album = remember(library.albums, known?.albumId) { library.albums.firstOrNull { it.id == known?.albumId } }
    val info = metadata?.takeIf { it.track.id == known?.id }
    return SongFacts(known?.trackNo, album?.trackCount?.takeIf { count -> (known?.trackNo ?: 0) <= count },
        track.durationMs.takeIf { it > 0L }?.let(::mediaTime), info?.let { audioFormatName(it.mime, it.fileName) },
        info?.let { audioQuality(it.bitsPerSample, it.sampleRateHz, it.bitrate) }, (info?.year ?: album?.year)?.takeIf { it > 0 }?.toString())
}

/** What people call the format, from the file's type, or its ending when the type is no help. */
internal fun audioFormatName(mime: String?, fileName: String): String? = when (mime?.lowercase()?.substringAfter('/')) {
    "flac", "x-flac" -> "FLAC"
    "mpeg", "mp3", "mpeg3" -> "MP3"
    "mp4", "mp4a-latm", "aac", "aac-adts", "x-m4a", "m4a" -> "AAC"
    "alac" -> "ALAC"
    "opus" -> "Opus"
    "ogg", "vorbis" -> if (fileName.endsWith(".opus", true)) "Opus" else "Ogg"
    "wav", "x-wav", "raw" -> "WAV"
    else -> fileName.substringAfterLast('.', "").takeIf { it.length in 2..4 }?.uppercase()
}

/** Depth and rate for a file that has a depth, such as 24/96; otherwise its bitrate. */
internal fun audioQuality(bits: Int?, rateHz: Int?, bitrate: Int?): String? {
    val rate = rateHz?.takeIf { it > 0 }?.let { hz -> if (hz % 1000 == 0) "${hz / 1000}" else String.format(java.util.Locale.ROOT, "%.1f", hz / 1000f) }
    return when {
        bits != null && bits > 0 && rate != null -> "$bits/$rate"
        bitrate != null && bitrate > 0 -> "${bitrate / 1000} kbps"
        rate != null -> "$rate kHz"
        else -> null
    }
}

@Composable
private fun PlayerTop(parts: MusicPlayerParts) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    parts.Close()
    val top = parts.topActions()
    if (top.isNotEmpty()) AppIconGroup(top)
}

/** Every control in reading order, with room to grow. */
@Composable
private fun PlayerControls(parts: MusicPlayerParts) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    parts.Problems()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            AppStyledText(parts.track.title, Modemade.tokens.typography.hero, Modifier.semantics { heading() }, maxLines = 4)
            AppText(parts.artistLine(), parts.artistLink(Modifier.heightIn(min = 48.dp)).wrapContentHeight(), TextRole.Title, TextTone.Secondary, maxLines = 2)
        }
        parts.Like()
    }
    parts.Seek()
    PlaybackTimeRow(
        elapsed = { AppText(parts.elapsed, role = TextRole.Numeric) },
        remaining = { AppText(parts.remaining ?: stringResource(R.string.ui_music_unknown_duration), role = TextRole.Numeric, tone = TextTone.Secondary) })
    parts.Transport()
    AppPlayerActions(listOfNotNull(parts.shuffle(), parts.repeat(), parts.lyrics(), parts.output()))
}

@Composable
private fun MusicWidePlayer(parts: MusicPlayerParts, lyrics: Boolean) = Row(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp),
    horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
        if (lyrics) parts.Lyrics(Modifier.fillMaxSize())
        else MusicCover(parts.cover, Modifier.size(minOf(maxWidth, maxHeight, 480.dp)).clip(Modemade.tokens.shapes.artwork))
    }
    Column(Modifier.weight(1f).fillMaxHeight()) {
        PlayerTop(parts)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(Modifier.verticalScroll(rememberScrollState())) { PlayerControls(parts) }
        }
    }
}

@Composable
private fun MusicScrollingPlayer(parts: MusicPlayerParts, lyrics: Boolean) = Column(
    Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState()).safeDrawingPadding().padding(horizontal = Modemade.tokens.spacing.page.coerceAtLeast(16.dp), vertical = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
    PlayerTop(parts)
    if (lyrics) parts.Lyrics(Modifier.fillMaxWidth().height(LYRICS_IN_SCROLL))
    else MusicCover(parts.cover, Modifier.widthIn(max = 260.dp).fillMaxWidth().aspectRatio(1f).clip(Modemade.tokens.shapes.artwork))
    PlayerControls(parts)
    Spacer(Modifier.height(8.dp))
}

private val LYRICS_IN_SCROLL: Dp = 320.dp
