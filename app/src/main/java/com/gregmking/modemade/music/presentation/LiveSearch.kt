package com.gregmking.modemade.music.presentation

import com.gregmking.modemade.common.searchKey
import com.gregmking.modemade.music.library.SearchResults
import com.gregmking.modemade.music.library.db.PlaylistSummary
import com.gregmking.modemade.music.library.db.SongEntity
import com.gregmking.modemade.music.library.model.GenreSummary
import com.gregmking.modemade.music.library.model.TagNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest

internal data class SearchUi(
    val query: String,
    val results: SearchResults,
    val genres: List<GenreSummary> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList(),
) {
    val isEmpty get() = results.isEmpty && genres.isEmpty() && playlists.isEmpty()
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal fun liveSearchUi(
    queries: Flow<String>,
    songs: Flow<List<SongEntity>>,
    genres: Flow<List<GenreSummary>>,
    playlists: Flow<List<PlaylistSummary>>,
    search: suspend (String) -> SearchResults,
): Flow<SearchUi> = queries.flatMapLatest { q ->
    if (q.isEmpty()) return@flatMapLatest flowOf(SearchUi("", SearchResults.Empty))
    val words = TagNormalizer.searchWords(q)
    if (words.isEmpty()) return@flatMapLatest flowOf(SearchUi(q, SearchResults.Empty))
    fun matches(name: String) = words.isNotEmpty() && searchKey(name).let { key -> words.all { it in key } }
    // Re-run FTS when the library changes; re-filter genres and playlists live as they update.
    val dbResults = songs.mapLatest { search(q) }
    combine(dbResults, genres, playlists) { results, allGenres, allPlaylists ->
        SearchUi(
            q,
            results,
            genres = allGenres.filter { matches(it.name) },
            playlists = allPlaylists.filter { matches(it.playlist.name) },
        )
    }
}
