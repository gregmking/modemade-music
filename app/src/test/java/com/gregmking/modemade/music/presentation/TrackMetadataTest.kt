package com.gregmking.modemade.music.presentation

import com.gregmking.modemade.music.library.db.SongEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackMetadataTest {
    private val row = SongEntity(
        id = 1, uri = "content://media/external_primary/audio/media/1", folderKey = "Music",
        relativePath = "Music/", fileName = "track.flac", dateModified = 222L,
        dateAdded = 111L, size = 123, mime = "audio/flac", title = "Track",
        sortTitle = "track", artist = "Track artist", album = "Collection",
        albumArtistTag = "Tagged album artist", trackNo = 3, discNo = 2, year = 2020, durationMs = 90_000,
    )
    private val track = MusicTrackUi(1, "Track", "Track artist", "Collection", 2, 3, 90_000,
        row.uri, null, null, 3, 2, albumArtist = "Grouped album artist")

    @Test fun explicitTagsAndAddedDateRemainDistinctFromGroupingAndModification() {
        val info = presentTrackMetadata(row, track, 48_000, 24, 500_000)
        assertEquals("Tagged album artist", info.albumArtistTag)
        assertEquals("Grouped album artist", info.track.albumArtist)
        assertEquals(3, info.trackNo)
        assertEquals(2, info.discNo)
        assertEquals(111L, info.addedSeconds)
        assertEquals(222L, info.modifiedSeconds)
    }

    @Test fun missingTagsAreNotInvented() {
        val info = presentTrackMetadata(row.copy(albumArtistTag = null, trackNo = null, discNo = null, dateAdded = 0), track, null, null, null)
        assertNull(info.albumArtistTag)
        assertNull(info.trackNo)
        assertNull(info.discNo)
        assertNull(info.addedSeconds)
    }
}
