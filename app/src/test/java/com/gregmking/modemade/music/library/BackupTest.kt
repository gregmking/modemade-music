package com.gregmking.modemade.music.library

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.music.settings.ThemeMode
import com.gregmking.modemade.music.library.db.FolderEntity
import com.gregmking.modemade.music.library.db.LikedEntity
import com.gregmking.modemade.music.library.db.PlayEntity
import com.gregmking.modemade.music.library.db.PlaylistEntity
import com.gregmking.modemade.music.library.db.PlaylistSongEntity
import com.gregmking.modemade.music.library.db.MusicDatabase
import com.gregmking.modemade.music.library.db.SongEntity
import com.gregmking.modemade.music.library.db.SongKeyEntity
import com.gregmking.modemade.music.library.model.SongKeys
import com.gregmking.modemade.music.library.scan.relinkSongs
import com.gregmking.modemade.music.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class BackupTest {
    @get:Rule val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val opened = mutableListOf<MusicDatabase>()

    @After fun tearDown() {
        opened.forEach { it.close() }
        scope.cancel()
        copy.delete()
        mark.delete()
    }

    /** One phone: its database, settings and backup. */
    private inner class Phone(name: String) {
        val db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).allowMainThreadQueries().build()
            .also(opened::add)
        private val choices = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "$name-settings.preferences_pb") }
        val device = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "$name-device.preferences_pb") }
        val settings = SettingsRepository(choices, device)
        val backup = Backup(context, db, ListeningHistory(db), settings)

        /** Adds songs as a scan would: the rows and the keys to find them again. */
        suspend fun scan(vararg songs: SongEntity) {
            db.songs().upsertAll(songs.toList())
            db.userData().upsertKeys(
                songs.map {
                    SongKeyEntity(
                        it.id, SongKeys.path(it.relativePath, it.fileName, it.uri),
                        SongKeys.tags(it.relativePath, it.title, it.artist, it.album, it.durationMs, it.uri),
                    )
                },
            )
            relinkSongs(db)
        }
    }

    private fun song(id: Long, file: String, title: String, folder: String = "Music/Paper Lanterns/", durationMs: Long = 200_000) = SongEntity(
        id = id, uri = "content://media/$id", folderKey = "Music", relativePath = folder, fileName = file,
        dateModified = 0, size = 0, mime = null, title = title, sortTitle = title.lowercase(), artist = "Juniper Vale",
        album = "Paper Lanterns", albumArtistTag = null, trackNo = null, discNo = null, year = null, durationMs = durationMs,
    )

    private fun roundTrip(b: BackupContents): BackupContents {
        val out = ByteArrayOutputStream()
        BackupFile.write(out, b)
        return BackupFile.read(ByteArrayInputStream(out.toByteArray()))
    }

    @Test fun aFileReadsBackAsItWasWritten() {
        val song = SongRef("music/a.flac", "Lanternlight", "Juniper Vale", "Paper Lanterns", 200_000)
        val b = BackupContents(
            createdAt = 99,
            settings = mapOf("theme" to "Dark", "crossfade_seconds" to 6L, "normalize_volume" to true),
            folders = listOf(FolderChoice("Music", true), FolderChoice("Podcasts", false)),
            likes = listOf(LikeEntry(5, song), LikeEntry(6, SongRef("music/gone.mp3", null, null, null, null))),
            playlists = listOf(PlaylistBackup("Evening", 1, 2, listOf(song, song)), PlaylistBackup("Empty", 3, 3, emptyList())),
            plays = listOf(HistoryEntry(7, 60_000, "Lanternlight", "Juniper Vale", "Juniper Vale", "Paper Lanterns", 200_000, "music/a.flac")),
        )
        assertEquals(b, roundTrip(b))
    }

    @Test fun anotherJsonFileIsNotABackup() {
        val raw = """{"format":"other","version":1,"plays":[]}""".toByteArray()
        assertTrue(runCatching { BackupFile.read(ByteArrayInputStream(raw)) }.isFailure)
    }

    @Test fun aNewPhoneGetsItAllBack_andSongsCopiedLaterFindTheirPlaces() = runBlocking {
        val old = Phone("old")
        old.scan(song(1, "a.flac", "Lanternlight"), song(2, "b.flac", "Moth"), song(3, "c.flac", "Tidewater"))
        old.db.userData().like(LikedEntity(1, 100))
        old.db.userData().like(LikedEntity(3, 300))
        old.db.userData().insertPlay(PlayEntity(songId = 2, playedAt = 50, msPlayed = 60_000, title = "Moth", artist = "Juniper Vale", album = "Paper Lanterns"))
        val evening = old.db.userData().insertPlaylist(com.gregmking.modemade.music.library.db.PlaylistEntity(name = "Evening", createdAt = 10, updatedAt = 20))
        old.db.userData().insertPlaylistSongs(listOf(3L, 1L).mapIndexed { i, id -> com.gregmking.modemade.music.library.db.PlaylistSongEntity(evening, i, id) })
        old.settings.setThemeMode(ThemeMode.Dark)
        old.settings.setCrossfadeSeconds(6)
        val file = roundTrip(old.backup.collect())

        // The new phone has two of the songs so far, under new ids; Tidewater isn't copied yet.
        val new = Phone("new")
        new.scan(song(71, "a.flac", "Lanternlight"), song(72, "b.flac", "Moth"))
        val restored = new.backup.restore(file)
        assertEquals(RestoreResult(likes = 2, playlists = 1, plays = 1, settings = true, folderChanges = emptyList()), restored)
        assertEquals(listOf(71L), new.db.userData().observeLikedSongs().first().map { it.id })
        assertEquals(ThemeMode.Dark, new.settings.themeMode.first())
        assertEquals(6, new.settings.crossfadeSeconds.first())
        assertEquals(listOf(72L), new.db.userData().allPlays().map { it.songId })

        // Once Tidewater is copied over, the next scan moves its like and playlist place to it.
        new.scan(song(73, "c.flac", "Tidewater"))
        assertEquals(listOf(73L, 71L), new.db.userData().observeLikedSongs().first().map { it.id })
        val playlist = new.db.userData().allPlaylists().single()
        assertEquals("Evening", playlist.name)
        assertEquals(listOf(73L, 71L), new.db.userData().playlistSongIds(playlist.id))

        // Restoring the same file again adds nothing.
        assertEquals(RestoreResult(0, 0, 0, settings = true, folderChanges = emptyList()), new.backup.restore(file))
    }

    private fun backupFor(ref: SongRef): BackupContents = roundTrip(BackupContents(
        createdAt = 1, settings = emptyMap(), folders = emptyList(),
        likes = listOf(LikeEntry(100, ref)),
        playlists = listOf(PlaylistBackup("Evening", 10, 20, listOf(ref))),
        plays = listOf(HistoryEntry(50, 60_000, ref.title, ref.artist, ref.artist, ref.album, ref.durationMs, ref.path)),
    ))

    @Test fun restoringMovedEditUsesLengthForLikesPlaylistsAndHistory() = runBlocking {
        val phone = Phone("moved-edit")
        val file = backupFor(SongRef("music/paper lanterns/long.flac", "Moth", "Juniper Vale", "Paper Lanterns", 240_000))
        phone.scan(
            song(71, "short.flac", "Moth", "Moved/"),
            song(72, "long.flac", "Moth", "Moved/", 240_500),
        )
        assertEquals(RestoreResult(1, 1, 1, false, emptyList()), phone.backup.restore(file))
        val dao = phone.db.userData()
        assertEquals(listOf(72L), dao.likedIds())
        assertEquals(listOf(72L), dao.playlistSongIds(dao.allPlaylists().single().id))
        assertEquals(listOf(72L), dao.allPlays().map { it.songId })
        assertEquals(RestoreResult(0, 0, 0, false, emptyList()), phone.backup.restore(file))
    }

    @Test fun ambiguousMovedEditStaysUnresolvedUntilItsExactPathReturns() = runBlocking {
        val phone = Phone("ambiguous-edit")
        val file = backupFor(SongRef("music/paper lanterns/long.flac", "Moth", "Juniper Vale", "Paper Lanterns", 240_000))
        phone.scan(
            song(71, "copy1.flac", "Moth", "Moved/", 240_000),
            song(72, "copy2.flac", "Moth", "Moved/", 240_500),
        )
        assertEquals(RestoreResult(1, 1, 1, false, emptyList()), phone.backup.restore(file))
        val dao = phone.db.userData()
        val playlist = dao.allPlaylists().single()
        val unresolved = dao.likedIds().single()
        assertTrue(unresolved < 0)
        assertEquals(listOf(unresolved), dao.playlistSongIds(playlist.id))
        assertEquals(listOf(unresolved), dao.allPlays().map { it.songId })
        assertEquals(RestoreResult(0, 0, 0, false, emptyList()), phone.backup.restore(file))

        // One moved copy disappears. A mere tag/length match is now unique globally, but
        // the scanner has not reliably identified the missing original in its old folder.
        phone.db.songs().deleteByIds(listOf(72L))
        relinkSongs(phone.db)
        assertEquals(RestoreResult(0, 0, 0, false, emptyList()), phone.backup.restore(file))
        assertEquals(listOf(unresolved), dao.likedIds())
        assertEquals(playlist.id, dao.allPlaylists().single().id)
        assertEquals(listOf(unresolved), dao.playlistSongIds(playlist.id))
        assertEquals(listOf(unresolved), dao.allPlays().map { it.songId })

        // A later exact path match is strong enough to associate these records.
        phone.scan(song(73, "long.flac", "Moth", durationMs = 240_000))
        assertEquals(listOf(73L), dao.likedIds())
        assertEquals(listOf(73L), dao.playlistSongIds(playlist.id))
        assertEquals(listOf(73L), dao.allPlays().map { it.songId })
        assertEquals(RestoreResult(0, 0, 0, false, emptyList()), phone.backup.restore(file))
    }

    @Test fun folderSwitchesThatDifferAreHandedBack() = runBlocking {
        val phone = Phone("phone")
        phone.db.folders().upsertAll(listOf(FolderEntity("Music", true, 10), FolderEntity("Podcasts", true, 4)))
        val file = BackupContents(
            0, emptyMap(),
            listOf(FolderChoice("Music", true), FolderChoice("Podcasts", false), FolderChoice("Elsewhere", false)),
            emptyList(), emptyList(), emptyList(),
        )
        assertEquals(listOf(FolderChoice("Podcasts", false)), phone.backup.restore(file).folderChanges)
        // A folder that isn't on this phone yet keeps its switch for the scan that finds it.
        assertEquals(FolderEntity("Elsewhere", false, 0), phone.db.folders().getAll().single { it.path == "Elsewhere" })
        assertEquals(false, phone.db.folders().getAll().single { it.path == "Podcasts" }.enabled)
        assertEquals(emptyMap<String, Boolean>(), phone.settings.pendingFolders())
    }

    @Test fun aSettingOutOfRangeIsBroughtBackIn() = runBlocking {
        val phone = Phone("phone")
        phone.backup.restore(BackupContents(0, mapOf("crossfade_seconds" to 99L), emptyList(), emptyList(), emptyList(), emptyList()))
        assertEquals(12, phone.settings.crossfadeSeconds.first())
    }

    @Test fun restoringOnThePhoneThatMadeIt_addsNothing_evenForSongsThatAreGoneForNow() = runBlocking {
        val phone = Phone("phone")
        phone.scan(song(1, "a.flac", "Lanternlight"), song(2, "b.flac", "Moth"))
        phone.db.userData().like(LikedEntity(2, 200))
        val evening = phone.db.userData().insertPlaylist(com.gregmking.modemade.music.library.db.PlaylistEntity(name = "Evening", createdAt = 10, updatedAt = 20))
        phone.db.userData().insertPlaylistSongs(listOf(1L, 2L).mapIndexed { i, id -> com.gregmking.modemade.music.library.db.PlaylistSongEntity(evening, i, id) })
        // Moth's folder is switched off: it leaves the library, but its key stays.
        phone.db.songs().deleteByIds(listOf(2L))
        val file = roundTrip(phone.backup.collect())
        assertEquals(RestoreResult(0, 0, 0, settings = false, folderChanges = emptyList()), phone.backup.restore(file))
        assertEquals(1, phone.db.userData().allPlaylists().size)
    }

    @Test fun restoredPlaysForSongAlreadyInSongKey_relinkWhenFolderReturns() = runBlocking {
        val phone = Phone("relink-plays")
        val moth = song(2, "b.flac", "Moth")
        phone.scan(moth)
        phone.db.userData().like(LikedEntity(2, 200))
        // Folder switched off: song row is gone, but song_key still tracks songId=2.
        phone.db.songs().deleteByIds(listOf(2L))

        val path = SongKeys.path(moth.relativePath, moth.fileName)
        val backup = BackupContents(
            createdAt = 1, settings = emptyMap(), folders = emptyList(), likes = emptyList(), playlists = emptyList(),
            plays = listOf(HistoryEntry(500, 60_000, "Moth", "Juniper Vale", "Juniper Vale", "Paper Lanterns", 200_000, path)),
        )
        assertEquals(1, phone.backup.restore(backup).plays)
        // Must reuse song_key's existing id (2), not an unlinked synthetic negative id.
        assertEquals(listOf(2L), phone.db.userData().allPlays().map { it.songId })

        // When the folder returns and MediaStore assigns a new id (92), relinkSongs moves the play too.
        phone.scan(song(92, "b.flac", "Moth"))
        assertEquals(listOf(92L), phone.db.userData().allPlays().map { it.songId })
    }

    @Test fun supportsExplicitLegacyImportButWritesNewBrand() {
        val bytes = """{"format":"refrain-backup","version":1,"createdAt":1}""".toByteArray()
        val decoded = BackupFile.read(ByteArrayInputStream(bytes))
        val out = ByteArrayOutputStream()
        BackupFile.write(out, decoded)
        assertTrue(out.toString("UTF-8").contains("modemade-music-backup"))
        assertEquals(decoded, BackupFile.read(ByteArrayInputStream(out.toByteArray())))
    }

    @Test fun byteBudgetAllowsExactEofAndRejectsUnreadExtraBytes() {
        val bytes = """{"format":"modemade-music-backup","version":1}""".toByteArray()
        assertEquals(0, BackupFile.readBounded(ByteArrayInputStream(bytes), bytes.size.toLong(), 5).likes.size)
        val extra = bytes + " ".toByteArray()
        assertTrue(runCatching {
            BackupFile.readBounded(ByteArrayInputStream(extra), bytes.size.toLong(), 5)
        }.exceptionOrNull() is java.io.IOException)
    }

    @Test fun aggregateEntryBudgetCountsNestedPlaylistsAndSettings() {
        val bytes = """{"format":"modemade-music-backup","version":1,"settings":{"albums_grid":true},"playlists":[{"name":"Test","songs":[{"path":"Music/a"},{"path":"Music/b"}]}]}""".toByteArray()
        assertEquals(2, BackupFile.readBounded(ByteArrayInputStream(bytes), bytes.size.toLong(), 4).playlists.single().songs.size)
        assertTrue(runCatching {
            BackupFile.readBounded(ByteArrayInputStream(bytes), bytes.size.toLong(), 3)
        }.exceptionOrNull() is java.io.IOException)
    }

    @Test fun rejectsTrailingSecondDocumentBeforeRestoringAnything() {
        val bytes = """{"format":"modemade-music-backup","version":1}{}""".toByteArray()
        assertTrue(runCatching { BackupFile.read(ByteArrayInputStream(bytes)) }.isFailure)
    }

    @Test fun writerRejectsExportsOutsideTheImportBudgets() {
        val bytes = """{"format":"modemade-music-backup","version":1,"likes":[{"likedAt":1,"path":"Music/a"}]}""".toByteArray()
        val decoded = BackupFile.read(ByteArrayInputStream(bytes))
        assertTrue(runCatching {
            BackupFile.writeBounded(ByteArrayOutputStream(), decoded, 1_000, 0)
        }.exceptionOrNull() is java.io.IOException)
        val out = ByteArrayOutputStream()
        assertTrue(runCatching {
            BackupFile.writeBounded(out, decoded, 20, 10)
        }.exceptionOrNull() is java.io.IOException)
        assertTrue(out.size() <= 20)
    }

    @Test fun backupOfCardSongWaitsForItsOwnVolumeAndRemainsIdempotent() = runBlocking {
        val source = Phone("card-source")
        val primary = song(1, "same.flac", "Primary recording").copy(uri = "content://media/external_primary/audio/media/1")
        val card = song(2, "same.flac", "Card recording").copy(uri = "content://media/abcd-1234/audio/media/2")
        source.scan(primary, card)
        source.db.userData().like(LikedEntity(2, 100))
        val list = source.db.userData().insertPlaylist(PlaylistEntity(name = "Card mix", createdAt = 1, updatedAt = 2))
        source.db.userData().insertPlaylistSongs(listOf(com.gregmking.modemade.music.library.db.PlaylistSongEntity(list, 0, 2)))
        source.db.userData().insertPlay(PlayEntity(songId = 2, playedAt = 3, title = card.title, artist = card.artist,
            album = card.album, albumArtist = card.artist, durationMs = card.durationMs))
        val file = roundTrip(source.backup.collect())
        assertEquals("abcd-1234", SongKeys.volumeOf(file.likes.single().song.path!!))

        val target = Phone("card-target")
        target.scan(primary.copy(id = 71, uri = "content://media/external_primary/audio/media/71"))
        target.backup.restore(file)
        val dao = target.db.userData()
        val unresolved = dao.likedIds().single()
        assertTrue(unresolved < 0)
        val playlist = dao.allPlaylists().single()
        assertEquals(listOf(unresolved), dao.playlistSongIds(playlist.id))
        assertEquals(listOf(unresolved), dao.allPlays().map { it.songId })
        assertEquals(RestoreResult(0, 0, 0, false, emptyList()), target.backup.restore(file))

        target.scan(card.copy(id = 72, uri = "content://media/ABCD-1234/audio/media/72"))
        assertEquals(listOf(72L), dao.likedIds())
        assertEquals(listOf(72L), dao.playlistSongIds(playlist.id))
        assertEquals(listOf(72L), dao.allPlays().map { it.songId })
        assertEquals(RestoreResult(0, 0, 0, false, emptyList()), target.backup.restore(file))
    }

    @Test fun oldPendingChoicesSurviveExportAndSecondRestore() = runBlocking {
        val first = Phone("pending-first")
        // As an earlier version left them.
        first.device.edit { it[stringSetPreferencesKey("pending_folders_off")] = setOf("Card", "Music") }
        first.db.folders().upsertAll(listOf(FolderEntity("Music", true, 1)))
        val second = Phone("pending-second")
        second.backup.restore(roundTrip(first.backup.collect()))
        assertEquals(mapOf("Card" to false, "Music" to true), second.db.folders().getAll().associate { it.path to it.enabled })
    }

    @Test fun invalidTimingsOrOversizedIdentityDoNotMutateAnyRows() = runBlocking {
        val phone = Phone("invalid-history")
        val ref = SongRef("music/a.flac", "Synthetic", "Artist", "Album", 200_000)
        val valid = backupFor(ref)
        for (bad in listOf(valid.copy(plays = valid.plays.map { it.copy(msPlayed = Long.MAX_VALUE) }),
            valid.copy(likes = listOf(LikeEntry(1, ref.copy(title = "x".repeat(16_385))))),
            valid.copy(plays = valid.plays.map { it.copy(durationMs = -1) }))) {
            assertTrue(runCatching { phone.backup.restore(bad) }.isFailure)
            assertEquals(emptyList<Long>(), phone.db.userData().likedIds())
            assertEquals(emptyList<PlaylistEntity>(), phone.db.userData().allPlaylists())
            assertTrue(phone.db.userData().allPlays().isEmpty())
        }
    }

    @Test fun legacyAndNameOnlyOrphansRetainIdentityAcrossTwoExports() = runBlocking {
        val first = Phone("orphan-first")
        val qualified = SongKeys.path("Music/Paper Lanterns/", "a.flac", "content://media/abcd-1234/audio/media/1")
        val refs = listOf(SongRef("music/paper lanterns/b.flac", "Moth", "Juniper Vale", "Paper Lanterns", 200_000),
            SongRef(qualified, "Lanternlight", "Juniper Vale", "Paper Lanterns", 200_000),
            SongRef(null, "Tidewater", "Juniper Vale", "Paper Lanterns", 200_000))
        first.backup.restore(BackupContents(1, emptyMap(), emptyList(), refs.mapIndexed { i, ref -> LikeEntry(i.toLong(), ref) }, emptyList(), emptyList()))
        val second = Phone("orphan-second")
        second.backup.restore(roundTrip(first.backup.collect()))
        val exported = roundTrip(second.backup.collect())
        assertEquals(setOf("moth", "lanternlight", "tidewater"), exported.likes.mapNotNull { it.song.title }.toSet())
        val third = Phone("orphan-third")
        third.scan(song(71, "b.flac", "Moth"), song(72, "renamed.flac", "Lanternlight").copy(uri = "content://media/abcd-1234/audio/media/72"), song(73, "c.flac", "Tidewater"))
        third.backup.restore(exported)
        assertEquals(setOf(71L, 72L, 73L), third.db.userData().likedIds().toSet())
    }

    @Test fun nameOnlyOrphanRelinksOnScanAndSameBackupIsIdempotent() = runBlocking {
        val phone = Phone("name-only")
        val file = backupFor(SongRef(null, "Moth", "Juniper Vale", "Paper Lanterns", 200_000))
        phone.backup.restore(file)
        val dao = phone.db.userData()
        val old = dao.likedIds().single()
        assertTrue(old < 0)
        phone.scan(song(71, "copy.flac", "Moth"))
        assertEquals(listOf(71L), dao.likedIds())
        assertEquals(listOf(71L), dao.playlistSongIds(dao.allPlaylists().single().id))
        assertEquals(listOf(71L), dao.allPlays().map { it.songId })
        assertEquals(RestoreResult(0,0,0,false,emptyList()), phone.backup.restore(file))
    }

    @Test fun nameOnlyOrphanDoesNotChooseBetweenMatchingVersions() = runBlocking {
        val phone = Phone("name-ambiguous")
        val file = backupFor(SongRef(null, "Moth", "Juniper Vale", "Paper Lanterns", 200_000))
        phone.backup.restore(file)
        val dao = phone.db.userData()
        val old = dao.likedIds().single()
        phone.scan(song(71, "copy-a.flac", "Moth"), song(72, "copy-b.flac", "Moth"))
        assertEquals(listOf(old), dao.likedIds())
        assertEquals(RestoreResult(0,0,0,false,emptyList()), phone.backup.restore(file))
    }

    @Test fun exactPathlessDurationAgreesBetweenDirectRestoreAndDelayedRelink() = runBlocking {
        val file = backupFor(SongRef(null, "Moth", "Juniper Vale", "Paper Lanterns", 120_499))
        val direct = Phone("duration-direct")
        direct.scan(song(71, "wrong.flac", "Moth", durationMs = 119_100))
        direct.backup.restore(file)
        assertTrue(direct.db.userData().likedIds().single() < 0)

        val delayed = Phone("duration-delayed")
        delayed.backup.restore(file)
        val dao = delayed.db.userData()
        val old = dao.likedIds().single()
        delayed.scan(song(71, "wrong.flac", "Moth", durationMs = 119_100))
        assertEquals(listOf(old), dao.likedIds())
        assertEquals(listOf(old), dao.allPlays().map { it.songId })
        assertEquals(120_499L, roundTrip(delayed.backup.collect()).likes.single().song.durationMs)
        assertEquals(RestoreResult(0,0,0,false,emptyList()), delayed.backup.restore(file))

        delayed.scan(song(72, "right.flac", "Moth", durationMs = 121_499))
        assertEquals(listOf(72L), dao.likedIds())
        assertEquals(listOf(72L), dao.playlistSongIds(dao.allPlaylists().single().id))
        assertEquals(listOf(72L), dao.allPlays().map { it.songId })
        assertEquals(RestoreResult(0,0,0,false,emptyList()), delayed.backup.restore(file))
    }

    @Test fun legacyRoundedPathlessKeyIsConservativeAndRetainsPrecisionOnExport() = runBlocking {
        val raw = """{"format":"modemade-music-backup","version":1,"likes":[{"likedAt":1,"title":"Moth","artist":"Juniper Vale","album":"Paper Lanterns","durationMs":120000}]}"""
        val legacy = BackupFile.read(ByteArrayInputStream(raw.toByteArray()))
        assertTrue(legacy.likes.single().song.durationRounded)
        val phone = Phone("rounded-old")
        phone.backup.restore(legacy)
        val dao = phone.db.userData()
        val old = dao.likedIds().single()
        phone.scan(song(71, "uncertain.flac", "Moth", durationMs = 119_100))
        assertEquals(listOf(old), dao.likedIds())
        val exported = roundTrip(phone.backup.collect())
        assertTrue(exported.likes.single().song.durationRounded)
        val fresh = Phone("rounded-fresh")
        fresh.scan(song(71, "uncertain.flac", "Moth", durationMs = 119_100))
        fresh.backup.restore(exported)
        assertTrue(fresh.db.userData().likedIds().single() < 0)

        // A second recording is definitely compatible, but the previous one could
        // match some of the original rounded interval, so neither is safe yet.
        phone.scan(song(72, "certain.flac", "Moth", durationMs = 120_000))
        assertEquals(listOf(old), dao.likedIds())
        phone.db.songs().deleteByIds(listOf(71L))
        relinkSongs(phone.db)
        assertEquals(listOf(72L), dao.likedIds())
    }

    @Test fun pathlessIndexUsesUniqueExactAndPrecisionBucketsAndUpdatesRefinements() {
        fun key(id: Long, name: String, ms: Long, rounded: Boolean = false) =
            SongKeyEntity(id, "", SongKeys.identityKey(name, "Artist", "Album", ms, rounded))
        val legacy = key(-1, "Shared", 120_000, rounded = true)
        val entries = (1L..10_000L).map { key(-it - 10, "Synthetic $it", 120_499) }
        val index = PathlessOrphanIndex(entries + legacy)
        // All lookups are exact or one opposite-precision bucket; even a dense
        // bucket retains all IDs but resolves only when it is uniquely identified.
        entries.forEach { assertEquals(PathlessOrphanIndex.Match(it.songId, false), index.find(it.tagKey)) }
        val exact = key(-1, "Shared", 120_499)
        assertEquals(PathlessOrphanIndex.Match(-1, true), index.find(exact.tagKey))
        index.put(exact)
        assertEquals(PathlessOrphanIndex.Match(-1, false), index.find(exact.tagKey))
        assertEquals(PathlessOrphanIndex.Match(-1, false), index.find(legacy.tagKey))
        val another = key(-2, "Shared", 119_500)
        index.put(another)
        assertEquals(null, index.find(legacy.tagKey))
        assertEquals(PathlessOrphanIndex.Match(-2, false), index.find(another.tagKey))
        assertEquals(null, index.find(key(-3, "Shared", 120_500).tagKey))
        index.put(another.copy(pathKey = "music/another.flac"))
        assertEquals(PathlessOrphanIndex.Match(-1, false), index.find(legacy.tagKey))
        index.put(exact.copy(songId = -3))
        assertEquals(null, index.find(exact.tagKey))
        assertEquals(null, index.find(legacy.tagKey))
    }

    @Test fun roundedAndTwoExactVersionsRemainSeparateRegardlessOfIncomingOrder() = runBlocking {
        val rounded = SongRef(null, "Moth", "Juniper Vale", "Paper Lanterns", 120_000, true)
        val a = rounded.copy(durationMs = 119_900, durationRounded = false)
        val b = rounded.copy(durationMs = 120_100, durationRounded = false)
        for ((i, refs) in listOf(listOf(rounded, a, b), listOf(b, a, rounded), listOf(a, rounded, b)).withIndex()) {
            val phone = Phone("rounded-order-$i")
            val backup = BackupContents(1, emptyMap(), emptyList(), refs.mapIndexed { n, ref -> LikeEntry(n.toLong(), ref) }, emptyList(), emptyList())
            phone.backup.restore(backup)
            assertEquals(3, phone.db.userData().likedIds().size)
            assertEquals(refs.map { it.durationMs to it.durationRounded }.toSet(), phone.backup.collect().likes.map { it.song.durationMs to it.song.durationRounded }.toSet())
            assertEquals(RestoreResult(0,0,0,false,emptyList()), phone.backup.restore(backup))
        }
    }

    private fun snapshot(phone: Phone) = LibrarySnapshot(context, scope, phone.backup)
    private val copy get() = LibrarySnapshot.snapshotFile(context)
    private val mark get() = LibrarySnapshot.pendingMark(context)

    /** What Android leaves on a new phone: the backed up file, and the agent's word that it's back. */
    private fun androidRestored() {
        val agent = LibraryBackupAgent()
        ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java)
            .apply { isAccessible = true }.invoke(agent, context)
        agent.onRestoreFinished()
    }

    @Test fun androidsBackupBringsTheLibraryBack_beforeTheMusicIsCopiedOver() = runBlocking {
        val old = Phone("old")
        old.scan(song(1, "a.flac", "Lanternlight"), song(2, "b.flac", "Moth"))
        old.db.folders().upsertAll(listOf(FolderEntity("Music", true, 2), FolderEntity("Voice Memos", false, 1)))
        old.db.userData().like(LikedEntity(2, 100))
        old.db.userData().insertPlay(PlayEntity(songId = 1, playedAt = 50, msPlayed = 60_000, title = "Lanternlight", artist = "Juniper Vale", album = "Paper Lanterns"))
        val evening = old.db.userData().insertPlaylist(PlaylistEntity(name = "Evening", createdAt = 10, updatedAt = 20))
        old.db.userData().insertPlaylistSongs(listOf(PlaylistSongEntity(evening, 0, 2), PlaylistSongEntity(evening, 1, 1)))
        old.settings.setThemeMode(ThemeMode.Dark)
        snapshot(old).save()

        androidRestored()
        val new = Phone("new")
        // Nothing's back yet, so this mustn't replace the file with an empty library.
        snapshot(new).save()
        snapshot(new).restoreIfPending()
        assertFalse(mark.exists())
        // Android restores the settings file by itself, so they aren't taken from here.
        assertEquals(ThemeMode.System, new.settings.themeMode.first())
        assertEquals(mapOf("Music" to true, "Voice Memos" to false), new.db.folders().getAll().associate { it.path to it.enabled })

        // The copy made before the music arrives still holds everything, for the phone after this one.
        snapshot(new).save()
        androidRestored()
        val next = Phone("next")
        snapshot(next).restoreIfPending()
        next.scan(song(71, "a.flac", "Lanternlight"), song(72, "b.flac", "Moth"))
        assertEquals(listOf(72L), next.db.userData().observeLikedSongs().first().map { it.id })
        assertEquals(listOf(71L), next.db.userData().allPlays().map { it.songId })
        assertEquals(listOf(72L, 71L), next.db.userData().playlistSongIds(next.db.userData().allPlaylists().single().id))

        // Later starts add nothing, and what's changed since stands.
        next.db.userData().unlike(72)
        snapshot(next).restoreIfPending()
        assertTrue(next.db.userData().likedIds().isEmpty())
        assertEquals(1, next.db.userData().allPlaylists().size)
    }

    @Test fun anInstallAndroidRestoredNothingTo_readsNoFile() = runBlocking {
        copy.delete()
        androidRestored()
        assertFalse(mark.exists())
        val phone = Phone("only")
        phone.scan(song(1, "a.flac", "Lanternlight"))
        phone.db.userData().like(LikedEntity(1, 100))
        snapshot(phone).save()
        phone.db.userData().unlike(1)
        snapshot(phone).restoreIfPending()
        assertTrue(phone.db.userData().likedIds().isEmpty())
    }

    @Test fun aCopyThatCantBeReadIsGivenUp_andBackupsGoOn() = runBlocking {
        val phone = Phone("only")
        copy.parentFile!!.mkdirs()
        copy.writeText("not a library")
        androidRestored()
        // Reading may fail for a passing reason, so it's tried on three starts, keeping the file until then.
        repeat(3) {
            snapshot(phone).restoreIfPending()
            snapshot(phone).save()
            assertEquals("not a library", copy.readText())
        }
        snapshot(phone).restoreIfPending()
        assertFalse(mark.exists())
        snapshot(phone).save()
        androidRestored()
        snapshot(phone).restoreIfPending()
        assertFalse(mark.exists())
    }

    @Test fun aRestoreThatKeepsCrashingTheAppIsGivenUp() = runBlocking {
        val old = Phone("old")
        old.scan(song(1, "a.flac", "Lanternlight"))
        old.db.userData().like(LikedEntity(1, 100))
        snapshot(old).save()
        androidRestored()
        mark.writeText("3")
        val new = Phone("new")
        snapshot(new).restoreIfPending()
        assertFalse(mark.exists())
        assertTrue(new.db.userData().likedIds().isEmpty())
    }

    @Test fun aLongListeningHistoryStaysFarBelowAndroidsLimit() = runBlocking {
        val phone = Phone("only")
        val plays = List(100_000) { i ->
            val n = (i * 7919L % 5_000).toInt()
            PlayEntity(songId = n.toLong(), playedAt = 1_600_000_000_000 + i * 187_321L, msPlayed = 150_000L + i * 31L % 90_000,
                title = "Song number $n", artist = "Artist ${n / 40}", album = "Album ${n / 12}", durationMs = 150_000L + n * 13L)
        }
        plays.forEach { phone.db.userData().insertPlay(it) }
        snapshot(phone).save()
        assertTrue("${copy.length()} bytes", copy.length() in 1..8L * 1024 * 1024)
    }

    @Test fun aHistoryPastTheLimitsLosesItsOldestListens_notTheLikes() {
        val song = SongRef("music/a.flac", "Lanternlight", "Juniper Vale", "Paper Lanterns", 200_000)
        val plays = (1L..100L).map { HistoryEntry(it, 60_000, "Lanternlight", "Juniper Vale", null, null, 200_000, "music/a.flac") }
        val library = BackupContents(1, emptyMap(), emptyList(), listOf(LikeEntry(5, song)), emptyList(), plays)
        snapshot(Phone("only")).write(library) { out, b -> BackupFile.writeBounded(out, b, 1L shl 20, maxEntries = 30) }
        val saved = java.util.zip.GZIPInputStream(copy.inputStream()).use(BackupFile::read)
        assertEquals(library.likes, saved.likes)
        assertEquals((100L downTo 76L).toList(), saved.plays.map { it.playedAt })
    }

    @Test fun aLaterTryKeepsFoldersChosenSinceTheFirst() = runBlocking {
        val old = Phone("old")
        old.db.folders().upsertAll(listOf(FolderEntity("Music", false, 1), FolderEntity("Card", false, 1)))
        snapshot(old).save()
        androidRestored()
        mark.writeText("1")
        val new = Phone("new")
        new.db.folders().upsertAll(listOf(FolderEntity("Music", true, 1)))
        snapshot(new).restoreIfPending()
        assertEquals(mapOf("Music" to true, "Card" to false), new.db.folders().getAll().associate { it.path to it.enabled })
    }
}
