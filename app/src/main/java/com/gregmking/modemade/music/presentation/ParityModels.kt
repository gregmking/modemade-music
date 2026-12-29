package com.gregmking.modemade.music.presentation

import com.gregmking.modemade.music.library.ListeningSummary
import com.gregmking.modemade.music.library.StatsPeriod
import com.gregmking.modemade.music.library.db.LibraryStats
import com.gregmking.modemade.music.library.db.PlaylistTrack
import com.gregmking.modemade.music.library.db.SongEntity
import com.gregmking.modemade.music.settings.ThemeMode

/** Stored positions, not displayed indexes; duplicate songs retain separate editable slots. */
data class MusicPlaylistEntryUi(val position: Int, val track: MusicTrackUi)

data class MusicPlaylistDetailUiState(
    val id: Long,
    val name: String,
    val loading: Boolean = true,
    val entries: List<MusicPlaylistEntryUi> = emptyList(),
    val editable: Boolean = false,
    val editing: Boolean = false,
    val slotIds: List<Long> = emptyList(),
)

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

data class MusicListeningHomeUiState(val weeklyMinutes: Long? = null, val recapReadyYear: Int? = null)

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
    val wallpaperColors: Boolean? = null,
    /** False until the saved choices are read. */
    val restored: Boolean = false,
)

/** Validated request was dispatched; compare the service state before confirming actual playback. */
data class MusicExternalOpenResult(
    val expectedSongId: Long?,
    val expectedExternalUri: String?,
    val previousInteractionRevision: Long,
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
    val albumArtistTag: String? = null,
    val trackNo: Int? = null,
    val discNo: Int? = null,
    val addedSeconds: Long? = null,
)

/** An unavailable track is not rendered, but its reserved slot remains untouched. */
internal fun playlistEntries(slots: List<PlaylistTrack>, tracks: Map<Long, MusicTrackUi>): List<MusicPlaylistEntryUi> =
    slots.mapNotNull { slot -> tracks[slot.song.id]?.let { MusicPlaylistEntryUi(slot.position, it) } }

/** Song Info reports the stored file's tags, not the album-grouping fallback. */
internal fun presentTrackMetadata(row: SongEntity, track: MusicTrackUi, sampleRateHz: Int?, bitsPerSample: Int?, bitrate: Int?) =
    MusicTrackMetadata(track, row.fileName, row.relativePath, row.mime, row.size, row.dateModified, row.year, row.genre,
        sampleRateHz, bitsPerSample, bitrate, row.albumArtistTag?.takeIf { it.isNotBlank() },
        row.trackNo, row.discNo, row.dateAdded.takeIf { it > 0 })
