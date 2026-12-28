package com.gregmking.modemade.music.library.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An album's songs from the database come in the same order Sorting.kt gives them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class AlbumOrderTest {
    private fun song(id: Long, disc: Int?, track: Int?, title: String) = SongEntity(
        id = id, uri = "", folderKey = "Music", relativePath = "Music/", fileName = "$id.flac", dateModified = 0,
        size = 0, mime = null, title = title, sortTitle = title.lowercase(), artist = "a", album = "b",
        albumArtistTag = null, trackNo = track, discNo = disc, year = null, durationMs = 0, albumId = 9,
    )

    @Test
    fun untaggedTracksGoLast_andNoDiscCountsAsDiscOne() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), MusicDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.songs().upsertAll(
                listOf(
                    song(1, disc = null, track = null, title = "Bonus"),
                    song(2, disc = 2, track = 1, title = "Second disc"),
                    song(3, disc = null, track = 2, title = "Two"),
                    song(4, disc = 1, track = 1, title = "One"),
                ),
            )
            assertEquals(listOf("One", "Two", "Bonus", "Second disc"), db.songs().forAlbum(9).map { it.title })
        } finally {
            db.close()
        }
    }

    @Test fun detailProjectionMatchesAuthoritativeQueueOrderWithDuplicateAndMissingTrackNumbers() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), MusicDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            db.albums().upsertAll(listOf(
                AlbumEntity(9, "Album", "album", 7, "Artist", 2020, 3, 0, null, null),
                AlbumEntity(10, "Album", "album", 7, "Artist", 2020, 1, 0, null, null),
            ))
            db.songs().upsertAll(listOf(
                song(5, 1, null, "Bonus").copy(artistId = 7),
                song(1, 1, 1, "Zulu").copy(artistId = 7),
                song(4, 1, 1, "Alpha").copy(artistId = 7),
                song(2, 1, 1, "Other Album").copy(artistId = 7, albumId = 10),
            ))
            val projection = db.songs().observeDetailOrder().first()
            assertEquals(listOf(4L, 1L, 5L), db.songs().forAlbum(9).map { it.id })
            assertEquals(listOf(4L, 1L, 5L, 2L), db.songs().observeForArtist(7).first().map { it.id })
            assertEquals(db.songs().forAlbum(9).map { it.id }, projection.filter { it.albumId == 9L }.map { it.id })
            assertEquals(db.songs().observeForArtist(7).first().map { it.id }, projection.filter { it.artistId == 7L }.map { it.id })
        } finally { db.close() }
    }
}
