package com.gregmking.modemade.music.ui

import com.gregmking.modemade.music.playback.PlayContext
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.ui.parity.*
import java.util.Locale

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

/** Queue rows are keyed by canonical index and track ID; move commands use full displayed order indices. */
internal data class QueuePosition(val displayIndex: Int, val canonicalIndex: Int)
internal fun upcomingQueuePositions(order: List<Int>, currentIndex: Int, queueSize: Int): List<QueuePosition> {
    val currentDisplay = order.indexOf(currentIndex)
    if (currentDisplay < 0) return emptyList()
    return order.mapIndexedNotNull { display, canonical ->
        if (display > currentDisplay && canonical in 0 until queueSize) QueuePosition(display, canonical) else null
    }
}

/** A sheet in the skin's own style, with its messages on top. */
@Composable
internal fun MusicModalPanel(title: String, onDismiss: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    PlatformMusicPanel(title, onDismiss) {
        AppMessageBar(stringResource(R.string.ui_music_close))
        body()
    }
}

/** The page the queue was started from, if it's still in the library. */
internal fun contextRoute(context: PlayContext?, library: MusicLibraryUiState): Pair<MusicRoute,Long>? = when (context) {
    is PlayContext.Album -> (MusicRoute.Album to context.id).takeIf { library.albums.any { it.id == context.id } }
    is PlayContext.Artist -> (MusicRoute.Artist to context.id).takeIf { library.artists.any { it.id == context.id } }
    is PlayContext.LikedByArtist -> (MusicRoute.ArtistLiked to context.artistId).takeIf { library.artists.any { it.id == context.artistId } }
    is PlayContext.Playlist -> MusicRoute.Playlist to context.id
    is PlayContext.Genre -> MusicRoute.Genre to context.id
    else -> null
}
