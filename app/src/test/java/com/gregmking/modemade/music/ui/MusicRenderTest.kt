package com.gregmking.modemade.music.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.music.BuildConfig
import com.gregmking.modemade.music.decodeImagesOnAnyComputer
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.library.model.AlbumSort
import com.gregmking.modemade.music.library.model.ArtistSort
import com.gregmking.modemade.music.library.model.SongSort
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.playback.PlaybackTrack
import com.gregmking.modemade.music.presentation.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Real app renderer driven by a test-only state/action adapter. No audio, fake production data, or service. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h914dp-notnight-420dpi")
class MusicRenderTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = decodeImagesOnAnyComputer(ApplicationProvider.getApplicationContext())

    @Test fun libraryDetailAndPlayerInvokeRealPresentationCommands() {
        rule.mainClock.autoAdvance = false
        val art = testArtwork()
        val track = MusicTrackUi(1L,"Morning Light","Juniper Vale","Northline",10L,20L,252000L,
            "content://test/1",art,0xFFB56A35.toInt(),1,1,art)
        val next = track.copy(id=2L,title="Still Water",trackNo=2,uri="content://test/2")
        val library = mutableStateOf(MusicLibraryUiState(permissionGranted=true,onboarded=true,loading=false,foldersLoaded=true,
            tracks=listOf(track,next),albums=listOf(MusicAlbumUi(10L,"Northline","Juniper Vale",20L,2,504000L,art,0xFFB56A35.toInt(),art)),
            artists=listOf(MusicArtistUi(20L,"Juniper Vale",1,2,art)),
            albumTracks=mapOf(10L to listOf(track,next)), artistTracks=mapOf(20L to listOf(track,next))))
        val playback = mutableStateOf(PlaybackState(connected=true,
            queue=listOf(PlaybackTrack(1L,track.uri,track.title,track.artist,track.album,track.durationMs),
                PlaybackTrack(2L,next.uri,next.title,next.artist,next.album,next.durationMs)),
            playOrder=listOf(0,1),currentIndex=0,durationMs=252000L,positionMs=78000L,
            playing=true,playWhenReady=true,canNext=true))
        val actions = object : FakeMusicActions() {
            override fun togglePlaying() {
                super.togglePlaying()
                val ready = !playback.value.showPause
                playback.value = playback.value.copy(playing = ready, playWhenReady = ready, showPause = ready)
            }
            override fun playAlbum(id: Long, shuffle: Boolean) { commands.add("album:$id:$shuffle") }
            override fun playQueueIndex(canonicalIndex: Int) { commands.add("queue:$canonicalIndex") }
        }
        rule.setContent {
            ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor=false) {
                MusicScreen(library.value,playback.value,actions,{}, {})
            }
        }
        settle()
        rule.onNode(hasTitle("Northline")).assertIsDisplayed()
        waitForCoverDecode()
        capture("albums-light")
        rule.onNode(hasTitle("Northline")).performClick()
        settle()
        rule.onNodeWithText("Still Water").assertIsDisplayed()
        capture("album-detail-light")
        rule.onNodeWithText("Play").performClick()
        settle()
        assertTrue(actions.commands.contains("album:10:false"))
        rule.onNodeWithClickLabel("Open Now Playing for Morning Light").performClick()
        settle()
        rule.onNodeWithContentDescription("Seek through track").assertIsDisplayed()
        capture("player-playing-light")
        rule.onNodeWithContentDescription("Pause").performClick()
        settle()
        assertTrue(actions.commands.contains("toggle"))
        rule.onNodeWithContentDescription("Play").assertIsDisplayed()
        capture("player-paused-light")
        rule.onNodeWithContentDescription("Up next").performClick()
        settle()
        rule.onNodeWithText("Still Water").performClick()
        settle()
        assertTrue(actions.commands.contains("queue:1"))
    }

    @Test
    @Config(qualifiers = "w900dp-h700dp-land-night-mdpi")
    fun expandedDarkLibraryDetailAndPlayer() {
        rule.mainClock.autoAdvance = false
        val (library, playback) = sample()
        rule.setContent {
            ModemadeTheme(SelectedSkin, ThemeMode.Dark, dynamicColor = false) {
                MusicScreen(library, playback, FakeMusicActions(), {}, {})
            }
        }
        settle()
        waitForCoverDecode()
        capture("albums-expanded-dark")
        rule.onNode(hasTitle("Northline")).performClick()
        settle()
        rule.onNodeWithText("Still Water").assertIsDisplayed()
        capture("album-detail-expanded-dark")
        rule.onNodeWithClickLabel("Open Now Playing for Morning Light").performClick()
        settle()
        rule.onNodeWithContentDescription("Seek through track").assertIsDisplayed()
        capture("player-expanded-dark")
    }

    @Test fun rtlPlayerKeepsElapsedAtTheStartOfThePhysicalTrack() {
        rule.mainClock.autoAdvance = false
        val (library, playback) = sample()
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) {
                    MusicScreen(library, playback, FakeMusicActions(), {}, {})
                }
            }
        }
        settle()
        rule.onNodeWithClickLabel("Open Now Playing for Morning Light").performClick()
        settle()
        val elapsed = rule.onNodeWithText("1:18").fetchSemanticsNode().boundsInRoot
        val remaining = rule.onNodeWithText("\u22122:54").fetchSemanticsNode().boundsInRoot
        assertTrue(elapsed.right < remaining.left)
    }

    @Test fun largeTextLibraryAndPlayerCanReachSeek() {
        rule.mainClock.autoAdvance = false
        val (library, playback) = sample()
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.5f)) {
                ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) {
                    MusicScreen(library, playback, FakeMusicActions(), {}, {})
                }
            }
        }
        settle()
        capture("albums-large-text")
        rule.onNodeWithClickLabel("Open Now Playing for Morning Light").performClick()
        settle()
        capture("player-large-text")
        rule.onNodeWithContentDescription("Seek through track").performScrollTo()
        settle()
        rule.onNodeWithContentDescription("Seek through track").assertIsDisplayed()
        capture("controls-large-text")
    }

    @Test fun artistAndLikedRowsStartTheirActualCollections() {
        rule.mainClock.autoAdvance = false
        val (sample, _) = sample()
        val liked = sample.tracks.last()
        val library = sample.copy(likedIds = setOf(liked.id), likedTracks = listOf(liked))
        val actions = object : FakeMusicActions() {
            override fun playArtistTrack(artistId: Long, songId: Long) { commands.add("artist:$artistId:$songId") }
            override fun playLikedTrack(songId: Long) { commands.add("liked:$songId") }
        }
        rule.setContent {
            ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) {
                MusicScreen(library, PlaybackState(connected = true), actions, {}, {})
            }
        }
        settle()
        rule.onNodeWithText("Artists").performClick()
        settle(); settle()
        rule.onNodeWithText("Juniper Vale").performClick()
        settle()
        rule.onNodeWithText("Still Water").performClick()
        settle()
        assertTrue(actions.commands.contains("artist:20:2"))
        // The tabs are back at the top of the library.
        rule.onNodeWithContentDescription("Back").performClick()
        settle(); settle()
        rule.onNodeWithText("Library").performClick()
        settle(); settle()
        rule.onNodeWithText("Liked tracks").performClick()
        settle()
        rule.onNodeWithText("Still Water").performClick()
        settle()
        assertTrue(actions.commands.contains("liked:2"))
    }

    @Test fun notificationWaitsForRealTrackThenOpensPlayerWithoutPlaying() {
        rule.mainClock.autoAdvance = false
        val playback = mutableStateOf(PlaybackState(connected = true))
        val request = mutableStateOf(7L)
        val handled = mutableListOf<Long>()
        val actions = FakeMusicActions()
        rule.setContent {
            ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) {
                MusicScreen(MusicLibraryUiState(permissionGranted = true, onboarded = true, loading = false),
                    playback.value, actions, {}, {}, notificationOpenRequest = request.value,
                    onNotificationOpenHandled = { handled.add(it); request.value = 0L })
            }
        }
        settle()
        assertTrue(handled.isEmpty())
        rule.runOnIdle {
            playback.value = PlaybackState(connected = true,
                queue = listOf(PlaybackTrack(1L, "content://test/1", "Restored", "Artist", "Album", 60000L)),
                currentIndex = 0, playOrder = listOf(0), durationMs = 60000L)
        }
        settle()
        // The current-track emission triggers the navigation effect on a second composition.
        // Prove we actually opened the restored player (without a command) before checking seek.
        settle()
        rule.onNodeWithContentDescription("Close Now Playing").assertIsDisplayed()
        rule.onNodeWithText("Restored").assertIsDisplayed()
        assertEquals(listOf(7L), handled)
        assertTrue(actions.commands.isEmpty())
        capture("notification-player")
        val seek = rule.onNodeWithContentDescription("Seek through track")
        if (!seek.isDisplayed()) {
            seek.performScrollTo()
            settle()
        }
        seek.assertIsDisplayed()
        rule.onNodeWithContentDescription("Play").assertIsDisplayed()
        rule.onNodeWithContentDescription("Close Now Playing").performClick()
        settle()
        rule.onNodeWithClickLabel("Open Now Playing for Restored").assertIsDisplayed()
    }

    @Test fun endedPlaybackShowsPlayInMiniAndPlayer() {
        // STATE_ENDED may retain playWhenReady; the service still restarts from Play.
        // No waveform is running here; let the normal Compose test clock settle transitions.
        val playback = PlaybackState(connected = true,
            queue = listOf(PlaybackTrack(1L, "content://test/1", "Terminal track", "Artist", "Album", 60000L)),
            currentIndex = 0, playOrder = listOf(0), durationMs = 60000L, positionMs = 60000L,
            playing = false, playWhenReady = true, showPause = false)
        rule.setContent {
            ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) {
                MusicScreen(MusicLibraryUiState(permissionGranted = true, onboarded = true, loading = false),
                    playback, FakeMusicActions(), {}, {})
            }
        }
        rule.onNodeWithContentDescription("Play").assertIsDisplayed()
        rule.onNodeWithClickLabel("Open Now Playing for Terminal track").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Close Now Playing").assertIsDisplayed()
        rule.onNodeWithContentDescription("Play").assertIsDisplayed()
    }

    @Test fun bufferingPlaybackShowsPauseInMiniAndPlayer() {
        // A pending play intent is pausable even when no audio is audible yet.
        val playback = PlaybackState(connected = true,
            queue = listOf(PlaybackTrack(1L, "content://test/1", "Buffering track", "Artist", "Album", 60000L)),
            currentIndex = 0, playOrder = listOf(0), durationMs = 60000L, positionMs = 0L,
            playing = false, playWhenReady = true, showPause = true)
        rule.setContent {
            ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) {
                MusicScreen(MusicLibraryUiState(permissionGranted = true, onboarded = true, loading = false),
                    playback, FakeMusicActions(), {}, {})
            }
        }
        rule.onNodeWithContentDescription("Pause").assertIsDisplayed()
        rule.onNodeWithClickLabel("Open Now Playing for Buffering track").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Close Now Playing").assertIsDisplayed()
        rule.onNodeWithContentDescription("Pause").assertIsDisplayed()
    }

    @Test fun deniedPermissionIsNotAnEmptyLibraryAndCanRequestAgain() {
        var requested = false
        rule.setContent {
            ModemadeTheme(SelectedSkin,ThemeMode.Light,dynamicColor=false) {
                MusicScreen(MusicLibraryUiState(),PlaybackState(),FakeMusicActions(),{ requested = true },{})
            }
        }
        rule.onNodeWithText("Allow audio access").assertIsDisplayed()
        capture("permission-light")
        rule.onNodeWithText("Allow audio access").performClick()
        rule.runOnIdle { assertTrue(requested) }
    }

    @Test fun setupNeedsAFolderWithSongs() {
        var folders by mutableStateOf(listOf(MusicFolderUi("Music/Albums/", true, 12), MusicFolderUi("Podcasts/", false, 3)))
        rule.setContent {
            ModemadeTheme(SelectedSkin,ThemeMode.Light,dynamicColor=false) {
                MusicFolderList(MusicLibraryUiState(foldersLoaded = true,folders = folders),FakeMusicActions(),setup = true)
            }
        }
        rule.onNodeWithText("Albums",useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Continue").assertIsEnabled()
        rule.runOnIdle { folders = folders.map { it.copy(enabled = false) } }
        rule.onNodeWithText("Continue").assertIsNotEnabled()
    }

    private fun sample(): Pair<MusicLibraryUiState, PlaybackState> {
        val art = testArtwork()
        val track = MusicTrackUi(1L,"Morning Light","Juniper Vale","Northline",10L,20L,252000L,
            "content://test/1",art,0xFFB56A35.toInt(),1,1,art)
        val next = track.copy(id=2L,title="Still Water",trackNo=2,uri="content://test/2")
        val library = MusicLibraryUiState(permissionGranted=true,onboarded=true,loading=false,foldersLoaded=true,
            tracks=listOf(track,next),albums=listOf(MusicAlbumUi(10L,"Northline","Juniper Vale",20L,2,504000L,art,0xFFB56A35.toInt(),art)),
            artists=listOf(MusicArtistUi(20L,"Juniper Vale",1,2,art)),
            albumTracks=mapOf(10L to listOf(track,next)), artistTracks=mapOf(20L to listOf(track,next)))
        val playback = PlaybackState(connected=true,
            queue=listOf(PlaybackTrack(1L,track.uri,track.title,track.artist,track.album,track.durationMs),
                PlaybackTrack(2L,next.uri,next.title,next.artist,next.album,next.durationMs)),
            playOrder=listOf(0,1),currentIndex=0,durationMs=252000L,positionMs=78000L,
            playing=true,playWhenReady=true,canNext=true)
        return library to playback
    }

    private fun waitForCoverDecode() {
        // The fixture PNG contains a large solid yellow circle, distinct from either skin's
        // fallback glyph. Wait for Coil's real local file decode to show those pixels.
        rule.waitUntil(timeoutMillis = 10_000) {
            val image = rule.onRoot().captureToImage().asAndroidBitmap()
            var matches = 0
            loop@ for (y in 0 until image.height step 12) for (x in 0 until image.width step 12) {
                val c = image.getPixel(x,y)
                if (android.graphics.Color.red(c) >= 245 && android.graphics.Color.green(c) in 210..230 &&
                    android.graphics.Color.blue(c) in 130..165) {
                    if (++matches >= 20) break@loop
                }
            }
            matches >= 20
        }
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(450L)
        rule.waitForIdle()
    }

    private fun capture(name: String) {
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        assertTrue(bitmap.width > 0 && bitmap.height > 0)
        val output = File("build/music-renders/${BuildConfig.FLAVOR}-$name.png")
        output.parentFile?.mkdirs()
        output.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100,it)) }
    }

    private fun testArtwork(): String {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val file = File(app.cacheDir,"presentation-test-cover.png")
        val bitmap = Bitmap.createBitmap(192,192,Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFFB56A35.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFDC95.toInt() }
        canvas.drawCircle(96f,98f,62f,paint)
        paint.color = 0xFF263936.toInt()
        canvas.drawRect(0f,140f,192f,192f,paint)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        bitmap.recycle()
        return file.absolutePath
    }

    internal open class FakeMusicActions : MusicActions {
        val commands = mutableListOf<String>()
        override fun refresh() {}
        override fun rescan() {}
        override fun setFolderEnabled(path:String, enabled:Boolean) {}
        override fun finishFolderSetup() {}
        override fun cancelFolderSetup() {}
        override fun setArtistSort(sort: ArtistSort) {}
        override fun setAlbumSort(sort: AlbumSort) {}
        override fun setSongSort(sort: SongSort) {}
        override fun connectPlayback() {}
        override fun albumsAsGrid(grid:Boolean) {}
        override fun setSearchQuery(query: String) {}
        override fun playTrack(id:Long, albumId:Long?) {}
        override fun playArtistTrack(artistId: Long, songId: Long) {}
        override fun playLikedTrack(songId: Long) {}
        override fun playAlbum(id:Long, shuffle:Boolean) {}
        override fun playArtist(id:Long, shuffle:Boolean) {}
        override fun shuffleAll() {}
        override fun setLiked(id:Long, liked:Boolean) {}
        override fun togglePlaying() { commands.add("toggle") }
        override fun seekTo(positionMs:Long) {}
        override fun previous() {}
        override fun next() {}
        override fun toggleShuffle() {}
        override fun cycleRepeat() {}
        override fun playQueueIndex(canonicalIndex:Int) {}
        override fun moveQueue(from:Int,to:Int) {}
        override fun enqueue(id:Long,next:Boolean) {}
        override fun clearUpNext() {}
    }
}
