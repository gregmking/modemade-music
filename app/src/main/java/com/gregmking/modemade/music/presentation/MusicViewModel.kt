package com.gregmking.modemade.music.presentation

import com.gregmking.modemade.common.StatsPeriod
import com.gregmking.modemade.common.StatsRange
import com.gregmking.modemade.common.newRecapYear
import com.gregmking.modemade.common.recapYears
import com.gregmking.modemade.common.today
import com.gregmking.modemade.music.ui.MusicActions
import com.gregmking.modemade.music.ui.pages.MusicPageActions
import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.library.BackupCoordinator
import com.gregmking.modemade.music.library.FileOpener
import com.gregmking.modemade.music.library.ImportResult
import com.gregmking.modemade.music.library.ListeningStats
import com.gregmking.modemade.music.library.PlaylistImporter
import com.gregmking.modemade.music.library.SmartList
import com.gregmking.modemade.music.library.LibraryRepository
import com.gregmking.modemade.music.library.db.PlaylistSummary
import com.gregmking.modemade.music.library.db.RecentAlbum
import com.gregmking.modemade.music.library.model.Folders
import com.gregmking.modemade.music.library.model.GenreSummary
import com.gregmking.modemade.music.library.model.Genres
import com.gregmking.modemade.music.lyrics.LyricsRequest
import com.gregmking.modemade.music.settings.ThemeMode
import com.gregmking.modemade.music.library.UserDataRepository
import com.gregmking.modemade.music.library.db.AlbumEntity
import com.gregmking.modemade.music.library.db.ArtistEntity
import com.gregmking.modemade.music.library.db.SongEntity
import com.gregmking.modemade.music.library.db.SongDetailOrder
import com.gregmking.modemade.music.library.model.AlbumSort
import com.gregmking.modemade.music.library.model.ArtistSort
import com.gregmking.modemade.music.library.model.SongSort
import com.gregmking.modemade.music.library.model.Sorting
import com.gregmking.modemade.music.library.scan.ScanState
import com.gregmking.modemade.music.playback.PlayContext
import com.gregmking.modemade.music.playback.ExternalAudioAccess
import com.gregmking.modemade.music.playback.PlayerConnection
import com.gregmking.modemade.music.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.asStateFlow
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MusicTrackUi(
    val id: Long, val title: String, val artist: String, val album: String,
    val albumId: Long, val artistId: Long, val durationMs: Long, val uri: String,
    val artworkPath: String?, val seedArgb: Int?, val trackNo: Int?, val discNo: Int?,
    val largeArtworkPath: String? = null,
    /** Grouped album artist; artist is the individual track performer. */
    val albumArtist: String? = null,
)

data class MusicAlbumUi(
    val id: Long, val title: String, val artist: String, val artistId: Long,
    val trackCount: Int, val durationMs: Long, val artworkPath: String?, val seedArgb: Int?,
    val largeArtworkPath: String? = null,
    val year: Int? = null,
    val sortTitle: String = title,
)

data class MusicArtistUi(
    val id: Long, val name: String, val albumCount: Int, val trackCount: Int, val artworkPath: String?,
)

data class MusicFolderUi(val path: String, val enabled: Boolean, val audioCount: Int)

sealed interface MusicScanUi {
    data object Idle : MusicScanUi
    data class Tags(val done: Int, val total: Int) : MusicScanUi
    data class Artwork(val done: Int, val total: Int) : MusicScanUi
}

data class MusicLibraryUiState(
    val permissionGranted: Boolean = false,
    val loading: Boolean = true,
    val onboarded: Boolean = false,
    val foldersLoaded: Boolean = false,
    val setupStarted: Boolean = false,
    val scanFailed: Boolean = false,
    /** Whether a scan is going on. How far it is changes too often for a whole library state: see [MusicViewModel.scanState]. */
    val scanning: Boolean = false,
    val folders: List<MusicFolderUi> = emptyList(),
    val tracks: List<MusicTrackUi> = emptyList(),
    val albums: List<MusicAlbumUi> = emptyList(),
    val artists: List<MusicArtistUi> = emptyList(),
    val likedIds: Set<Long> = emptySet(),
    val albumsAsGrid: Boolean = true,
    val setupScanFailed: Boolean = false,
    val artistSort: ArtistSort = ArtistSort.Name,
    val albumSort: AlbumSort = AlbumSort.Title,
    val songSort: SongSort = SongSort.Title,
    /** The albums played last, newest first, with when. */
    val recentAlbums: List<Pair<MusicAlbumUi, Long>> = emptyList(),
    val artistTracks: Map<Long, List<MusicTrackUi>> = emptyMap(),
    val albumTracks: Map<Long, List<MusicTrackUi>> = emptyMap(),
    /** False until the saved state is read, so the first frame can wait for it. */
    val restored: Boolean = false,
)

