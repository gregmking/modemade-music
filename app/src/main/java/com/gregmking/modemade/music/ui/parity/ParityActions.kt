package com.gregmking.modemade.music.ui.parity

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import com.gregmking.modemade.music.library.BackupActivity
import com.gregmking.modemade.music.library.ImportResult
import com.gregmking.modemade.music.library.StatsPeriod
import com.gregmking.modemade.music.lyrics.LyricsRequest
import com.gregmking.modemade.music.presentation.*
import com.gregmking.modemade.music.settings.ThemeMode
import kotlinx.coroutines.flow.Flow

/** App-owned feature state. A skin renderer sees no database, repository or Media3 player. */
internal data class MusicParityState(
    val collections: MusicCollectionsUiState = MusicCollectionsUiState(),
    val playlist: MusicPlaylistDetailUiState? = null,
    val genre: MusicGenreDetailUiState? = null,
    val folder: MusicFolderDetailUiState? = null,
    val stats: MusicStatisticsUiState = MusicStatisticsUiState(),
    val settings: MusicSettingsUiState = MusicSettingsUiState(),
    val playlistFileBusy: Boolean = false,
    val backupActivity: BackupActivity? = null,
)

internal interface MusicParityActions {
    fun selectPlaylist(id: Long?)
    fun selectGenre(id: Long?)
    fun selectFolder(path: String?)
    fun playPlaylist(id: Long, shuffle: Boolean = false)
    fun playPlaylistTrack(id: Long, songId: Long)
    fun playPlaylistSlot(id: Long, position: Int, expectedSongId: Long)
    fun playGenre(id: Long, shuffle: Boolean = false)
    fun playGenreTrack(id: Long, songId: Long)
    fun playFolder(path: String, shuffle: Boolean = false)
    fun playFolderTrack(path: String, songId: Long)
    fun playArtistLiked(artistId: Long, shuffle: Boolean = false)
    fun playArtistLikedTrack(artistId: Long, songId: Long)
    fun createPlaylist(name: String, trackIds: List<Long> = emptyList(), onCreated: (Long?) -> Unit = {})
    fun renamePlaylist(id: Long, name: String, onResult: (Boolean) -> Unit = {})
    fun deletePlaylist(id: Long, onResult: (Boolean) -> Unit = {})
    fun addPlaylistTracks(id: Long, trackIds: List<Long>, onResult: (Int?) -> Unit = {})
    fun reorderPlaylist(id: Long, positions: List<Int>, expectedSlots: List<Long>, onResult: (Boolean) -> Unit = {})
    fun removePlaylistTrack(id: Long, position: Int, expectedSlots: List<Long>, onResult: (Long?) -> Unit = {})
    fun undoRemove(id: Long, position: Int, songId: Long, expectedSlots: List<Long>, onResult: (Boolean) -> Unit = {})
    fun importPlaylist(uri: Uri, onResult: (ImportResult?) -> Unit = {})
    fun exportPlaylist(id: Long, uri: Uri, onResult: (Boolean) -> Unit = {})
    fun enqueuePlaylist(id: Long, next: Boolean = false)
    fun enqueueGenre(id: Long, next: Boolean = false)
    fun enqueueFolder(path: String, next: Boolean = false)
    fun enqueueAlbum(id: Long, next: Boolean = false)
    fun enqueueArtist(id: Long, next: Boolean = false)
    fun enqueueArtistLiked(id: Long, next: Boolean = false)
    fun moveQueue(from: Int, to: Int, expectedId: Long, queueRevision: Long, expectedTargetId: Long)
    fun removeQueueIndex(canonicalIndex: Int, expectedId: Long, queueRevision: Long)
    fun playQueueIndex(index: Int, expectedId: Long, queueRevision: Long)
    fun selectStatsPeriod(period: StatsPeriod)
    fun selectRecapYear(year: Int?)
    fun statsArtworkPath(artKey: String?, large: Boolean = false): String?
    fun setThemeMode(mode: ThemeMode)
    fun setLyricsOnline(enabled: Boolean)
    fun setNormalization(enabled: Boolean)
    fun setCrossfadeSeconds(seconds: Int)
    fun setSleepTimer(minutes: Int)
    fun backUp(uri: Uri): Boolean
    fun restore(uri: Uri): Boolean
    fun currentLyricsRequest(): LyricsRequest?
    fun artistLikedTracks(artistId: Long): Flow<List<MusicTrackUi>>
    suspend fun metadata(id: Long): MusicTrackMetadata?
    suspend fun shareTrack(id: Long): Intent?
    suspend fun deleteTrackRequest(id: Long): PendingIntent?
}
