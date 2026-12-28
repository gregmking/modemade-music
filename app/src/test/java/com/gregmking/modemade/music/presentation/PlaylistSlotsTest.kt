package com.gregmking.modemade.music.presentation

import com.gregmking.modemade.music.library.db.PlaylistTrack
import com.gregmking.modemade.music.library.db.SongEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistSlotsTest {
    private fun song(id: Long) = SongEntity(
        id = id, uri = "content://media/$id", folderKey = "Music", relativePath = "Music/", fileName = "$id.flac",
        dateModified = 0, size = 0, mime = null, title = "Track $id", sortTitle = "track $id", artist = "Example artist",
        album = "Example album", albumArtistTag = null, trackNo = null, discNo = null, year = null, durationMs = 60_000,
    )
    private fun track(song: SongEntity) = MusicTrackUi(song.id, song.title, song.artist, song.album,
        song.albumId, song.artistId, song.durationMs, song.uri, null, null, null, null)

    @Test fun preservesDuplicateVisibleSlotsAroundUnresolvedTrack() {
        val a = song(1)
        val hidden = song(2)
        val b = song(3)
        val slots = listOf(PlaylistTrack(a, 0), PlaylistTrack(hidden, 1), PlaylistTrack(a, 2), PlaylistTrack(b, 3))
        val shown = playlistEntries(slots, listOf(a, b).associate { it.id to track(it) })
        assertEquals(listOf(0, 2, 3), shown.map { it.position })
        assertEquals(listOf(1L, 1L, 3L), shown.map { it.track.id })
    }
}
