package com.gregmking.modemade.music.library.model

import com.gregmking.modemade.music.library.db.SongEntity

/** Playlist picker uses the same accent-folded words as library search. */
fun queryWords(query: String): List<String> = TagNormalizer.searchWords(query)

fun filterSongsForPlaylist(songs: List<SongEntity>, words: List<String>): List<SongEntity> {
    if (words.isEmpty()) return songs
    return songs.filter { song ->
        val haystack = TagNormalizer.searchKey("${song.title} ${song.artist} ${song.album}")
        words.all { it in haystack }
    }
}