/** The two skins receive identical immutable library and playback state, with ID-based actions. */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
internal class MusicViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val userData: UserDataRepository,
    private val settings: SettingsRepository,
    private val connection: PlayerConnection,
    private val playlistImporter: PlaylistImporter,
    private val listeningStats: ListeningStats,
    private val backup: BackupCoordinator,
    private val fileOpener: FileOpener,
    @ApplicationContext private val context: Context,
) : ViewModel(), MusicActions, MusicPageActions {
    private data class RawLibrary(val tracks: List<SongEntity>, val albums: List<AlbumEntity>, val artists: List<ArtistEntity>, val order: List<SongDetailOrder>)
    private data class Sorts(val artist: ArtistSort, val album: AlbumSort, val song: SongSort)
    private data class Presentation(
        val tracks: List<MusicTrackUi>, val albums: List<MusicAlbumUi>, val artists: List<MusicArtistUi>,
        val sorts: Sorts,
        val artistTracks: Map<Long, List<MusicTrackUi>>,
        val albumTracks: Map<Long, List<MusicTrackUi>>,
    )
    private data class Setup(val granted: Boolean, val onboarded: Boolean, val loaded: Boolean, val started: Boolean, val failed: Boolean)
    private data class Scan(val scanning: Boolean, val failed: Boolean, val folders: List<MusicFolderUi>)

    private val presentation = combine(
        combine(library.songs, library.albums, library.artists, library.detailOrder, ::RawLibrary),
        combine(settings.artistSort, settings.albumSort, settings.songSort, ::Sorts),
    ) { raw, sorts ->
        val albums = Sorting.albums(raw.albums, sorts.album, Sorting.albumDatesAdded(raw.tracks)).map { a ->
            MusicAlbumUi(a.id, a.title, a.artistName, a.artistId, a.songCount, a.durationMs,
                small(a.artKey), a.seedColor, large(a.artKey), a.year, a.sortTitle)
        }
        val byId = albums.associateBy { it.id }
        val tracks = Sorting.songs(raw.tracks, sorts.song).map { t ->
            val album = byId[t.albumId]
            MusicTrackUi(t.id, t.title, t.artist, t.album, t.albumId, t.artistId, t.durationMs, t.uri,
                album?.artworkPath, album?.seedArgb, t.trackNo, t.discNo, album?.largeArtworkPath, album?.artist ?: t.albumArtistTag)
        }
        val artists = Sorting.artists(raw.artists, sorts.artist).map { a ->
            MusicArtistUi(a.id, a.name, a.albumCount, a.songCount, small(a.artKey))
        }
        val byTrack = tracks.associateBy { it.id }
        val ordered = raw.order.mapNotNull { byTrack[it.id] }
        Presentation(tracks, albums, artists, sorts, ordered.groupBy { it.artistId }, ordered.groupBy { it.albumId })
    }.flowOn(Dispatchers.Default)
        .stateIn<Presentation?>(viewModelScope, SharingStarted.Eagerly, null)

    private val setup = combine(library.hasPermission, library.onboarded, library.foldersDiscovered,
        library.setupScanStarted, library.setupScanFailed, ::Setup)
    /** How far a scan is, at most ten times a second. */
    val scanState: StateFlow<MusicScanUi> = combine(library.scanState, library.hasPermission) { scan, granted ->
        if (!granted) MusicScanUi.Idle
        else when (scan) {
            ScanState.Idle -> MusicScanUi.Idle
            is ScanState.ReadingTags -> MusicScanUi.Tags(scan.done, scan.total)
            is ScanState.Artwork -> MusicScanUi.Artwork(scan.done, scan.total)
        }
    }.conflate().transform { emit(it); delay(100) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MusicScanUi.Idle)
    private val scans = combine(library.scanState.map { it != ScanState.Idle }.distinctUntilChanged(), library.scanFailed, library.folders) { scanning, failed, folders ->
        Scan(scanning, failed, folders.map { MusicFolderUi(it.path, it.enabled, it.audioCount) })
    }
    private data class ListenerData(val liked: Set<Long>, val recent: List<RecentAlbum>)
    private val listenerData = combine(userData.likedIds, userData.recentAlbums(8), ::ListenerData)
    val libraryState: StateFlow<MusicLibraryUiState> =
        combine(presentation, setup, scans, listenerData, settings.albumsAsGrid) { content, setup, scan, listener, grid ->
            val byAlbum = content?.albums.orEmpty().associateBy { it.id }
            MusicLibraryUiState(
                permissionGranted = setup.granted,
                loading = content == null,
                onboarded = setup.onboarded,
                foldersLoaded = setup.granted && setup.loaded,
                setupStarted = setup.started,
                setupScanFailed = setup.failed,
                scanFailed = scan.failed,
                scanning = setup.granted && scan.scanning,
                folders = if (setup.granted) scan.folders else emptyList(),
                tracks = if (setup.granted) content?.tracks.orEmpty() else emptyList(),
                albums = if (setup.granted) content?.albums.orEmpty() else emptyList(),
                artists = if (setup.granted) content?.artists.orEmpty() else emptyList(),
                likedIds = if (setup.granted) listener.liked else emptySet(),
                albumsAsGrid = grid,
                artistSort = content?.sorts?.artist ?: ArtistSort.Name,
                albumSort = content?.sorts?.album ?: AlbumSort.Title,
                songSort = content?.sorts?.song ?: SongSort.Title,
                recentAlbums = if (setup.granted) listener.recent.mapNotNull { r -> byAlbum[r.albumId]?.to(r.playedAt) } else emptyList(),
                artistTracks = if (setup.granted) content?.artistTracks.orEmpty() else emptyMap(),
                albumTracks = if (setup.granted) content?.albumTracks.orEmpty() else emptyMap(),
                restored = true,
            )
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, MusicLibraryUiState())

    val playbackState = connection.state
    private val owner = Any()

    init {
        uiConnectionOwners.acquire(owner)
        viewModelScope.launch {
            library.hasPermission.collect { granted ->
                if (granted) connection.connect() else connection.permissionLost()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        fun release() {
            if (uiConnectionOwners.release(owner)) connection.close()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) release()
        else Handler(Looper.getMainLooper()).post { release() }
    }

    // Shared content routes, derived from the same scanned library as both skin renderers.
    private val trackIndex = presentation.map { it?.tracks?.associateBy(MusicTrackUi::id) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val albumIndex = presentation.map { it?.albums?.associateBy(MusicAlbumUi::id) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val genreSummaries = library.songsWithGenre.map(Genres::summaries)
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val rootFolder = library.songs.map(Folders::top).flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")
    private val smartCounts = combine(
        userData.songCount(SmartList.Liked), userData.songCount(SmartList.RecentlyAdded),
        userData.songCount(SmartList.RecentlyPlayed),
    ) { liked, added, played ->
        mapOf(SmartList.Liked to liked, SmartList.RecentlyAdded to added, SmartList.RecentlyPlayed to played)
    }

    private fun smartName(list: SmartList): String = context.getString(when (list) {
        SmartList.Liked -> R.string.liked_songs
        SmartList.RecentlyAdded -> R.string.recently_added
        SmartList.RecentlyPlayed -> R.string.recently_played
    })
    private fun playlistUi(raw: PlaylistSummary, albums: Map<Long, MusicAlbumUi>) =
        MusicPlaylistSummaryUi(raw.playlist.id, raw.playlist.name, raw.songCount,
            raw.firstAlbumId?.let(albums::get)?.artworkPath)
    private fun genreUi(raw: GenreSummary, albums: Map<Long, MusicAlbumUi>) =
        MusicGenreUi(raw.id, raw.name, raw.songCount, raw.coverAlbumId?.let(albums::get)?.artworkPath)

    val collectionsState: StateFlow<MusicCollectionsUiState> = combine(
        combine(userData.playlists, smartCounts, genreSummaries, rootFolder) { playlists, smart, genres, root ->
            CollectionData(playlists, smart, genres, root)
        },
        albumIndex, library.hasPermission,
    ) { raw, albums, granted ->
        if (!granted) MusicCollectionsUiState(loading = false)
        else MusicCollectionsUiState(
            loading = albums == null || raw.genres == null,
            playlists = SmartList.entries.map { MusicPlaylistSummaryUi(it.id, smartName(it), raw.smart[it] ?: 0, null, it) } +
                raw.playlists.map { playlistUi(it, albums.orEmpty()) },
            genres = raw.genres.orEmpty().map { genreUi(it, albums.orEmpty()) },
            rootFolder = raw.root,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MusicCollectionsUiState())

    private data class CollectionData(
        val playlists: List<PlaylistSummary>, val smart: Map<SmartList, Int>,
        val genres: List<GenreSummary>?, val root: String,
    )

    private val selectedPlaylist = MutableStateFlow<Long?>(null)
    val playlistDetailState: StateFlow<MusicPlaylistDetailUiState?> =
        combine(selectedPlaylist, library.hasPermission) { id, granted -> id.takeIf { granted } }
            .flatMapLatest { id ->
                if (id == null) flowOf<MusicPlaylistDetailUiState?>(null)
                else {
                    val smart = SmartList.of(id)
                    if (smart != null) {
                        combine(userData.songs(smart), trackIndex) { songs, index ->
                            MusicPlaylistDetailUiState(id, smartName(smart), loading = index == null,
                                entries = songs.mapIndexedNotNull { position, song ->
                                    index?.get(song.id)?.let { MusicPlaylistEntryUi(position, it) }
                                })
                        }
                    } else {
                        combine(userData.playlist(id), userData.tracks(id), userData.editingPlaylists, trackIndex, userData.slotIds(id)) { playlist, tracks, editing, index, slots ->
                            playlist?.let {
                                MusicPlaylistDetailUiState(id, it.name, loading = index == null,
                                    entries = playlistEntries(tracks, index.orEmpty()),
                                    editable = tracks.all { slot -> slots.getOrNull(slot.position) == slot.song.id }, editing = id in editing, slotIds = slots)
                            }
                        }
                    }
                }
            }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    override fun selectPlaylist(id: Long?) { selectedPlaylist.value = id }
    override fun playPlaylist(id: Long, shuffle: Boolean) = withPlaybackSelection {
        connection.play(PlayContext.Playlist(id), shuffle = shuffle)
    }
    override fun playPlaylistTrack(id: Long, songId: Long) = withPlaybackSelection {
        connection.play(PlayContext.Playlist(id), startSongId = songId)
    }
    override fun playPlaylistSlot(id: Long, position: Int, expectedSongId: Long) {
        if (SmartList.of(id) != null) playPlaylistTrack(id, expectedSongId)
        else if (id > 0 && position >= 0) withPlaybackSelection { connection.playPlaylistSlot(id, position, expectedSongId) }
    }

    private val selectedGenre = MutableStateFlow<Long?>(null)
    val genreDetailState: StateFlow<MusicGenreDetailUiState?> =
        combine(selectedGenre, library.songs, trackIndex, library.hasPermission) { id, songs, index, granted ->
            if (id == null || !granted || index == null) null
            else Genres.one(songs, id)?.let { MusicGenreDetailUiState(it.id, it.name, it.songs.mapNotNull { song -> index[song.id] }) }
                // Its last song was deleted or retagged: an empty page, not one that loads forever.
                ?: MusicGenreDetailUiState(id, "", emptyList())
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    override fun selectGenre(id: Long?) { selectedGenre.value = id }
    override fun playGenre(id: Long, shuffle: Boolean) = withPlaybackSelection { connection.play(PlayContext.Genre(id), shuffle = shuffle) }
    override fun playGenreTrack(id: Long, songId: Long) = withPlaybackSelection { connection.play(PlayContext.Genre(id), startSongId = songId) }

    private val selectedFolder = MutableStateFlow<String?>(null)
    val folderDetailState: StateFlow<MusicFolderDetailUiState?> =
        combine(selectedFolder, library.songs, trackIndex, albumIndex, library.hasPermission) { path, songs, index, albums, granted ->
            path?.takeIf { granted }?.let {
                val contents = Folders.list(songs, it)
                MusicFolderDetailUiState(it, Folders.name(it).ifEmpty { context.getString(R.string.ui_folders_browse) },
                    contents.folders.map { folder ->
                        MusicFolderEntryUi(folder.path, folder.name, folder.songCount, folder.coverAlbumId?.let { id -> albums?.get(id)?.artworkPath })
                    },
                    contents.songs.mapNotNull { song -> index?.get(song.id) })
            }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    override fun selectFolder(path: String?) { selectedFolder.value = path }
    override fun playFolder(path: String, shuffle: Boolean) = withPlaybackSelection { connection.play(PlayContext.Folder(Folders.id(path)), shuffle = shuffle) }
    override fun playFolderTrack(path: String, songId: Long) = withPlaybackSelection { connection.play(PlayContext.Folder(Folders.id(path)), startSongId = songId) }

    override fun artistLikedTracks(artistId: Long): Flow<List<MusicTrackUi>> =
        combine(userData.likedBy(artistId), trackIndex, library.hasPermission) { songs, index, granted ->
            if (granted) songs.mapNotNull { index?.get(it.id) } else emptyList()
        }.flowOn(Dispatchers.Default)
    override fun playArtistLiked(artistId: Long, shuffle: Boolean) = withPlaybackSelection {
        connection.play(PlayContext.LikedByArtist(artistId), shuffle = shuffle)
    }
    override fun playArtistLikedTrack(artistId: Long, songId: Long) = withPlaybackSelection {
        connection.play(PlayContext.LikedByArtist(artistId), startSongId = songId)
    }

    // All callbacks are on the ViewModel scope's main dispatcher; database work is suspend/IO.
    // A denied permission, stale slot or failed operation gets a failure result, not a fake success.
    private fun <T> action(failure: T, onResult: (T) -> Unit, block: suspend () -> T) {
        library.refreshPermission()
        if (!library.hasPermission.value) { onResult(failure); return }
        viewModelScope.launch {
            val result = try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { failure }
            onResult(result)
        }
    }

    override fun createPlaylist(name: String, trackIds: List<Long>, onCreated: (Long?) -> Unit) {
        if (name.isBlank()) { onCreated(null); return }
        action<Long?>(null, onCreated) { userData.createPlaylist(name, library.songsByIds(trackIds).map { it.id }) }
    }
    override fun renamePlaylist(id: Long, name: String, onResult: (Boolean) -> Unit) {
        if (id <= 0 || name.isBlank()) { onResult(false); return }
        action(false, onResult) {
            if (userData.playlist(id).first() == null) false
            else { userData.renamePlaylist(id, name); true }
        }
    }
    override fun deletePlaylist(id: Long, onResult: (Boolean) -> Unit) {
        if (id <= 0) { onResult(false); return }
        action(false, onResult) {
            if (userData.playlist(id).first() == null) false
            else { userData.deletePlaylist(id); true }
        }
    }
    override fun addPlaylistTracks(id: Long, trackIds: List<Long>, onResult: (Int?) -> Unit) {
        if (id <= 0) { onResult(null); return }
        action<Int?>(null, onResult) {
            if (userData.playlist(id).first() == null) null
            else userData.addToPlaylist(id, library.songsByIds(trackIds).map { it.id })
        }
    }
    override fun reorderPlaylist(id: Long, positions: List<Int>, expectedSlots: List<Long>, onResult: (Boolean) -> Unit) {
        if (id <= 0) { onResult(false); return }
        action(false, onResult) { userData.reorderPlaylist(id, positions, expectedSlots) }
    }
    override fun removePlaylistTrack(id: Long, position: Int, expectedSlots: List<Long>, onResult: (Long?) -> Unit) {
        if (id <= 0) { onResult(null); return }
        action<Long?>(null, onResult) { userData.removeFromPlaylist(id, position, expectedSlots) }
    }
    override fun undoRemove(id: Long, position: Int, songId: Long, expectedSlots: List<Long>, onResult: (Boolean) -> Unit) {
        if (id <= 0) { onResult(false); return }
        action(false, onResult) { userData.insertIntoPlaylist(id, position, songId, expectedSlots) }
    }

    // Live Room search invalidation follows the original implementation instead of stale list snapshots.
    private val searchQuery = MutableStateFlow("")
    private val rawSearch = liveSearchUi(
        queries = combine(searchQuery, library.hasPermission) { query, granted -> if (granted) query.trim() else "" }
            .distinctUntilChanged().debounce { if (it.isEmpty()) 0L else 120L },
        songs = library.songs,
        genres = genreSummaries.map { it.orEmpty() },
        playlists = userData.playlists,
        search = library::search,
    )
    val searchState: StateFlow<MusicSearchUiState> =
        combine(rawSearch, searchQuery, presentation, library.hasPermission) { raw, query, content, granted ->
            if (!granted || query.isBlank()) MusicSearchUiState()
            else if (raw.query != query.trim() || content == null) MusicSearchUiState(query, loading = true)
            else {
                val byArtist = content.artists.associateBy { it.id }
                val byAlbum = content.albums.associateBy { it.id }
                val byTrack = content.tracks.associateBy { it.id }
                MusicSearchUiState(query = query,
                    artists = raw.results.artists.mapNotNull { byArtist[it.id] },
                    albums = raw.results.albums.mapNotNull { byAlbum[it.id] },
                    tracks = raw.results.songs.mapNotNull { byTrack[it.id] },
                    genres = raw.genres.map { genreUi(it, byAlbum) },
                    playlists = raw.playlists.map { playlistUi(it, byAlbum) })
            }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MusicSearchUiState())

    override fun setSearchQuery(query: String) { searchQuery.value = query }

    private val statsPeriod = MutableStateFlow(StatsPeriod.Week)
    private val recapYear = MutableStateFlow<Int?>(null)
    val listeningHomeState: StateFlow<MusicListeningHomeUiState> =
        combine(listeningStats.changes, today()) { _, date -> date }
            .mapLatest { date ->
                val zone = ZoneId.systemDefault()
                val now = ZonedDateTime.now(zone)
                val week = StatsRange.of(StatsPeriod.Week, now, WeekFields.of(Locale.getDefault()).firstDayOfWeek)
                val ready = newRecapYear(date)?.takeIf { listeningStats.hasRecap(it, zone) }
                MusicListeningHomeUiState(listeningStats.minutes(week), ready)
            }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(), MusicListeningHomeUiState())

    val statsState: StateFlow<MusicStatisticsUiState> =
        combine(statsPeriod, recapYear, listeningStats.changes, today()) { period, year, _, date -> Triple(period, year, date) }
            .mapLatest { (period, year, date) ->
                val zone = ZoneId.systemDefault()
                val now = ZonedDateTime.now(zone)
                val firstDay = WeekFields.of(Locale.getDefault()).firstDayOfWeek
                val years = recapYears(listeningStats.playYears(zone), date)
                val selected = year?.takeIf { it in years }
                MusicStatisticsUiState(
                    period = period,
                    summary = listeningStats.summary(StatsRange.of(period, now, firstDay), zone),
                    years = years,
                    recapYear = selected,
                    recap = selected?.let { listeningStats.summary(StatsRange.year(it, zone), zone) },
                    recapReadyYear = newRecapYear(date)?.takeIf { it in years },
                )
            }.flowOn(Dispatchers.IO).routeStatsState(viewModelScope, MusicStatisticsUiState())

    override fun selectStatsPeriod(period: StatsPeriod) { statsPeriod.value = period }
    override fun selectRecapYear(year: Int?) { recapYear.value = year }
    override fun statsArtworkPath(artKey: String?, large: Boolean): String? = if (large) this.large(artKey) else small(artKey)

    private data class PlaybackSettings(val theme: ThemeMode, val lyrics: Boolean, val normalize: Boolean, val crossfade: Int)
    val settingsState: StateFlow<MusicSettingsUiState> =
        combine(combine(settings.themeMode, settings.lyricsOnline, settings.normalizeVolume, settings.crossfadeSeconds, ::PlaybackSettings),
            settings.lastSyncedAt, library.stats) { prefs, synced, stats ->
            MusicSettingsUiState(prefs.theme, prefs.lyrics, prefs.normalize, prefs.crossfade, synced, stats, restored = true)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MusicSettingsUiState())

    override fun setThemeMode(mode: ThemeMode) { viewModelScope.launch { settings.setThemeMode(mode) } }
    override fun setLyricsOnline(enabled: Boolean) { viewModelScope.launch { settings.setLyricsOnline(enabled) } }
    override fun setNormalization(enabled: Boolean) { viewModelScope.launch { settings.setNormalizeVolume(enabled) } }
    override fun setCrossfadeSeconds(seconds: Int) { viewModelScope.launch { settings.setCrossfadeSeconds(seconds) } }
    override fun setSleepTimer(minutes: Int) = withPlaybackAccess { connection.setSleepTimer(minutes) }

    // The caller launches SAF document pickers; only the explicitly returned content URI is used.
    val backupActivity = backup.activity
    val backupOutcomes = backup.outcomes
    override fun backUp(uri: Uri): Boolean = uri.scheme == "content" && backup.backUp(uri)
    override fun restore(uri: Uri): Boolean {
        library.refreshPermission()
        return library.hasPermission.value && uri.scheme == "content" && backup.restore(uri)
    }
    private val _playlistFileBusy = MutableStateFlow(false)
    val playlistFileBusy = _playlistFileBusy.asStateFlow()
    override fun importPlaylist(uri: Uri, onResult: (ImportResult?) -> Unit) {
        playlistFileAction<ImportResult?>(uri, null, onResult) { playlistImporter.import(uri) }
    }
    override fun exportPlaylist(id: Long, uri: Uri, onResult: (Boolean) -> Unit) {
        playlistFileAction(uri, false, onResult) {
            val smart = SmartList.of(id)
            val songs = if (smart != null) userData.songs(smart).first()
            else {
                if (userData.playlist(id).first() == null) return@playlistFileAction false
                userData.playlistSongs(id)
            }
            playlistImporter.export(uri, songs)
        }
    }
    private fun <T> playlistFileAction(uri: Uri, failure: T, onResult: (T) -> Unit, block: suspend () -> T) {
        if (uri.scheme != "content" || !_playlistFileBusy.compareAndSet(false, true)) {
            onResult(failure); return
        }
        action(failure, { result -> _playlistFileBusy.value = false; onResult(result) }, block)
    }

    // The exported activity supplies an explicit content grant, not a general-purpose URI.
    // Opening a second file cancels an unfinished resolution of the first.
    private val latestPlaybackIntent = LatestPlaybackIntent(viewModelScope)
    fun openExternalFileResult(uri: Uri, declaredMime: String? = null, onResult: (MusicExternalOpenResult?) -> Unit = {}) {
        latestPlaybackIntent.resolve(
            load = {
                try { fileOpener.open(uri, declaredMime) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            },
            dispatch = dispatch@{ opened ->
                if (opened == null) return@dispatch null
                library.refreshPermission()
                val indexed = opened.song
                val previousRevision = playbackState.value.interactionRevision
                if (indexed != null && library.hasPermission.value) {
                    connection.play(PlayContext.Album(indexed.albumId), startSongId = indexed.id)
                    MusicExternalOpenResult(indexed.id, null, previousRevision)
                } else {
                    if (!ExternalAudioAccess.hasReadGrant(context, opened.uri)) return@dispatch null
                    connection.playFile(opened.uri, opened.name, opened.mime)
                    MusicExternalOpenResult(null, opened.uri.toString(), previousRevision)
                }
            },
            onResult = onResult,
        )
    }

    fun playFromSearch(query: String, extras: Bundle = Bundle.EMPTY) = withPlaybackSelection {
        connection.playFromSearch(query, extras)
    }

    fun lyricsRequest(trackId: Long): LyricsRequest? = trackIndex.value?.get(trackId)?.let {
        LyricsRequest(Uri.parse(it.uri), it.title, it.artist, it.album, it.durationMs)
    }
    override fun currentLyricsRequest(): LyricsRequest? = playbackState.value.current?.let { current ->
        trackIndex.value?.get(current.id)?.let { lyricsRequest(it.id) }
            ?: LyricsRequest(current.uri?.let(Uri::parse), current.title, current.artist, current.album, current.durationMs)
    }

    // Local file tools never act on arbitrary caller URIs; resolve the indexed ID first.
    override suspend fun metadata(id: Long): MusicTrackMetadata? = withContext(Dispatchers.IO) {
        val row = library.song(id) ?: return@withContext null
        val track = trackIndex.value?.get(id) ?: return@withContext null
        val details = try {
            MediaMetadataRetriever().use { r ->
                r.setDataSource(context, Uri.parse(row.uri))
                Triple(
                    r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull(),
                    r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull(),
                    r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull(),
                )
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { Triple(null, null, null) }
        presentTrackMetadata(row, track, details.first, details.second, details.third)
    }

    override suspend fun shareTrack(id: Long): Intent? = withContext(Dispatchers.IO) {
        val row = library.song(id) ?: return@withContext null
        val uri = Uri.parse(row.uri)
        try {
            val send = Intent(Intent.ACTION_SEND).setType(row.mime ?: "audio/*")
                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newUri(context.contentResolver, row.fileName, uri)
            Intent.createChooser(send, row.title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    /** Only creates Android's own confirmation prompt. The renderer launches its IntentSender. */
    override suspend fun deleteTrackRequest(id: Long): PendingIntent? = withContext(Dispatchers.IO) {
        val row = library.song(id) ?: return@withContext null
        try {
            MediaStore.createDeleteRequest(context.contentResolver, listOf(Uri.parse(row.uri)))
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            library.refresh()
            null
        }
    }

    /** Call only after successful ActivityResult for the actual MediaStore deletion request. */
    fun onTrackDeleted(id: Long) {
        withPermission { connection.removeSong(id) }
        library.refresh()
    }

    private fun small(key: String?) = library.smallArt(key)?.takeIf { it.isFile }?.absolutePath
    private fun large(key: String?) = library.largeArt(key)?.takeIf { it.isFile }?.absolutePath
    fun refreshPermission() = library.refreshPermission()
    override fun refresh() = library.refresh(asked = true)
    override fun rescan() = library.rescan()
    override fun setFolderEnabled(path: String, enabled: Boolean) = library.setFolderEnabled(path, enabled)
    override fun finishFolderSetup() = library.finishFolderSetup()
    override fun cancelFolderSetup() = library.cancelFolderSetup()
    override fun albumsAsGrid(grid: Boolean) { viewModelScope.launch { settings.setAlbumsAsGrid(grid) } }
    override fun setArtistSort(sort: ArtistSort) { viewModelScope.launch { settings.setArtistSort(sort) } }
    override fun setAlbumSort(sort: AlbumSort) { viewModelScope.launch { settings.setAlbumSort(sort) } }
    override fun setSongSort(sort: SongSort) { viewModelScope.launch { settings.setSongSort(sort) } }
    override fun playTrack(id: Long, albumId: Long?) = withPlaybackSelection {
        connection.play(albumId?.let { PlayContext.Album(it) } ?: PlayContext.AllSongs, startSongId = id)
    }
    override fun playAlbum(id: Long, shuffle: Boolean) = withPlaybackSelection { connection.play(PlayContext.Album(id), shuffle = shuffle) }
    override fun playArtist(id: Long, shuffle: Boolean) = withPlaybackSelection { connection.play(PlayContext.Artist(id), shuffle = shuffle) }
    override fun playArtistTrack(artistId: Long, songId: Long) = withPlaybackSelection { connection.play(PlayContext.Artist(artistId), startSongId = songId) }
    override fun shuffleAll() = withPlaybackSelection { connection.play(PlayContext.AllSongs, shuffle = true) }
    override fun setLiked(id: Long, liked: Boolean) = withPermission {
        viewModelScope.launch {
            if (library.song(id) != null) userData.setLiked(id, liked)
        }
    }
    override fun enqueue(id: Long, next: Boolean) = withPlaybackSelection { connection.enqueue("song", id, next) }
    override fun enqueueAlbum(id: Long, next: Boolean) = withPlaybackSelection { connection.enqueue(PlayContext.Album(id).kind, id, next) }
    override fun enqueueArtist(id: Long, next: Boolean) = withPlaybackSelection { connection.enqueue(PlayContext.Artist(id).kind, id, next) }
    override fun enqueuePlaylist(id: Long, next: Boolean) = withPlaybackSelection { connection.enqueue(PlayContext.Playlist(id).kind, id, next) }
    override fun enqueueGenre(id: Long, next: Boolean) = withPlaybackSelection { connection.enqueue(PlayContext.Genre(id).kind, id, next) }
    override fun enqueueFolder(path: String, next: Boolean) = withPlaybackSelection {
        val id = Folders.id(path)
        connection.enqueue(PlayContext.Folder(id).kind, id, next)
    }
    override fun enqueueArtistLiked(id: Long, next: Boolean) = withPlaybackSelection { connection.enqueue(PlayContext.LikedByArtist(id).kind, id, next) }
    override fun moveQueue(from: Int, to: Int, expectedId: Long, queueRevision: Long, expectedTargetId: Long) = withPermission {
        connection.moveQueue(from, to, expectedId, queueRevision, expectedTargetId)
    }
    override fun removeQueueIndex(canonicalIndex: Int, expectedId: Long, queueRevision: Long) = withPermission {
        connection.removeQueueIndex(canonicalIndex, expectedId, queueRevision)
    }
    override fun playQueueIndex(index: Int, expectedId: Long, queueRevision: Long) = withPlaybackSelection {
        connection.playQueueIndex(index, expectedId, queueRevision)
    }
    override fun clearUpNext() = withPermission { connection.clearUpNext() }
    override fun togglePlaying() = withPlaybackSelectionAccess { connection.togglePlaying() }
    override fun seekTo(positionMs: Long) = withPlaybackAccess { connection.seekTo(positionMs) }
    override fun previous() = withPlaybackSelectionAccess { connection.previous() }
    override fun next() = withPlaybackSelectionAccess { connection.next() }
    override fun toggleShuffle() = withPlaybackAccess { connection.toggleShuffle() }
    override fun cycleRepeat() = withPlaybackAccess { connection.cycleRepeat() }
    override fun connectPlayback() {
        library.refreshPermission()
        connection.connect() // the controller itself enforces library permission or a valid external grant
    }

    private companion object {
        val uiConnectionOwners = UiConnectionOwners()
    }

    private inline fun withPlaybackSelection(action: () -> Unit) = withPermission {
        latestPlaybackIntent.invalidate()
        action()
    }

    private inline fun withPlaybackSelectionAccess(action: () -> Unit) = withPlaybackAccess {
        latestPlaybackIntent.invalidate()
        action()
    }

    private inline fun withPlaybackAccess(action: () -> Unit) {
        library.refreshPermission()
        if (library.hasPermission.value || playbackState.value.externalPlaying) action()
        else connection.permissionLost()
    }

    private inline fun withPermission(action: () -> Unit) {
        library.refreshPermission()
        if (library.hasPermission.value) action() else connection.permissionLost()
    }
}
