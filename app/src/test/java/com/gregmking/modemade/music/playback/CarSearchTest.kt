// Adapted from Refrain (MIT), v1.9.3 commit 711d7d3b56832b8f6f97a116242ef65b163a1960.
// Source: app/src/test/java/com/gregmking/refrain/playback/CarSearchTest.kt
package com.gregmking.modemade.music.playback

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.os.Bundle
import android.provider.MediaStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.music.library.UserDataRepository
import com.gregmking.modemade.music.library.db.AlbumEntity
import com.gregmking.modemade.music.library.db.ArtistEntity
import com.gregmking.modemade.music.library.db.MusicDatabase
import com.gregmking.modemade.music.library.db.SongEntity
import com.gregmking.modemade.music.library.model.TagNormalizer
import com.gregmking.modemade.music.library.scan.ArtworkStore
import com.gregmking.modemade.music.settings.SettingsRepository
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Voice requests from Android Auto ("play …"): what each one finds to play. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CarSearchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: MusicDatabase
    private lateinit var car: CarLibrary
    private lateinit var queueBuilder: QueueBuilder
    private lateinit var userData: UserDataRepository

    private val juniper = ArtistEntity(1, "Juniper Vale", "juniper vale", albumCount = 2, songCount = 3, artKey = null)
    private val velvet = ArtistEntity(2, "Velvet Arcade", "velvet arcade", albumCount = 1, songCount = 1, artKey = null)

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).allowMainThreadQueries().build()
        val resolver = context.contentResolver
        val artwork = ArtworkStore(context, resolver)
        val settings = SettingsRepository(
            PreferenceDataStoreFactory.create { File(context.filesDir, "car-search-${java.util.UUID.randomUUID()}.preferences_pb") },
            PreferenceDataStoreFactory.create { File(context.filesDir, "car-device-${java.util.UUID.randomUUID()}.preferences_pb") },
        )
        @Suppress("DEPRECATION")
        val stubResources = object : Resources(
            context.assets,
            context.resources.displayMetrics,
            context.resources.configuration,
        ) {
            override fun getText(id: Int): CharSequence = "str:$id"
            override fun getString(id: Int): String = "str:$id"
            override fun getString(id: Int, vararg formatArgs: Any?): String = "str:$id"
            override fun getQuantityString(id: Int, quantity: Int): String = "$quantity"
            override fun getQuantityString(id: Int, quantity: Int, vararg formatArgs: Any?): String = "$quantity"
        }
        val carContext = object : ContextWrapper(context) {
            override fun getResources(): Resources = stubResources
        }
        userData = UserDataRepository(db)
        queueBuilder = QueueBuilder(carContext, db, artwork, settings, userData)
        car = CarLibrary(carContext, db, userData, queueBuilder, artwork)

        db.artists().upsertAll(listOf(juniper, velvet))
        db.albums().upsertAll(
            listOf(
                album(10, "Field Notes", juniper),
                album(11, "Lanternlight", juniper), // an album named like a song
                album(20, "Neon Weather", velvet),
            ),
        )
        db.songs().upsertAll(
            listOf(
                song(100, "Lanternlight", 10, juniper),
                song(101, "Porch Light Summer", 10, juniper),
                song(200, "Neon Weather", 20, velvet),
                song(201, "Lanternlight", 20, velvet), // same title, other artist
            ),
        )
    }

    @After
    fun tearDown() = db.close()

    private fun album(id: Long, title: String, artist: ArtistEntity) =
        AlbumEntity(id, title, TagNormalizer.sortKey(title), artist.id, artist.name, null, 1, 0, null, null)

    private fun song(id: Long, title: String, albumId: Long, artist: ArtistEntity) = SongEntity(
        id = id, uri = "content://media/external_primary/audio/media/$id", folderKey = "Music", relativePath = "Music/", fileName = "$id.flac", dateModified = 0, size = 0,
        mime = null, title = title, sortTitle = TagNormalizer.sortKey(title), artist = artist.name, album = "",
        albumArtistTag = null, trackNo = null, discNo = null, year = null, durationMs = 0, albumId = albumId, artistId = artist.id,
    )

    private fun search(query: String, vararg extras: Pair<String, String>) = runBlocking {
        car.search(query, Bundle().apply { extras.forEach { (k, v) -> putString(k, v) } })
    }

    @Test
    fun anArtist_shufflesTheirSongs() {
        assertEquals(CarIds.Play(PlayContext.Artist(1), null, shuffle = true), search("juniper vale"))
    }

    @Test
    fun anAlbum_playsItInOrder() {
        assertEquals(CarIds.Play(PlayContext.Album(10), null, shuffle = false), search("field notes"))
    }

    @Test
    fun aSong_playsInItsAlbum_fromThatSong() {
        assertEquals(CarIds.Play(PlayContext.Album(10), 101, shuffle = false), search("porch light summer"))
    }

    @Test
    fun partOfASongTitle_stillFindsIt() {
        assertEquals(CarIds.Play(PlayContext.Album(10), 101, shuffle = false), search("porch light"))
    }

    @Test
    fun theAssistantsTitleAndArtist_pickTheRightSong() {
        val play = search("lanternlight by velvet arcade", MediaStore.EXTRA_MEDIA_TITLE to "Lanternlight", MediaStore.EXTRA_MEDIA_ARTIST to "Velvet Arcade")
        assertEquals(CarIds.Play(PlayContext.Album(20), 201, shuffle = false), play)
    }

    @Test
    fun theAssistantsAlbum_beatsASongOfTheSameName() {
        val play = search("lanternlight", MediaStore.EXTRA_MEDIA_ALBUM to "Lanternlight")
        assertEquals(CarIds.Play(PlayContext.Album(11), null, shuffle = false), play)
    }

    @Test
    fun nothingLikeIt_findsNothing() {
        assertNull(search("bohemian rhapsody"))
        assertNull(search("   "))
    }

    @Test
    fun missedTitleWithKnownArtist_fallsBackToArtist() {
        val play = search(
            "nonexistent song by juniper vale",
            MediaStore.EXTRA_MEDIA_TITLE to "Nonexistent Song",
            MediaStore.EXTRA_MEDIA_ARTIST to "Juniper Vale",
        )
        assertEquals(CarIds.Play(PlayContext.Artist(1), null, shuffle = true), play)
    }

    @Test
    fun blankQueryWithVoiceExtras_stillFindsArtistAndIsDetected() {
        val extras = Bundle().apply { putString(MediaStore.EXTRA_MEDIA_ARTIST, "Velvet Arcade") }
        assertEquals(true, CarLibrary.hasVoiceExtras(extras))
        assertEquals(false, CarLibrary.hasVoiceExtras(Bundle()))
        assertEquals(CarIds.Play(PlayContext.Artist(2), null, shuffle = true), runBlocking { car.search("", extras) })
    }

    @Test
    fun namedArtistDoesNotSelectAnotherArtistsMatchingTitle() {
        val play = search("porch light summer by velvet arcade", MediaStore.EXTRA_MEDIA_TITLE to "Porch Light Summer",
            MediaStore.EXTRA_MEDIA_ARTIST to "Velvet Arcade")
        assertEquals(CarIds.Play(PlayContext.Artist(2), null, shuffle = true), play)
    }

    @Test
    fun oversizedSearchIsRefused() {
        assertNull(search("a".repeat(513)))
        assertNull(search("", MediaStore.EXTRA_MEDIA_TITLE to "a".repeat(513)))
    }

    @Test
    fun repeatedPlaylistSlotSelectsExactOccurrenceAndRejectsStalePosition() = runBlocking {
        val id = userData.createPlaylist("Repeated", listOf(100L, 101L, 100L))
        val tracks = userData.tracks(id).first()
        val chosen = tracks.last().position
        val selection = queueBuilder.playlistSlot(id, chosen, 100L)!!
        assertEquals(listOf("100", "101", "100"), selection.first.items.map { it.mediaId })
        assertEquals(2, selection.second)
        assertNull(queueBuilder.playlistSlot(id, chosen, 101L))
    }

    @Test
    fun carPlaylistSlotsAreDistinctAndStaleSlotCannotPlay() = runBlocking {
        val id = userData.createPlaylist("Repeated", listOf(100L, 101L, 100L, 200L))
        val rows = car.children(CarIds.playlist(id), 0, Int.MAX_VALUE)
        assertEquals(4, rows.map { it.mediaId }.distinct().size)
        val play = CarIds.play(rows[2].mediaId)!!
        assertEquals(100L, play.startSongId)
        val slot = play.playlistPosition!!
        assertEquals(2, queueBuilder.playlistSlot(id, slot, 100L)!!.second)
        userData.setPlaylistSongs(id, listOf(100L, 100L, 101L, 200L))
        assertNull(queueBuilder.playlistSlot(id, slot, 100L))
        assertNull(car.item(rows[2].mediaId))
    }

    @Test
    fun largeLegacyBrowseHasCompleteBoundedRangeNavigation() = runBlocking {
        db.songs().upsertAll((1000L until 1650L).map { song(it, "Track $it", 10, juniper) })
        val groups = car.children(CarIds.TAB_SONGS, 0, Int.MAX_VALUE)
        org.junit.Assert.assertTrue(groups.size in 2..500)
        val all = groups.flatMap { car.children(it.mediaId, 0, Int.MAX_VALUE) }
        assertEquals(655, all.size) // four original songs + shuffle + 650 new songs
        assertEquals(all.size, all.map { it.mediaId }.distinct().size)
        val first = groups.first()
        val page0 = car.children(first.mediaId, 0, 300)
        val page1 = car.children(first.mediaId, 1, 300)
        assertEquals(car.children(first.mediaId, 0, Int.MAX_VALUE).map { it.mediaId }, (page0 + page1).map { it.mediaId })
        assertEquals(emptyList<String>(), car.children(first.mediaId, 1, 600).map { it.mediaId })
    }

    @Test
    fun item_preservesCarMediaId_andSupportsNonSongNodes() = runBlocking {
        val songCarId = CarIds.song(100, PlayContext.Album(10))
        val songItem = car.item(songCarId)
        assertEquals(songCarId, songItem?.mediaId)
        assertNull(songItem?.localConfiguration)

        val shuffleItem = car.item(CarIds.SHUFFLE_ALL)
        assertEquals(CarIds.SHUFFLE_ALL, shuffleItem?.mediaId)
        assertEquals(true, shuffleItem?.mediaMetadata?.isPlayable)

        val albumItem = car.item(CarIds.album(10))
        assertEquals(CarIds.album(10), albumItem?.mediaId)
        assertEquals(true, albumItem?.mediaMetadata?.isBrowsable)

        val artistItem = car.item(CarIds.artist(1))
        assertEquals(CarIds.artist(1), artistItem?.mediaId)
        assertEquals(true, artistItem?.mediaMetadata?.isBrowsable)

        val tabItem = car.item(CarIds.TAB_SONGS)
        assertEquals(CarIds.TAB_SONGS, tabItem?.mediaId)
    }
}
