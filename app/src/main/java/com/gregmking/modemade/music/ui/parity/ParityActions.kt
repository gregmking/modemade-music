package com.gregmking.modemade.music.ui.parity

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import com.gregmking.modemade.music.library.BackupActivity
import com.gregmking.modemade.music.library.BackupOutcome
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
    fun playArtistLiked(id: Long, shuffle: Boolean = false)
    fun playArtistLikedTrack(id: Long, songId: Long)
    fun createPlaylist(name: String, ids: List<Long> = emptyList(), result: (Long?) -> Unit = {})
    fun renamePlaylist(id: Long, name: String, result: (Boolean) -> Unit = {})
    fun deletePlaylist(id: Long, result: (Boolean) -> Unit = {})
    fun addPlaylistTracks(id: Long, ids: List<Long>, result: (Int?) -> Unit = {})
    fun reorderPlaylist(id: Long, positions: List<Int>, expectedSlots: List<Long>, result: (Boolean) -> Unit = {})
    fun removePlaylistTrack(id: Long, position: Int, expectedSlots: List<Long>, result: (Long?) -> Unit = {})
    fun undoRemove(id: Long, position: Int, songId: Long, expectedSlots: List<Long>, result: (Boolean) -> Unit = {})
    fun importPlaylist(uri: Uri, result: (ImportResult?) -> Unit = {})
    fun exportPlaylist(id: Long, uri: Uri, result: (Boolean) -> Unit = {})
    fun enqueuePlaylist(id: Long, next: Boolean = false)
    fun enqueueGenre(id: Long, next: Boolean = false)
    fun enqueueFolder(path: String, next: Boolean = false)
    fun enqueueAlbum(id: Long, next: Boolean = false)
    fun enqueueArtist(id: Long, next: Boolean = false)
    fun enqueueArtistLiked(id: Long, next: Boolean = false)
    fun moveQueue(from: Int, to: Int, expectedId: Long, queueRevision: Long, expectedTargetId: Long)
    fun removeQueueIndex(canonicalIndex: Int, expectedId: Long, queueRevision: Long)
    fun playQueueIndex(index: Int, expectedId: Long, queueRevision: Long)
    fun setWallpaperColors(enabled: Boolean?)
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
    val backupOutcomes: Flow<BackupOutcome>
    fun currentLyricsRequest(): LyricsRequest?
    fun artistLikedTracks(id: Long): Flow<List<MusicTrackUi>>
    suspend fun metadata(id: Long): MusicTrackMetadata?
    suspend fun shareTrack(id: Long): Intent?
    suspend fun deleteTrackRequest(id: Long): PendingIntent?
    fun onTrackDeleted(id: Long)
}

