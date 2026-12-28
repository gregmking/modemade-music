package com.gregmking.modemade.music.presentation

import android.os.Handler
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.modemade.music.library.LibraryRepository
import com.gregmking.modemade.music.library.SmartList
import com.gregmking.modemade.music.library.db.SongDetailOrder
import com.gregmking.modemade.music.library.model.Genres
import com.gregmking.modemade.music.library.UserDataRepository
import com.gregmking.modemade.music.library.db.AlbumEntity
import com.gregmking.modemade.music.library.db.ArtistEntity
import com.gregmking.modemade.music.library.db.SongEntity
import com.gregmking.modemade.music.library.model.AlbumSort
import com.gregmking.modemade.music.library.model.ArtistSort
import com.gregmking.modemade.music.library.model.SongSort
import com.gregmking.modemade.music.library.model.Sorting
import com.gregmking.modemade.music.library.scan.ScanState
import com.gregmking.modemade.music.playback.PlayContext
import com.gregmking.modemade.music.playback.PlayerConnection
import com.gregmking.modemade.music.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
)

data class MusicAlbumUi(
    val id: Long, val title: String, val artist: String, val artistId: Long,
    val trackCount: Int, val durationMs: Long, val artworkPath: String?, val seedArgb: Int?,
    val largeArtworkPath: String? = null,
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
    val scan: MusicScanUi = MusicScanUi.Idle,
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
    val likedTracks: List<MusicTrackUi> = emptyList(),
    val artistTracks: Map<Long, List<MusicTrackUi>> = emptyMap(),
    val albumTracks: Map<Long, List<MusicTrackUi>> = emptyMap(),
)

