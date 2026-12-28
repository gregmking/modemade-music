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
import com.gregmking.modemade.music.library.db.MusicDatabase
import com.gregmking.modemade.music.library.db.PlayEntity
import com.gregmking.modemade.music.library.db.PlaylistEntity
import com.gregmking.modemade.music.library.db.PlaylistSongEntity
import com.gregmking.modemade.music.library.model.SongKeys
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Full scan pipeline through a synthetic MediaStore provider; no actual media files. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class VolumeRelinkScanTest {
    data class Row(val id: Long, val volume: String?, val title: String)
    class Media : ContentProvider() {
        companion object { var rows: List<Row> = emptyList() }
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
            val cols = projection ?: emptyArray()
            return MatrixCursor(cols).apply {
                for (row in rows) addRow(Array<Any?>(cols.size) { i ->
                    when (cols[i]) {
                        MediaStore.Audio.Media._ID -> row.id
                        MediaStore.Audio.Media.RELATIVE_PATH -> "Music/"
                        MediaStore.Audio.Media.DISPLAY_NAME -> "Same.flac"
                        MediaStore.Audio.Media.SIZE -> 1_024L
                        MediaStore.Audio.Media.DATE_MODIFIED -> 100L
                        MediaStore.Audio.Media.DATE_ADDED -> 100L
                        MediaStore.Audio.Media.DURATION -> 180_000L
                        MediaStore.Audio.Media.TITLE -> row.title
                        MediaStore.Audio.Media.ARTIST -> "Synthetic artist"
                        MediaStore.Audio.Media.ALBUM -> "Synthetic album"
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

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: MusicDatabase
    private val primary = Row(1L, "external_primary", "Primary recording")
    private val card = Row(2L, "abcd-1234", "Card recording")

    private fun scanner() = LibraryScanner(db, MediaStoreSource(context.contentResolver), TagReader(context),
        ArtworkStore(context, context.contentResolver), PendingFolderChoices.None, MediaIndex.Stable)

    @Before fun setUp() {
        Media.rows = listOf(primary, card)
        Robolectric.setupContentProvider(Media::class.java, MediaStore.AUTHORITY)
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).allowMainThreadQueries().build()
    }
    @After fun tearDown() { db.close(); Media.rows = emptyList() }

    @Test fun firstScanUpgradesOldKeysBeforeRemovingCardAndReplugRelinksOnlyItsOwnFile() = runBlocking {
        scanner().scan()
        val user = db.userData()
        assertEquals(setOf(1L, 2L), db.songs().getAll().map { it.id }.toSet())
        // Old install keys held no physical volume. Both songs are still present on disk in Room.
        user.upsertKeys(user.allKeys().map { it.copy(pathKey = SongKeys.unqualified(it.pathKey), tagKey = SongKeys.unqualified(it.tagKey)) })
        user.like(LikedEntity(2L, 1L))
        user.insertPlay(PlayEntity(songId = 2L, playedAt = 1L))
        val playlist = user.insertPlaylist(PlaylistEntity(name = "Card", createdAt = 1, updatedAt = 1))
        user.insertPlaylistSongs(listOf(PlaylistSongEntity(playlist, 0, 2L)))
        val scanner = scanner() // new process/instance after key format update
        Media.rows = listOf(primary)
        scanner.scan()
        assertEquals(listOf(1L), db.songs().getAll().map { it.id })
        assertEquals(listOf(2L), user.likedIds())
        assertEquals(listOf(2L), user.playlistSongIds(playlist))
        assertEquals(listOf(2L), user.allPlays().map { it.songId })
        assertEquals("abcd-1234", SongKeys.volumeOf(user.orphanKeys().single().pathKey))

        Media.rows = listOf(primary, card.copy(id = 23L))
        scanner.scan()
        assertEquals(setOf(1L, 23L), db.songs().getAll().map { it.id }.toSet())
        assertEquals(listOf(23L), user.likedIds())
        assertEquals(listOf(23L), user.playlistSongIds(playlist))
        assertEquals(listOf(23L), user.allPlays().map { it.songId })
    }

    @Test fun uriOnlyVolumeUpgradeAndTemporaryMergedAliasKeepPhysicalIdentity() = runBlocking {
        Media.rows = listOf(primary, card.copy(volume = null))
        val scanner = scanner()
        scanner.scan()
        val user = db.userData()
        assertNull(SongKeys.volumeOf(user.allKeys().single { it.songId == 2L }.pathKey))
        Media.rows = listOf(primary, card)
        scanner.scan() // only URI changed, tags and timestamps untouched
        assertEquals("abcd-1234", SongKeys.volumeOf(user.allKeys().single { it.songId == 2L }.pathKey))
        Media.rows = listOf(primary, card.copy(volume = null))
        scanner.scan()
        assertEquals("abcd-1234", SongKeys.volumeOf(user.allKeys().single { it.songId == 2L }.pathKey))
    }
}