internal class ViewModelParityActions(private val model: MusicViewModel) : MusicParityActions {
    override fun selectPlaylist(id: Long?) = model.selectPlaylist(id)
    override fun selectGenre(id: Long?) = model.selectGenre(id)
    override fun selectFolder(path: String?) = model.selectFolder(path)
    override fun playPlaylist(id: Long, shuffle: Boolean) { model.playPlaylist(id, shuffle) }
    override fun playPlaylistTrack(id: Long, songId: Long) { model.playPlaylistTrack(id,songId) }
    override fun playPlaylistSlot(id: Long, position: Int, expectedSongId: Long) { model.playPlaylistSlot(id,position,expectedSongId) }
    override fun playGenre(id: Long, shuffle: Boolean) { model.playGenre(id, shuffle) }
    override fun playGenreTrack(id: Long, songId: Long) { model.playGenreTrack(id,songId) }
    override fun playFolder(path: String, shuffle: Boolean) { model.playFolder(path, shuffle) }
    override fun playFolderTrack(path: String, songId: Long) { model.playFolderTrack(path,songId) }
    override fun playArtistLiked(id: Long, shuffle: Boolean) { model.playArtistLiked(id,shuffle) }
    override fun playArtistLikedTrack(id: Long, songId: Long) { model.playArtistLikedTrack(id,songId) }
    override fun createPlaylist(name: String, ids: List<Long>, result: (Long?) -> Unit) { model.createPlaylist(name,ids,result) }
    override fun renamePlaylist(id: Long, name: String, result: (Boolean) -> Unit) { model.renamePlaylist(id,name,result) }
    override fun deletePlaylist(id: Long, result: (Boolean) -> Unit) { model.deletePlaylist(id,result) }
    override fun addPlaylistTracks(id: Long, ids: List<Long>, result: (Int?) -> Unit) { model.addPlaylistTracks(id,ids,result) }
    override fun reorderPlaylist(id: Long, positions: List<Int>, expectedSlots: List<Long>, result: (Boolean) -> Unit) { model.reorderPlaylist(id,positions,expectedSlots,result) }
    override fun removePlaylistTrack(id: Long, position: Int, expectedSlots: List<Long>, result: (Long?) -> Unit) { model.removePlaylistTrack(id,position,expectedSlots,result) }
    override fun undoRemove(id: Long, position: Int, songId: Long, expectedSlots: List<Long>, result: (Boolean) -> Unit) { model.undoRemovePlaylistTrack(id,position,songId,expectedSlots,result) }
    override fun importPlaylist(uri: Uri, result: (ImportResult?) -> Unit) { model.importPlaylist(uri,result) }
    override fun exportPlaylist(id: Long, uri: Uri, result: (Boolean) -> Unit) { model.exportPlaylist(id,uri,result) }
    override fun enqueuePlaylist(id: Long, next: Boolean) { model.enqueuePlaylist(id,next) }
    override fun enqueueGenre(id: Long, next: Boolean) { model.enqueueGenre(id,next) }
    override fun enqueueFolder(path: String, next: Boolean) { model.enqueueFolder(path,next) }
    override fun enqueueAlbum(id: Long, next: Boolean) { model.enqueueAlbum(id,next) }
    override fun enqueueArtist(id: Long, next: Boolean) { model.enqueueArtist(id,next) }
    override fun enqueueArtistLiked(id: Long, next: Boolean) { model.enqueueArtistLiked(id,next) }
    override fun moveQueue(from: Int, to: Int, expectedId: Long, queueRevision: Long, expectedTargetId: Long) { model.moveQueue(from,to,expectedId,queueRevision,expectedTargetId) }
    override fun removeQueueIndex(canonicalIndex: Int, expectedId: Long, queueRevision: Long) { model.removeQueueIndex(canonicalIndex,expectedId,queueRevision) }
    override fun playQueueIndex(index: Int, expectedId: Long, queueRevision: Long) { model.playQueueIndex(index,expectedId,queueRevision) }
    override fun setWallpaperColors(enabled: Boolean?) { model.setWallpaperColors(enabled) }
    override fun selectStatsPeriod(period: StatsPeriod) = model.selectStatsPeriod(period)
    override fun selectRecapYear(year: Int?) = model.selectRecapYear(year)
    override fun statsArtworkPath(artKey: String?, large: Boolean) = model.statsArtworkPath(artKey,large)
    override fun setThemeMode(mode: ThemeMode) { model.setThemeMode(mode) }
    override fun setLyricsOnline(enabled: Boolean) { model.setLyricsOnline(enabled) }
    override fun setNormalization(enabled: Boolean) { model.setNormalization(enabled) }
    override fun setCrossfadeSeconds(seconds: Int) { model.setCrossfadeSeconds(seconds) }
    override fun setSleepTimer(minutes: Int) { model.setSleepTimer(minutes) }
    override fun backUp(uri: Uri) = model.backUp(uri)
    override fun restore(uri: Uri) = model.restore(uri)
    override val backupOutcomes = model.backupOutcomes
    override fun currentLyricsRequest() = model.currentLyricsRequest()
    override fun artistLikedTracks(id: Long) = model.artistLikedTracks(id)
    override suspend fun metadata(id: Long) = model.trackMetadata(id)
    override suspend fun shareTrack(id: Long) = model.shareTrack(id)
    override suspend fun deleteTrackRequest(id: Long) = model.deleteTrackRequest(id)
    override fun onTrackDeleted(id: Long) = model.onTrackDeleted(id)
}
