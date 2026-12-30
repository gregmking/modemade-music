package com.gregmking.modemade.music.library

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** A Liked songs file goes into the likes; every other file still makes a playlist. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class LikedSongsImportTest {
    /** Serves files from the cache folder under their own names, as the system's file picker does. */
    class Files : ContentProvider() {
        private fun file(uri: Uri) = File(requireNotNull(context).cacheDir, requireNotNull(uri.lastPathSegment))
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?) =
            MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf(file(uri).name)) }
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: MusicDatabase
    private lateinit var repo: UserDataRepository
    private lateinit var importer: PlaylistImporter

    @Before
    fun setUp() {
        Robolectric.buildContentProvider(Files::class.java).create("test.files")
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).allowMainThreadQueries().build()
        repo = UserDataRepository(db)
        importer = PlaylistImporter(context, db, repo)
        runBlocking { db.songs().upsertAll((1L..3L).map(::song)) }
    }

    @After
    fun tearDown() = db.close()

    private fun song(id: Long) = SongEntity(
        id = id, uri = "content://media/external_primary/audio/media/$id", folderKey = "Music", relativePath = "Music/",
        fileName = "$id.flac", dateModified = 0, size = 0, mime = null, title = "Song $id", sortTitle = "song $id",
        artist = "Band", album = "Album", albumArtistTag = null, trackNo = null, discNo = null, year = null, durationMs = 1000,
    )

    private fun import(name: String, vararg songs: String): ImportResult? = runBlocking {
        File(context.cacheDir, name).writeText("#EXTM3U\n" + songs.joinToString("") { "#EXTINF:1,Band\n/storage/emulated/0/Music/$it\n" })
        importer.import(Uri.Builder().scheme("content").authority("test.files").appendPath(name).build())
    }

    private fun liked() = runBlocking { repo.songs(SmartList.Liked).first().map { it.id } }
    private fun playlists() = runBlocking { repo.playlists.first().map { it.playlist.name } }

    @Test
    fun likedSongsFileAddsToTheLikes() {
        val result = import("Liked songs (1).m3u8", "2.flac", "gone.flac", "3.flac")

        assertEquals(ImportResult(SmartList.Liked.id, "Liked songs", 2, 3), result)
        assertEquals(listOf(2L, 3L), liked())
        assertEquals(emptyList<String>(), playlists())
    }

    @Test
    fun aSecondExtensionDoesNotHideTheName() {
        assertEquals(SmartList.Liked.id, import("Liked songs.m3u8.m3u", "1.flac")?.playlistId)
        assertEquals("Road trip", import("Road trip.m3u8.m3u", "1.flac")?.name)
        assertEquals(listOf(1L), liked())
        assertEquals(listOf("Road trip"), playlists())
    }

    @Test
    fun likedSongsFileWithNothingFoundChangesNothing() {
        assertNull(import("Liked songs.m3u8", "gone.flac")?.playlistId)
        assertEquals(emptyList<Long>(), liked())
        assertEquals(emptyList<String>(), playlists())
    }

    @Test
    fun anyOtherFileMakesAPlaylist() {
        val result = import("Road trip.m3u8", "1.flac")

        assertTrue(requireNotNull(result?.playlistId) > 0)
        assertEquals(listOf("Road trip"), playlists())
        assertEquals(emptyList<Long>(), liked())
    }

    @Test
    fun onlyTheWholeNameCounts() {
        fun match(name: String) = PlaylistImporter.isLikedSongs(name, "Liked songs")
        assertTrue(match("Liked songs"))
        assertTrue(match("Liked Songs (12)"))
        assertFalse(match("Liked songs by Band"))
        assertFalse(match("My liked songs"))
        assertFalse(match("Liked songs (live)"))
        assertFalse(match("Liked songs (2024)"))
    }
}
