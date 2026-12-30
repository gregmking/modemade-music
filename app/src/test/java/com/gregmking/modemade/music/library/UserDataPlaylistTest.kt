package com.gregmking.modemade.music.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.music.library.db.MusicDatabase
import com.gregmking.modemade.music.library.db.SongEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Verifies UserDataRepository playlist reorder/remove return values and busy-set cleanup. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class UserDataPlaylistTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: MusicDatabase
    private lateinit var repo: UserDataRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).allowMainThreadQueries().build()
        repo = UserDataRepository(db)
    }

    @After
    fun tearDown() = db.close()

    private fun song(id: Long) = SongEntity(
        id = id, uri = "content://media/$id", folderKey = "Music", relativePath = "Music/", fileName = "$id.flac",
        dateModified = 0, size = 0, mime = null, title = "Song $id", sortTitle = "song $id", artist = "Band",
        album = "Album", albumArtistTag = null, trackNo = null, discNo = null, year = null, durationMs = 1000,
    )

    @Test
    fun reorderPlaylist_reportsWhetherOrderChanged_andReleasesEditingLock() = runBlocking {
        db.songs().upsertAll(listOf(song(1), song(2), song(3)))
        val id = repo.createPlaylist("Mix", listOf(1L, 2L, 3L))

        assertFalse(repo.reorderPlaylist(id, listOf(0, 1, 2)))
        assertFalse(repo.reorderPlaylist(id, listOf(0, 99)))
        assertTrue(repo.reorderPlaylist(id, listOf(2, 0, 1)))
        assertEquals(listOf(3L, 1L, 2L), repo.tracks(id).first().map { it.song.id })
        assertTrue(repo.editingPlaylists.value.isEmpty())
    }

    @Test
    fun removeFromPlaylist_returnsRemovedIdOrNull_andReleasesEditingLock() = runBlocking {
        db.songs().upsertAll(listOf(song(1), song(2)))
        val id = repo.createPlaylist("Mix", listOf(1L, 2L))

        assertEquals(1L, repo.removeFromPlaylist(id, 0))
        assertEquals(listOf(2L), repo.tracks(id).first().map { it.song.id })
        assertNull(repo.removeFromPlaylist(id, 5))
        assertTrue(repo.editingPlaylists.value.isEmpty())
    }

    @Test fun staleSlotSnapshotsCannotRemoveMoveOrUndoDifferentEntries() = runBlocking {
        db.songs().upsertAll(listOf(song(1), song(2), song(3)))
        // ID 99 is an unresolved/hidden slot; duplicate ID 2 is intentionally retained.
        val id = repo.createPlaylist("Mix", listOf(1L, 99L, 2L, 2L, 3L))
        val original = repo.slotIds(id).first()
        assertEquals(listOf(1L, 99L, 2L, 2L, 3L), original)
        assertEquals(1L, repo.removeFromPlaylist(id, 0, original))
        assertNull(repo.removeFromPlaylist(id, 2, original))
        assertFalse(repo.reorderPlaylist(id, listOf(4, 2), original))
        val postRemoval = original.drop(1)
        assertEquals(postRemoval, repo.slotIds(id).first())
        assertTrue(repo.reorderPlaylist(id, listOf(3, 1), postRemoval))
        assertFalse(repo.insertIntoPlaylist(id, 0, 1L, postRemoval))
        assertEquals(listOf(99L, 3L, 2L, 2L), repo.slotIds(id).first())
        val latest = repo.slotIds(id).first()
        assertTrue(repo.insertIntoPlaylist(id, 0, 1L, latest))
        assertEquals(listOf(1L, 99L, 3L, 2L, 2L), repo.slotIds(id).first())
    }

    @Test
    fun addLikes_keepsTheGivenOrder_belowLikesAlreadyHere() = runBlocking {
        db.songs().upsertAll((1L..5L).map(::song))
        repo.setLiked(3, true)

        repo.addLikes(listOf(5L, 3L, 1L, 5L, 2L))
        assertEquals(listOf(3L, 5L, 1L, 2L), repo.songs(SmartList.Liked).first().map { it.id })

        repo.addLikes(listOf(2L, 1L, 5L, 3L))
        assertEquals(listOf(3L, 5L, 1L, 2L), repo.songs(SmartList.Liked).first().map { it.id })
        repo.setLiked(4, true)
        assertEquals(4L, repo.songs(SmartList.Liked).first().first().id)
    }
}
