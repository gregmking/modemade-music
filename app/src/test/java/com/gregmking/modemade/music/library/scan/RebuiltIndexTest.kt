package com.gregmking.modemade.music.library.scan

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.music.library.db.LikedEntity
import com.gregmking.modemade.music.library.db.PlayEntity
import com.gregmking.modemade.music.library.db.PlaylistEntity
import com.gregmking.modemade.music.library.db.PlaylistSongEntity
import com.gregmking.modemade.music.library.db.MusicDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Likes, plays and playlists stay with their songs when Android rebuilds its index and reuses ids. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class RebuiltIndexTest {
    data class Row(val id: Long, val volume: String, val file: String, val title: String)

    class Media : ContentProvider() {
        companion object {
            var rows: List<Row> = emptyList()
            var onQuery: () -> Unit = {}
        }
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
            onQuery()
            val cols = projection ?: emptyArray()
            return MatrixCursor(cols).apply {
                for (row in rows) addRow(Array<Any?>(cols.size) { i ->
                    when (cols[i]) {
                        MediaStore.Audio.Media._ID -> row.id
                        MediaStore.Audio.Media.RELATIVE_PATH -> "Music/"
                        MediaStore.Audio.Media.DISPLAY_NAME -> row.file
                        MediaStore.Audio.Media.SIZE -> 1_024L
                        MediaStore.Audio.Media.DATE_MODIFIED, MediaStore.Audio.Media.DATE_ADDED -> 100L
                        MediaStore.Audio.Media.DURATION -> 180_000L
                        MediaStore.Audio.Media.TITLE -> row.title
                        MediaStore.Audio.Media.ARTIST -> "Artist"
                        MediaStore.Audio.Media.ALBUM -> "Album"
                        MediaStore.Audio.Media.MIME_TYPE -> "audio/flac"
                        MediaStore.Audio.Media.VOLUME_NAME -> row.volume
                        else -> null
                    }
                })
            }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    }

    private class Index : MediaIndex {
        var now = "one"
        var scanned: String? = null
        override fun version(): String? = now
        override fun scannedVersion() = scanned
        override fun setScannedVersion(version: String) { scanned = version }
        var volumes: Set<String>? = null
        override fun expectedVolumes() = volumes
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val index = Index()
    private lateinit var db: MusicDatabase
    private lateinit var scanner: LibraryScanner
    private var playlist = 0L

    private fun scanner() = LibraryScanner(db, MediaStoreSource(context.contentResolver), TagReader(context),
        ArtworkStore(context, context.contentResolver), PendingFolderChoices.None, index)

    @Before fun setUp() {
        Robolectric.setupContentProvider(Media::class.java, MediaStore.AUTHORITY)
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).allowMainThreadQueries().build()
        scanner = scanner()
        playlist = runBlocking { db.userData().insertPlaylist(PlaylistEntity(name = "Mix", createdAt = 1, updatedAt = 1)) }
    }

    @After fun tearDown() {
        db.close()
        Media.rows = emptyList()
        Media.onQuery = {}
    }

    private val alpha = Row(1, "external_primary", "a.flac", "Alpha")
    private val beta = Row(2, "external_primary", "b.flac", "Beta")

    private suspend fun scan(vararg rows: Row) {
        Media.rows = rows.toList()
        scanner.scan()
    }

    private suspend fun name(id: Long) = with(db.userData()) {
        like(LikedEntity(id, 1))
        insertPlay(PlayEntity(songId = id, playedAt = 1))
        insertPlaylistSongs(listOf(PlaylistSongEntity(playlist, 0, id)))
    }

    private suspend fun named() = with(db.userData()) {
        listOf(likedIds(), allPlays().map { it.songId }, playlistSongIds(playlist)).map { it.single() }.distinct().single()
    }

    private suspend fun assertNamed(why: String, id: Long) = assertEquals(why, id, named())

    @Test fun idsSwappedByARebuildFollowTheFiles() = runBlocking {
        scan(alpha, beta)
        name(1)
        index.now = "two"
        scan(alpha.copy(id = 2), beta.copy(id = 1))
        assertNamed("Alpha is now 2", 2)
        assertEquals("two", index.scanned)
        assertEquals("Alpha", db.songs().getAll().single { it.id == 2L }.title)
    }

    @Test fun aSongMissingAtTheRebuildNeverLendsItsLikeToTheIdsNewOwner() = runBlocking {
        scan(alpha, beta)
        name(1)
        index.now = "two"
        scan(beta.copy(id = 1))
        assertTrue("kept apart: ${named()}", named() < 0)
        // The file turns up later, under any id.
        scan(beta.copy(id = 1), alpha.copy(id = 7))
        assertNamed("Alpha came back", 7)
    }

    @Test fun aSongAlreadyGoneBeforeTheRebuildIsProtectedToo() = runBlocking {
        scan(alpha, beta)
        name(1)
        scan(beta)
        assertNamed("waiting", 1)
        index.now = "two"
        scan(beta, Row(1, "external_primary", "c.flac", "Gamma"))
        assertTrue(named() < 0)
        scan(beta, Row(1, "external_primary", "c.flac", "Gamma"), alpha.copy(id = 9))
        assertNamed("Alpha came back", 9)
    }

    @Test fun aNewVersionWithTheSameIdsChangesNothing() = runBlocking {
        scan(alpha, beta)
        name(1)
        index.now = "two"
        scan(alpha, beta)
        assertNamed("same file, same id", 1)
        assertEquals("two", index.scanned)
    }

    @Test fun aRenameAndRetagWithoutARebuildStillKeepsTheId() = runBlocking {
        scan(alpha, beta)
        name(1)
        scan(alpha.copy(file = "renamed.flac", title = "Retitled"), beta)
        assertNamed("the same MediaStore row", 1)
    }

    @Test fun aRebuildDuringTheQueryIsReadAgain() = runBlocking {
        scan(alpha, beta)
        name(1)
        var first = true
        Media.onQuery = {
            if (first) {
                first = false
                index.now = "two"
                Media.rows = listOf(alpha.copy(id = 2), beta.copy(id = 1))
            }
        }
        scan(alpha, beta)
        assertNamed("Alpha is now 2", 2)
    }

    @Test fun musicMovedToANewCardFollowsOnceTheOldCardIsGoneForGood() = runBlocking {
        val card = Row(1, "aaaa-1111", "a.flac", "Alpha")
        scan(card)
        name(1)
        index.volumes = setOf("external_primary", "aaaa-1111", "bbbb-2222")
        val moved = Row(2, "bbbb-2222", "a.flac", "Alpha")
        scan(moved)
        assertNamed("the old card may come back", 1)
        index.volumes = setOf("external_primary", "bbbb-2222")
        scanner = scanner()
        scan(moved)
        assertNamed("the old card is gone", 2)
    }

    @Test fun aDifferentRecordingOrTwoCopiesOnOtherVolumesAreNeverChosen() = runBlocking {
        scan(Row(1, "aaaa-1111", "a.flac", "Alpha"))
        name(1)
        index.volumes = setOf("external_primary", "bbbb-2222")
        scan(Row(2, "bbbb-2222", "a.flac", "Another recording"))
        assertNamed("other tags", 1)
        scan(Row(3, "bbbb-2222", "a.flac", "Alpha"), Row(4, "external_primary", "a.flac", "Alpha"))
        assertNamed("two copies", 1)
    }
}
