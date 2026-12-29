package com.gregmking.modemade.music.presentation

import com.gregmking.modemade.music.library.SmartList

data class MusicGenreUi(val id: Long, val name: String, val trackCount: Int, val artworkPath: String?)
data class MusicPlaylistSummaryUi(
    val id: Long, val name: String, val trackCount: Int, val artworkPath: String?,
    val smart: SmartList? = null,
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
    val count get() = artists.size + albums.size + tracks.size + genres.size + playlists.size
    val isEmpty get() = artists.isEmpty() && albums.isEmpty() && tracks.isEmpty() && genres.isEmpty() && playlists.isEmpty()
}
