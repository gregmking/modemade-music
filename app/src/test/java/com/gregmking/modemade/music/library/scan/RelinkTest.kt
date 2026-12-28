package com.gregmking.modemade.music.library.scan

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.music.library.db.LikedEntity
import com.gregmking.modemade.music.library.db.PlayEntity
import com.gregmking.modemade.music.library.db.PlaylistEntity
import com.gregmking.modemade.music.library.db.PlaylistSongEntity
import com.gregmking.modemade.music.library.db.MusicDatabase
import com.gregmking.modemade.music.library.db.SongEntity
import com.gregmking.modemade.music.library.db.SongKeyEntity
import com.gregmking.modemade.music.library.model.SongKeys
import com.gregmking.modemade.music.library.model.TagNormalizer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Likes, plays and playlist places follow a song that MediaStore gives a new id. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class RelinkTest {
    private lateinit var db: MusicDatabase
    private var playlist = 0L

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), MusicDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        playlist = db.userData().insertPlaylist(PlaylistEntity(name = "Mix", createdAt = 0, updatedAt = 0))
    }

    @After
    fun tearDown() = db.close()

    private fun song(id: Long, file: String, title: String = "Lanternlight", path: String = "Music/Juniper Vale/Field Notes/") = SongEntity(
        id = id, uri = "content://media/external_primary/audio/media/$id", folderKey = "Music", relativePath = path,
        fileName = file, dateModified = 0, size = 0, mime = null, title = title, sortTitle = TagNormalizer.sortKey(title),
        artist = "Juniper Vale", album = "Field Notes", albumArtistTag = null, trackNo = 1, discNo = null, year = null,
        durationMs = 252_000,
    )

    private fun key(s: SongEntity, legacy: Boolean = false) = SongKeyEntity(
        s.id,
        SongKeys.path(s.relativePath, s.fileName, s.uri.takeUnless { legacy }),
        SongKeys.tags(s.relativePath, s.title, s.artist, s.album, s.durationMs, s.uri.takeUnless { legacy }),
    )

    /** [old] was in the library, liked, played and in the playlist; now only [now] is. */
    private fun scanned(old: SongEntity, vararg now: SongEntity) = runBlocking {
        val user = db.userData()
        user.upsertKeys(listOf(key(old)))
        user.like(LikedEntity(old.id, likedAt = 1))
        user.insertPlay(PlayEntity(songId = old.id, playedAt = 1))
        user.insertPlaylistSongs(listOf(PlaylistSongEntity(playlist, 0, old.id)))
        db.songs().upsertAll(now.toList())
        user.upsertKeys(now.map { key(it) })
        relinkSongs(db)
    }

    private fun liked() = runBlocking { db.userData().observeLikedIds().first() }
    private fun inPlaylist() = runBlocking { db.userData().playlistSongIds(playlist) }

    @Test
    fun sameFile_newId_keepsLikePlaysAndPlaylist() {
        scanned(song(1, "01 Lanternlight.flac"), song(2, "01 Lanternlight.flac"))
        assertEquals(listOf(2L), liked())
        assertEquals(listOf(2L), inPlaylist())
        assertEquals(listOf(2L), runBlocking { db.userData().observeRecentlyPlayed(10).first().map { it.id } })
    }

    @Test
    fun renamedInItsFolder_followsByTags() {
        scanned(song(1, "01 Lanternlight.flac"), song(2, "Lanternlight.flac"))
        assertEquals(listOf(2L), liked())
    }

    @Test
    fun sameSongInAnotherFolder_isNotTakenOver() {
        // A copy elsewhere (or the original on a card that's out for now): the like waits.
        scanned(song(1, "01 Lanternlight.flac"), song(2, "01 Lanternlight.flac", path = "Download/"))
        assertEquals(listOf(1L), liked())
        assertEquals(listOf(1L), inPlaylist())
    }

    @Test
    fun twoCandidates_neitherIsChosen() {
        scanned(
            song(1, "01 Lanternlight.flac"),
            song(2, "Lanternlight.flac"),
            song(3, "Lanternlight (1).flac"),
        )
        assertEquals(listOf(1L), liked())
    }

    @Test
    fun newIdAlreadyLiked_oldLikeJustGoes() = runBlocking {
        db.userData().like(LikedEntity(2, likedAt = 5))
        scanned(song(1, "01 Lanternlight.flac"), song(2, "01 Lanternlight.flac"))
        assertEquals(listOf(2L), liked())
    }

    @Test
    fun removingCardWithSameRelativePath_doesNotTransferUserDataToPrimary() = runBlocking {
        val primary = song(1, "Track.flac", title = "Primary recording")
        val sd = song(2, "Track.flac", title = "Card recording").copy(uri = "content://media/ABCD-1234/audio/media/2")
        val user = db.userData()
        db.songs().upsertAll(listOf(primary, sd))
        // Simulate an installed older database: both active keys were relative paths only.
        user.upsertKeys(listOf(key(primary, legacy = true), key(sd, legacy = true)))
        user.like(LikedEntity(sd.id, 1))
        user.insertPlay(PlayEntity(songId = sd.id, playedAt = 1))
        user.insertPlaylistSongs(listOf(PlaylistSongEntity(playlist, 0, sd.id)))
        upgradeLiveSongKeys(db)
        assertEquals("abcd-1234", SongKeys.volumeOf(user.allKeys().single { it.songId == sd.id }.pathKey))
        db.songs().deleteByIds(listOf(sd.id))
        relinkSongs(db)
        assertEquals(listOf(sd.id), user.likedIds())
        assertEquals(listOf(sd.id), user.playlistSongIds(playlist))
        assertEquals(listOf(sd.id), user.allPlays().map { it.songId })
        // The card's original recording returns under a new MediaStore id.
        val returned = sd.copy(id = 23, uri = "content://media/abcd-1234/audio/media/23")
        db.songs().upsertAll(listOf(returned))
        user.upsertKeys(listOf(key(returned)))
        relinkSongs(db)
        assertEquals(listOf(23L), user.likedIds())
        assertEquals(listOf(23L), user.playlistSongIds(playlist))
        assertEquals(listOf(23L), user.allPlays().map { it.songId })
    }

    @Test fun identicalTagsOnOtherVolume_doNotStealKnownCardIdentity() {
        val sd = song(1, "Track.flac").copy(uri = "content://media/abcd-1234/audio/media/1")
        scanned(sd, song(2, "Track.flac"), song(3, "Renamed.flac"))
        assertEquals(listOf(1L), liked())
        assertEquals(listOf(1L), inPlaylist())
    }

    @Test fun trueRenameOnSameCardFollowsItsTags() {
        val sd = song(1, "Track.flac").copy(uri = "content://media/abcd-1234/audio/media/1")
        val now = song(2, "Renamed.flac").copy(uri = "content://media/ABCD-1234/audio/media/2")
        scanned(sd, now, song(3, "Track.flac"))
        assertEquals(listOf(2L), liked())
    }

    @Test fun legacyUnknownVolumeWithConflictingMetadataRemainsUnresolved() = runBlocking {
        val old = song(1, "Track.flac", title = "Card recording")
        val primary = song(2, "Track.flac", title = "Primary recording")
        val user = db.userData()
        user.upsertKeys(listOf(key(old, legacy = true), key(primary)))
        user.like(LikedEntity(old.id, 1))
        db.songs().upsertAll(listOf(primary))
        relinkSongs(db)
        assertEquals(listOf(old.id), user.likedIds())
    }

    @Test fun legacyUnknownVolumeWithTwoExactMatchesRemainsUnresolved() = runBlocking {
        val old = song(1, "Track.flac")
        val primary = song(2, "Track.flac")
        val sd = song(3, "Track.flac").copy(uri = "content://media/abcd-1234/audio/media/3")
        val user = db.userData()
        user.upsertKeys(listOf(key(old, legacy = true), key(primary), key(sd)))
        user.like(LikedEntity(old.id, 1))
        db.songs().upsertAll(listOf(primary, sd))
        relinkSongs(db)
        assertEquals(listOf(old.id), user.likedIds())
    }

    @Test fun legacyPathOnlyDoesNotGuessAcrossVolumes() = runBlocking {
        val old = song(1, "Track.flac")
        val candidate = song(2, "Track.flac")
        val user = db.userData()
        user.upsertKeys(listOf(key(old, legacy = true).copy(tagKey = ""), key(candidate)))
        user.like(LikedEntity(old.id, 1))
        db.songs().upsertAll(listOf(candidate))
        relinkSongs(db)
        assertEquals(listOf(old.id), user.likedIds())
    }

    @Test fun genericExternalAliasDoesNotEraseKnownVolume() = runBlocking {
        val sd = song(1, "Track.flac").copy(uri = "content://media/abcd-1234/audio/media/1")
        db.songs().upsertAll(listOf(sd))
        db.userData().upsertKeys(listOf(key(sd)))
        val generic = sd.copy(uri = "content://media/external/audio/media/1")
        db.songs().upsertAll(listOf(generic))
        upgradeLiveSongKeys(db)
        assertEquals("abcd-1234", SongKeys.volumeOf(db.userData().allKeys().single().pathKey))
    }
}
