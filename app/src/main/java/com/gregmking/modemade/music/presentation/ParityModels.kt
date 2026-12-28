package com.gregmking.modemade.music.presentation

import com.gregmking.modemade.music.library.ListeningSummary
import com.gregmking.modemade.music.library.SmartList
import com.gregmking.modemade.music.library.StatsPeriod
import com.gregmking.modemade.music.library.db.LibraryStats
import com.gregmking.modemade.music.library.db.PlaylistTrack
import com.gregmking.modemade.music.settings.ThemeMode

data class MusicPlaylistSummaryUi(
    val id: Long, val name: String, val trackCount: Int, val artworkPath: String?,
    val smart: SmartList? = null,
)

/** Stored positions, not displayed indexes; duplicate songs retain separate editable slots. */
data class MusicPlaylistEntryUi(val position: Int, val track: MusicTrackUi)

data class MusicPlaylistDetailUiState(
    val id: Long,
    val name: String,
    val loading: Boolean = true,
    val entries: List<MusicPlaylistEntryUi> = emptyList(),
    val editable: Boolean = false,
    val editing: Boolean = false,
)

data class MusicGenreUi(val id: Long, val name: String, val trackCount: Int, val artworkPath: String?)
data class MusicGenreDetailUiState(val id: Long, val name: String, val tracks: List<MusicTrackUi>)
data class MusicFolderEntryUi(val path: String, val name: String, val trackCount: Int, val artworkPath: String?)
data class MusicFolderDetailUiState(
    val path: String, val name: String, val folders: List<MusicFolderEntryUi>, val tracks: List<MusicTrackUi>,
)
data class MusicCollectionsUiState(
    val loading: Boolean = true,
    val playlists: List<MusicPlaylistSummaryUi> = emptyList(),
    val genres: List<MusicGenreUi> = emptyList(),
    val rootFolder: String = "",
)

data class MusicSearchUiState(
    val query: String = "",
    val loading: Boolean = false,
    val artists: List<MusicArtistUi> = emptyList(),
    val albums: List<MusicAlbumUi> = emptyList(),
    val tracks: List<MusicTrackUi> = emptyList(),
    val genres: List<MusicGenreUi> = emptyList(),
    val playlists: List<MusicPlaylistSummaryUi> = emptyList(),
) {
    val isEmpty get() = artists.isEmpty() && albums.isEmpty() && tracks.isEmpty() && genres.isEmpty() && playlists.isEmpty()
}

data class MusicStatisticsUiState(
    val period: StatsPeriod = StatsPeriod.Week,
    val summary: ListeningSummary? = null,
    val years: List<Int> = emptyList(),
    val recapYear: Int? = null,
    val recap: ListeningSummary? = null,
    val todayMinutes: Long? = null,
    val weeklyMinutes: Long? = null,
    val recapReadyYear: Int? = null,
)

data class MusicSettingsUiState(
    val themeMode: ThemeMode = ThemeMode.System,
    val lyricsOnline: Boolean = false,
    val normalizeVolume: Boolean = false,
    val crossfadeSeconds: Int = 0,
    val lastSyncedAt: Long? = null,
    val libraryStats: LibraryStats? = null,
)

data class MusicTrackMetadata(
    val track: MusicTrackUi,
    val fileName: String,
    val relativePath: String,
    val mime: String?,
    val sizeBytes: Long,
    val modifiedSeconds: Long,
    val year: Int?,
    val genre: String?,
    val sampleRateHz: Int? = null,
    val bitsPerSample: Int? = null,
    val bitrate: Int? = null,
)

/** An unavailable track is not rendered, but its reserved slot remains untouched. */
internal fun playlistEntries(slots: List<PlaylistTrack>, tracks: Map<Long, MusicTrackUi>): List<MusicPlaylistEntryUi> =
    slots.mapNotNull { slot -> tracks[slot.song.id]?.let { MusicPlaylistEntryUi(slot.position, it) } }