/** The two skins receive identical immutable library and playback state, with ID-based actions. */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class MusicViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val userData: UserDataRepository,
    private val settings: SettingsRepository,
    private val connection: PlayerConnection,
) : ViewModel() {
    private data class RawLibrary(val tracks: List<SongEntity>, val albums: List<AlbumEntity>, val artists: List<ArtistEntity>, val order: List<SongDetailOrder>)
    private data class Sorts(val artist: ArtistSort, val album: AlbumSort, val song: SongSort)
    private data class Presentation(
        val tracks: List<MusicTrackUi>, val albums: List<MusicAlbumUi>, val artists: List<MusicArtistUi>,
        val sorts: Sorts,
        val artistTracks: Map<Long, List<MusicTrackUi>>,
        val albumTracks: Map<Long, List<MusicTrackUi>>,
    )
    private data class Setup(val granted: Boolean, val onboarded: Boolean, val loaded: Boolean, val started: Boolean, val failed: Boolean)
    private data class Scan(val scan: MusicScanUi, val failed: Boolean, val folders: List<MusicFolderUi>)

    private val presentation = combine(
        combine(library.songs, library.albums, library.artists, library.detailOrder, ::RawLibrary),
        combine(settings.artistSort, settings.albumSort, settings.songSort, ::Sorts),
    ) { raw, sorts ->
        val albums = Sorting.albums(raw.albums, sorts.album, Sorting.albumDatesAdded(raw.tracks)).map { a ->
            MusicAlbumUi(a.id, a.title, a.artistName, a.artistId, a.songCount, a.durationMs,
                small(a.artKey), a.seedColor, large(a.artKey))
        }
        val byId = albums.associateBy { it.id }
        val tracks = Sorting.songs(raw.tracks, sorts.song).map { t ->
            val album = byId[t.albumId]
            MusicTrackUi(t.id, t.title, t.artist, t.album, t.albumId, t.artistId, t.durationMs, t.uri,
                album?.artworkPath, album?.seedArgb, t.trackNo, t.discNo, album?.largeArtworkPath)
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
    private val scans = combine(library.scanState, library.scanFailed, library.folders) { scan, failed, folders ->
        val state = when (scan) {
            ScanState.Idle -> MusicScanUi.Idle
            is ScanState.ReadingTags -> MusicScanUi.Tags(scan.done, scan.total)
            is ScanState.Artwork -> MusicScanUi.Artwork(scan.done, scan.total)
        }
        Scan(state, failed, folders.map { MusicFolderUi(it.path, it.enabled, it.audioCount) })
    }
    private data class LikedData(val ids: Set<Long>, val orderedIds: List<Long>)
    private val likedData = combine(userData.likedIds, userData.songs(SmartList.Liked)) { ids, songs ->
        LikedData(ids, songs.map { it.id })
    }
    val libraryState: StateFlow<MusicLibraryUiState> =
        combine(presentation, setup, scans, likedData, settings.albumsAsGrid) { content, setup, scan, liked, grid ->
            val byTrack = content?.tracks.orEmpty().associateBy { it.id }
            MusicLibraryUiState(
                permissionGranted = setup.granted,
                loading = content == null,
                onboarded = setup.onboarded,
                foldersLoaded = setup.granted && setup.loaded,
                setupStarted = setup.started,
                setupScanFailed = setup.failed,
                scanFailed = scan.failed,
                scan = if (setup.granted) scan.scan else MusicScanUi.Idle,
                folders = if (setup.granted) scan.folders else emptyList(),
                tracks = if (setup.granted) content?.tracks.orEmpty() else emptyList(),
                albums = if (setup.granted) content?.albums.orEmpty() else emptyList(),
                artists = if (setup.granted) content?.artists.orEmpty() else emptyList(),
                likedIds = if (setup.granted) liked.ids else emptySet(),
                albumsAsGrid = grid,
                artistSort = content?.sorts?.artist ?: ArtistSort.Name,
                albumSort = content?.sorts?.album ?: AlbumSort.Title,
                songSort = content?.sorts?.song ?: SongSort.Title,
                likedTracks = if (setup.granted) liked.orderedIds.mapNotNull(byTrack::get) else emptyList(),
                artistTracks = if (setup.granted) content?.artistTracks.orEmpty() else emptyMap(),
                albumTracks = if (setup.granted) content?.albumTracks.orEmpty() else emptyMap(),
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

    private val searchQuery = MutableStateFlow("")
    private val rawSearch = liveSearchUi(
        queries = combine(searchQuery, library.hasPermission) { query, granted -> if (granted) query.trim() else "" }
            .distinctUntilChanged().debounce { if (it.isEmpty()) 0L else 120L },
        songs = library.songs,
        genres = library.songsWithGenre.map(Genres::summaries).flowOn(Dispatchers.Default),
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
                    tracks = raw.results.songs.mapNotNull { byTrack[it.id] })
            }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MusicSearchUiState())

    fun setSearchQuery(query: String) { searchQuery.value = query }

    private fun small(key: String?) = library.smallArt(key)?.takeIf { it.isFile }?.absolutePath
    private fun large(key: String?) = library.largeArt(key)?.takeIf { it.isFile }?.absolutePath
    fun refreshPermission() = library.refreshPermission()
    fun refresh() = library.refresh()
    fun rescan() = library.rescan()
    fun setFolderEnabled(path: String, enabled: Boolean) = library.setFolderEnabled(path, enabled)
    fun finishFolderSetup() = library.finishFolderSetup()
    fun cancelFolderSetup() = library.cancelFolderSetup()
    fun setAlbumsAsGrid(grid: Boolean) { viewModelScope.launch { settings.setAlbumsAsGrid(grid) } }
    fun setArtistSort(sort: ArtistSort) { viewModelScope.launch { settings.setArtistSort(sort) } }
    fun setAlbumSort(sort: AlbumSort) { viewModelScope.launch { settings.setAlbumSort(sort) } }
    fun setSongSort(sort: SongSort) { viewModelScope.launch { settings.setSongSort(sort) } }
    fun playTrack(id: Long, albumId: Long? = null) = withPermission {
        connection.play(albumId?.let { PlayContext.Album(it) } ?: PlayContext.AllSongs, startSongId = id)
    }
    fun playAlbum(id: Long, shuffle: Boolean = false) = withPermission { connection.play(PlayContext.Album(id), shuffle = shuffle) }
    fun playArtist(id: Long, shuffle: Boolean = false) = withPermission { connection.play(PlayContext.Artist(id), shuffle = shuffle) }
    fun playArtistTrack(artistId: Long, songId: Long) = withPermission {
        connection.play(PlayContext.Artist(artistId), startSongId = songId)
    }
    fun playLikedTrack(songId: Long) = withPermission {
        connection.play(PlayContext.Playlist(SmartList.Liked.id), startSongId = songId)
    }
    fun shuffleAll() = withPermission { connection.play(PlayContext.AllSongs, shuffle = true) }
    fun setLiked(id: Long, liked: Boolean) = withPermission {
        viewModelScope.launch {
            if (library.song(id) != null) userData.setLiked(id, liked)
        }
    }
    fun enqueue(id: Long, next: Boolean = false) = withPermission { connection.enqueue("song", id, next) }
    fun moveQueue(from: Int, to: Int) = withPermission { connection.moveQueue(from, to) }
    fun playQueueIndex(index: Int) = withPermission { connection.playQueueIndex(index) }
    fun clearUpNext() = withPermission { connection.clearUpNext() }
    fun togglePlaying() = withPermission { connection.togglePlaying() }
    fun seekTo(positionMs: Long) = withPermission { connection.seekTo(positionMs) }
    fun previous() = withPermission { connection.previous() }
    fun next() = withPermission { connection.next() }
    fun toggleShuffle() = withPermission { connection.toggleShuffle() }
    fun cycleRepeat() = withPermission { connection.cycleRepeat() }
    fun connectPlayback() = withPermission { connection.connect() }

    private companion object {
        val uiConnectionOwners = UiConnectionOwners()
    }

    private inline fun withPermission(action: () -> Unit) {
        library.refreshPermission()
        if (library.hasPermission.value) action() else connection.permissionLost()
    }
}
