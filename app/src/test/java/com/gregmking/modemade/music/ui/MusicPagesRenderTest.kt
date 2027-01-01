package com.gregmking.modemade.music.ui

import com.gregmking.modemade.music.R
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.common.ListenPatterns
import com.gregmking.modemade.common.StatsPeriod
import com.gregmking.modemade.design.api.PaneWindow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.media.audiofx.AudioEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.gregmking.modemade.design.api.AppSearchState
import com.gregmking.modemade.design.api.AppSurface
import com.gregmking.modemade.design.api.rememberAppSearchState
import com.gregmking.modemade.design.api.SurfaceTone
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.music.BuildConfig
import com.gregmking.modemade.music.ExternalNavigationRequest
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.library.ListeningSummary
import com.gregmking.modemade.music.library.SmartList
import com.gregmking.modemade.music.library.db.ListenTotals
import com.gregmking.modemade.music.library.db.TopSong
import com.gregmking.modemade.music.lyrics.*
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.playback.PlaybackTrack
import com.gregmking.modemade.music.presentation.*
import com.gregmking.modemade.music.ui.pages.*
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.lang.reflect.Proxy
import java.time.LocalDate

/** Test-only presenter values exercise actual pages composables, never production fake data. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36],application = Application::class,qualifiers = "w411dp-h914dp-notnight-420dpi")
class MusicPagesRenderTest {
    @get:Rule val rule = createComposeRule()

    @Test fun fullPlayerPortrait() = fullPlayer("portrait", 1f)

    @Test @Config(qualifiers = "w320dp-h620dp-notnight-mdpi")
    fun fullPlayerNarrow() = fullPlayer("narrow", 1.5f)

    @Test @Config(qualifiers = "w900dp-h700dp-land-night-mdpi")
    fun fullPlayerWide() = fullPlayer("wide", 1f)

    @Test @Config(qualifiers = "w900dp-h700dp-land-notnight-mdpi")
    fun foldKeepsTheSelectedAlbumScrollAndPlayback() = fullPlayer("fold", 1f)

    private fun fullPlayer(scene: String, scale: Float) {
        rule.mainClock.autoAdvance = false
        val calls = mutableListOf<Pair<String, List<Any?>>>()
        val actions = recording<MusicActions>(calls)
        val host = MusicPagesHost(MusicPagesState(), recording<MusicPageActions>(calls),
            LyricsPresentation(), {}, {}, {}, {}, null, {}, {})
        val song = MusicTrackUi(1L, "Morning Light", "Juniper Vale", "Northline", 10L, 20L, 252000L,
            "content://test/1", null, 0xFFB56A35.toInt(), 1, 1)
        val songs = listOf(song) + (2..30).map { song.copy(id = it.toLong(), title = "Track $it", trackNo = it, uri = "content://test/$it") }
        val library = MusicLibraryUiState(permissionGranted = true, onboarded = true, loading = false,
            foldersLoaded = true, tracks = songs, albumTracks = mapOf(10L to songs),
            albums = listOf(MusicAlbumUi(10L, "Northline", "Juniper Vale", 20L, songs.size, 7560000L, null, song.seedArgb)))
        val track = PlaybackTrack(1L, song.uri, song.title, song.artist, song.album, song.durationMs)
        val playback = PlaybackState(connected = true, queue = listOf(track), playOrder = listOf(0), currentIndex = 0,
            positionMs = 78000L, durationMs = 252000L, playing = true, showPause = true, playWhenReady = true,
            contextLabel = "Playlist · Road trip")
        var fold by mutableStateOf<IntRect?>(null)
        rule.setContent {
            val density = Density(LocalDensity.current.density, scale)
            CompositionLocalProvider(LocalMusicPages provides host, LocalDensity provides density) {
                ModemadeTheme(SelectedSkin, if (scene == "wide") ThemeMode.Dark else ThemeMode.Light, dynamicColor = false) {
                    PaneWindow(fold) { MusicScreen(library, playback, actions, {}, {}) }
                }
            }
        }
        settle()
        val mini = rule.onNodeWithClickLabel("Open player, Morning Light")
        if (scene == "fold") {
            rule.onNode(hasTitle("Northline")).performClick()
            settle()
            rule.onAllNodes(hasTitle("Northline")).assertCountEquals(2)
            rule.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Track 2")))
                .performScrollToIndex(13)
            settle()
            for (crease in listOf(IntRect(440, 0, 460, 700), null)) {
                rule.runOnIdle { fold = crease }
                settle()
                settle()
                rule.onAllNodes(hasTitle("Northline")).assertCountEquals(if (crease == null) 1 else 0)
                rule.onNodeWithText("Track 15").assertIsDisplayed()
                mini.assertIsDisplayed()
                capture(if (crease == null) "full-unfolded" else "full-folded")
            }
            return
        }
        mini.performClick()
        settle()
        // A short page scrolls its last row into view.
        rule.onNode(hasContentDescription("Lyrics") or hasText("Lyrics")).assertExists()
        rule.onNodeWithContentDescription("More options").assertIsDisplayed()
        rule.onNodeWithContentDescription("Song position").assertIsDisplayed()
        capture("full-$scene-initial")
        // Only the narrow page is taller than the screen, so only it scrolls.
        if (scene == "narrow") repeat(2) {
            rule.onNode(hasScrollAction() and hasAnyDescendant(hasText("Morning Light"))).performTouchInput { swipeUp() }
            settle()
        }
        rule.onNode(hasContentDescription("Lyrics") or hasText("Lyrics")).assertIsDisplayed()
        rule.onNodeWithContentDescription("Media volume").assertDoesNotExist()
        capture("full-$scene-controls")
    }

    @Test fun theSongsNameOpensItsAlbumAtTheSong() = opensAlbumAtSong(1f)

    @Test @Config(qualifiers = "w900dp-h700dp-land-mdpi")
    fun theSongsNameOpensItsAlbumAtTheSongInAWideWindow() = opensAlbumAtSong(1f)

    @Test fun theSongsNameOpensItsAlbumAtTheSongInLargeText() = opensAlbumAtSong(1.5f)

    /** Another album is open under the player, so its page is leaving while the song's arrives. */
    private fun opensAlbumAtSong(scale: Float) {
        rule.mainClock.autoAdvance = false
        val calls = mutableListOf<Pair<String, List<Any?>>>()
        val host = MusicPagesHost(MusicPagesState(), recording<MusicPageActions>(calls), LyricsPresentation(), {}, {}, {}, {}, null, {}, {})
        val song = MusicTrackUi(1L, "Track 1", "Juniper Vale", "Northline", 10L, 20L, 252000L, "content://test/1", null, null, 1, 1)
        val songs = (1..40).map { song.copy(id = it.toLong(), title = "Track $it", trackNo = it, discNo = if (it <= 20) 1 else 2, uri = "content://test/$it") }
        val other = song.copy(id = 99L, title = "Elsewhere", album = "Other Album", albumId = 11L, uri = "content://test/99")
        val library = MusicLibraryUiState(permissionGranted = true, onboarded = true, loading = false, foldersLoaded = true,
            tracks = songs + other, albumTracks = mapOf(10L to songs, 11L to listOf(other)),
            albums = listOf(MusicAlbumUi(10L, "Northline", "Juniper Vale", 20L, 40, 7560000L, null, null),
                MusicAlbumUi(11L, "Other Album", "Juniper Vale", 20L, 1, 252000L, null, null)))
        val playing = songs[34]
        val playback = PlaybackState(connected = true, queue = listOf(PlaybackTrack(playing.id, playing.uri, playing.title, playing.artist, playing.album, playing.durationMs)),
            playOrder = listOf(0), currentIndex = 0, durationMs = 252000L, playing = true, showPause = true, playWhenReady = true)
        rule.setContent {
            CompositionLocalProvider(LocalMusicPages provides host, LocalDensity provides Density(LocalDensity.current.density, scale)) {
                ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) { MusicScreen(library, playback, recording<MusicActions>(calls), {}, {}) }
            }
        }
        settle()
        // In large text the mini player covers that album.
        if (scale == 1f) { rule.onNode(hasTitle("Other Album")).performClick(); settle(); settle() }
        rule.onNodeWithClickLabel("Open player, Track 35").performClick()
        settle(); settle()
        rule.onNodeWithClickLabel("Go to album").let { if (scale > 1.3f) it.performScrollTo() else it }.performClick()
        repeat(4) { settle() }
        rule.onNodeWithContentDescription("Song position").assertDoesNotExist()
        rule.onNodeWithText("Track 34").assertIsDisplayed()
        rule.onNodeWithText("Track 36").assertIsDisplayed()
    }

    @Test fun storyAreaTapsMirrorAndDoNotInterceptChildControls() {
        var rtl by mutableStateOf(false)
        val taps=mutableListOf<Int>()
        var controls=0
        val callback:(Int)->Unit={taps.add(it)}
        rule.setContent {
            ModemadeTheme(SelectedSkin,ThemeMode.Light,dynamicColor=false) {
                Box(Modifier.size(300.dp,300.dp).testTag("recap-story").recapStoryTaps(rtl,callback)) {
                    com.gregmking.modemade.design.api.AppButton("Child action",{controls++},Modifier.align(Alignment.Center))
                }
            }
        }
        val story=rule.onNodeWithTag("recap-story")
        story.performTouchInput { click(Offset(width*.15f,height*.10f)) }
        story.performTouchInput { click(Offset(width*.85f,height*.10f)) }
        rule.runOnIdle { assertEquals(listOf(-1,1),taps);rtl=true }
        story.performTouchInput { click(Offset(width*.15f,height*.10f)) }
        story.performTouchInput { click(Offset(width*.85f,height*.10f)) }
        rule.runOnIdle { assertEquals(listOf(-1,1,1,-1),taps) }
        rule.onNodeWithText("Child action").performTouchInput { click(center) }
        rule.runOnIdle { assertEquals(1,controls);assertEquals(4,taps.size) }
        story.performTouchInput { swipe(Offset(width*.8f,height*.2f),Offset(width*.2f,height*.2f),200) }
        rule.runOnIdle { assertEquals(4,taps.size) }
    }

    @Test fun actualSearchLabelsStaySingleAndSamplingKeepsResults() {
        val track=MusicTrackUi(1L,"Ólafur track","Artist","Album",2L,3L,60000L,"content://test/1",null,null,null,null)
        val calls=mutableListOf<Pair<String,List<Any?>>>()
        val basic=recording<MusicActions>(calls)
        lateinit var search:AppSearchState
        var keyboardHidden=false
        rule.setContent {
            MusicTestTheme {
                search=rememberAppSearchState()
                LaunchedEffect(Unit){search.open()}
                MusicSearchResults(MusicSearchUiState(query="olaf",tracks=listOf(track)),MusicLibraryUiState(tracks=listOf(track)),
                    PlaybackState(connected=true),basic,MusicNavigation(search),"olaf",{keyboardHidden=true})
            }
        }
        assertEquals(1,rule.onAllNodesWithText("Ólafur track").fetchSemanticsNodes().size)
        rule.onNodeWithText("Ólafur track").performClick()
        rule.runOnIdle { assertTrue(keyboardHidden);assertTrue(search.isOpen);assertTrue(calls.any{it.first=="playTrack"&&it.second==listOf(1L,2L)}) }
        rule.onNodeWithText("Ólafur track").assertIsDisplayed()
    }

    @Test fun aPageOpenedFromSearchReturnsToItsResults() {
        val calls=mutableListOf<Pair<String,List<Any?>>>()
        val artist=MusicArtistUi(20L,"Olaf",0,4,null)
        val host=MusicPagesHost(MusicPagesState(),recording<MusicPageActions>(calls),LyricsPresentation(),{}, {}, {}, {},null,{}, {})
        rule.setContent {
            ModemadeTheme(SelectedSkin,ThemeMode.Light,dynamicColor=false) {
                CompositionLocalProvider(LocalMusicPages provides host) {
                    var shortcut by remember { mutableStateOf<String?>(com.gregmking.modemade.music.AppShortcuts.ACTION_OPEN_SEARCH) }
                    MusicScreen(MusicLibraryUiState(permissionGranted=true,onboarded=true,loading=false,artists=listOf(artist)),
                        PlaybackState(connected=true),recording<MusicActions>(calls),{}, {},searchState=MusicSearchUiState(query="olaf",artists=listOf(artist)),
                        shortcutRequest=shortcut,onShortcutHandled={shortcut=null})
                }
            }
        }
        rule.onNode(hasSetTextAction() and isFocused()).performTextInput("olaf")
        val result=hasText("Olaf") and hasAnyAncestor(isDialog())
        rule.onNode(result).performClick()
        rule.onNode(result).assertDoesNotExist()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNode(result).assertIsDisplayed()
        rule.onNode(hasSetTextAction() and isFocused()).assertDoesNotExist()
        rule.runOnIdle { assertTrue(calls.any { it.first=="setSearchQuery"&&it.second==listOf("olaf") }) }
    }

    @Test fun artistPreviewUsesThreeActualLikedTracksAndTheirContext() {
        val songs=(1L..4L).map { id -> MusicTrackUi(id,"Liked preview $id","Artist","Album",10L,20L,60000L,"content://test/$id",null,null,null,null) }
        val calls=mutableListOf<Pair<String,List<Any?>>>()
        val proxy=recording<MusicPageActions>(calls)
        val pages=object:MusicPageActions by proxy {
            override fun artistLikedTracks(id:Long)=flowOf(songs)
        }
        val basic=recording<MusicActions>(calls)
        val host=MusicPagesHost(MusicPagesState(),pages,LyricsPresentation(),{}, {}, {}, {},null,{}, {})
        rule.setContent {
            ModemadeTheme(SelectedSkin,ThemeMode.Light,dynamicColor=false) {
                CompositionLocalProvider(LocalMusicPages provides host) {
                    MusicScreen(MusicLibraryUiState(permissionGranted=true,onboarded=true,loading=false,tracks=songs,
                        artists=listOf(MusicArtistUi(20L,"Artist",0,4,null)),likedIds=songs.map{it.id}.toSet()),
                        PlaybackState(connected=true),basic,{}, {})
                }
            }
        }
        rule.onNodeWithText("Artists").performClick()
        rule.onNodeWithText("Artist").performClick()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Liked preview 3"))
        rule.onNodeWithText("Liked preview 3").performClick()
        rule.runOnIdle { assertTrue(calls.any{it.first=="playArtistLikedTrack"&&it.second==listOf(20L,3L)}) }
        rule.onNodeWithText("Liked preview 4").assertDoesNotExist()
    }

    @Test fun shortcutsWaitForSetupAndDispatchExactlyOnce() {
        val calls = mutableListOf<Pair<String,List<Any?>>>()
        val actions = recording<MusicActions>(calls)
        var request by mutableStateOf<String?>(com.gregmking.modemade.music.AppShortcuts.ACTION_SHUFFLE_ALL)
        var ready by mutableStateOf(false)
        var handled=0
        rule.setContent {
            MusicTestTheme(state = likedState(emptyList())) {
                MusicScreen(MusicLibraryUiState(permissionGranted=ready,onboarded=ready,loading=false),
                    PlaybackState(connected=true),actions,{}, {},shortcutRequest=request,onShortcutHandled={handled++;request=null})
            }
        }
        rule.runOnIdle { assertFalse(calls.any { it.first=="shuffleAll" }); ready=true }
        rule.runOnIdle { assertEquals(1,handled); assertEquals(1,calls.count{it.first=="shuffleAll"}) }
        rule.runOnIdle { request=com.gregmking.modemade.music.AppShortcuts.ACTION_OPEN_LIKED }
        rule.onNodeWithText("Liked songs").assertExists()
        rule.runOnIdle { assertEquals(2,handled); assertEquals(1,calls.count{it.first=="shuffleAll"}) }
    }

    @Test fun undoUnlikeUsesActualLikedSnapshotAndPersistsThroughRowRemoval() {
        val track = MusicTrackUi(1L,"Liked example","Artist","Album",10L,20L,60000L,"content://test/1",null,null,1,1)
        val calls = mutableListOf<Pair<String,List<Any?>>>()
        var liked by mutableStateOf(true)
        val recording = recording<MusicActions>(calls)
        val actions = object : MusicActions by recording {
            override fun setLiked(id:Long,value:Boolean) { assertEquals(1L,id); liked=value }
        }
        var request by mutableStateOf<String?>(com.gregmking.modemade.music.AppShortcuts.ACTION_OPEN_LIKED)
        rule.setContent {
            MusicTestTheme(state = likedState(if (liked) listOf(track) else emptyList())) {
                MusicScreen(MusicLibraryUiState(permissionGranted=true,onboarded=true,loading=false,tracks=listOf(track),
                    likedIds=if(liked)setOf(1L)else emptySet()),
                    PlaybackState(connected=true),actions,{}, {},shortcutRequest=request,onShortcutHandled={request=null})
            }
        }
        val unlike = rule.onNodeWithText("Liked example").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.CustomActions].first { it.label=="Unlike" }
        rule.runOnIdle { assertTrue(unlike.action()) }
        rule.onNodeWithText("Liked example").assertDoesNotExist()
        rule.onNodeWithText("Removed from Liked songs").assertIsDisplayed()
        rule.onNodeWithText("Undo").performClick()
        rule.onNodeWithText("Liked example").assertIsDisplayed()
        rule.onNodeWithText("Removed from Liked songs").assertDoesNotExist()
    }

    @Test fun playlistDetailUsesStoredDuplicateSlot() {
        rule.mainClock.autoAdvance = false
        val track = MusicTrackUi(1L,"Same song","Artist","Album",10L,20L,60000L,
            "content://test/1",null,null,1,1)
        val playlist = MusicPlaylistDetailUiState(5L,"Road trip",loading=false,
            entries=listOf(MusicPlaylistEntryUi(0,track),MusicPlaylistEntryUi(3,track)),editable=true,slotIds=listOf(1L,-5L,-6L,1L))
        val state = MusicPagesState(collections=MusicCollectionsUiState(loading=false,
            playlists=listOf(MusicPlaylistSummaryUi(5L,"Road trip",2,null))),playlist=playlist)
        val calls = mutableListOf<Pair<String,List<Any?>>>()
        val basic = recording<MusicActions>(calls)
        val pages = recording<MusicPageActions>(calls)
        val host = MusicPagesHost(state,pages,LyricsPresentation(),{}, {}, {}, {},null,{}, {})
        rule.setContent {
            ModemadeTheme(SelectedSkin,ThemeMode.Light,dynamicColor=false) {
                CompositionLocalProvider(LocalMusicPages provides host) {
                    MusicScreen(MusicLibraryUiState(permissionGranted=true,onboarded=true,loading=false,tracks=listOf(track)),
                        PlaybackState(connected=true),basic,{}, {})
                }
            }
        }
        settle()
        rule.onNodeWithText("Library").performClick()
        settle()
        rule.onNodeWithText("Road trip").assertIsDisplayed()
        capture("library-light")
        rule.onNodeWithText("Road trip").performClick()
        settle()
        capture("playlist-light")
        // Hero controls can fill the first viewport; reach the later duplicate, not its first ID match.
        rule.onNode(hasScrollAction()).performScrollToKey(3)
        settle()
        val actualSlot = (hasTestTag("playlist-slot-3") or hasAnyAncestor(hasTestTag("playlist-slot-3"))) and hasClickAction() and hasText("Same song")
        // Invoke the actual accessibility click action rather than a physical center tap:
        // Material's row center can belong to the nested drag/edit controls.
        rule.onNode(actualSlot).assertIsDisplayed().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { click ->
            assertTrue(click())
        }
        settle()
        // The reflection proxy supplies java.lang.Integer for a stored position. Kotlin
        // otherwise infers List<Long> from mixed integral literals and widens 3 to 3L.
        val expected = listOf<Any?>(5L,3,1L)
        assertEquals("Accessibility click must play the second stored occurrence; calls=$calls",listOf(expected),calls.filter { it.first=="playPlaylistSlot" }.map{it.second})
        // Also exercise actual pointer input on the primary text, not the reorder handle.
        val title=(hasTestTag("playlist-slot-3") or hasAnyAncestor(hasTestTag("playlist-slot-3"))) and hasText("Same song",substring=false)
        rule.onNode(title,useUnmergedTree=true).assertIsDisplayed().performTouchInput { click(center) }
        settle()
        assertEquals("Primary touch must play the same second occurrence; calls=$calls",listOf(expected,expected),calls.filter { it.first=="playPlaylistSlot" }.map{it.second})
    }

    @Test fun externalFilePlayerWorksWithoutLibraryPermission() {
        rule.mainClock.autoAdvance = false
        val calls = mutableListOf<Pair<String,List<Any?>>>()
        val basic = recording<MusicActions>(calls)
        val request = mutableStateOf<ExternalNavigationRequest?>(ExternalNavigationRequest(2L,
            MusicExternalOpenResult(null,"content://shared/audio",1L)))
        val track = PlaybackTrack(-1L,"content://shared/audio","Shared audio","",null,60000L,isExternal=true)
        val playback = PlaybackState(connected=true,queue=listOf(track),currentIndex=0,durationMs=60000L,interactionRevision=2L)
        rule.setContent {
            MusicTestTheme {
                MusicScreen(MusicLibraryUiState(permissionGranted=false),playback,basic,{}, {},
                    externalOpenRequest=request.value,onExternalOpenHandled={ nonce,ok ->
                        assertEquals(2L,nonce); assertTrue(ok); request.value=null
                    })
            }
        }
        settle(); settle()
        rule.onNodeWithContentDescription("Close player").assertIsDisplayed()
        rule.onNodeWithText("Shared audio").assertIsDisplayed()
        rule.onNodeWithContentDescription("Up next").assertDoesNotExist()
        rule.onNodeWithText("Allow access").assertDoesNotExist()
        capture("external-player-light")
        rule.onNodeWithContentDescription("Close player").performClick()
        settle()
        rule.onNodeWithText("Allow access").assertIsDisplayed()
        rule.onNodeWithText("Open player").assertIsDisplayed()
    }

    @Test fun keyedLyricsShowsRealSourceAndSeeksCue() {
        val request = LyricsRequest(null,"Example","Artist","Album",10000L)
        val result = mutableStateOf(LyricsPresentation())
        var sought: Long? = null
        rule.setContent {
            ModemadeTheme(SelectedSkin,ThemeMode.Dark,dynamicColor=false) {
                // Both PlatformMusicPlayer renderers provide this page surface before lyrics.
                // The fragment fixture must use the same dark backing, not the host window white.
                AppSurface(Modifier.fillMaxSize(),SurfaceTone.Page) {
                    MusicLyricsContent(request,result.value,{ 2500L },10000L,true,{ sought=it },{}, {},Modifier.fillMaxSize())
                }
            }
        }
        // A short wait isn't mentioned.
        rule.onNodeWithText("Looking for lyrics…").assertDoesNotExist()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Looking for lyrics…").assertIsDisplayed()
        rule.runOnIdle {
            result.value = LyricsPresentation(request,LyricsState.Found(
                Lyrics.Synced(listOf(LyricLine(1000L,"Test cue one"),LyricLine(2000L,"Test cue two"))),LyricsSource.Embedded))
        }
        rule.onNodeWithText("From the song file").assertIsDisplayed()
        rule.onNodeWithText("Test cue two").performClick()
        rule.runOnIdle { assertEquals(2000L,sought) }
        val frame=rule.onRoot().captureToImage().asAndroidBitmap()
        val backgroundPixel=frame.getPixel((frame.width/50).coerceAtLeast(1),frame.height/2)
        assertTrue("Dark lyrics require a dark page surface",android.graphics.Color.luminance(backgroundPixel)<0.25f)
        capture("lyrics-dark")
    }

    @Test fun lyricsDisabledRequiresExplicitSettingChangeConfirmation() {
        val request=LyricsRequest(null,"Example","Artist","Album",10000L)
        var enabled by mutableIntStateOf(0)
        rule.setContent {
            ModemadeTheme(SelectedSkin,ThemeMode.Light,dynamicColor=false) {
                MusicLyricsContent(request,LyricsPresentation(request,LyricsState.Found(Lyrics.Plain(listOf("Test line")),LyricsSource.Embedded)),
                    {0L},10000L,true,{}, { enabled++ },{},Modifier.fillMaxSize(),onlineSettingEnabled=enabled>0)
            }
        }
        rule.onNodeWithText("Find synced lyrics").performClick()
        rule.runOnIdle { assertEquals(0,enabled) }
        rule.onNodeWithText("Turn on").performClick()
        rule.runOnIdle { assertEquals(1,enabled) }
        rule.onNodeWithText("Find synced lyrics").assertDoesNotExist()
    }

    @Test fun songInfoShowsRealTaggedMetadataAndDateAdded() {
        val track=MusicTrackUi(1L,"Song","Track performer","Album",2L,3L,60000L,"content://test/1",null,null,null,null,albumArtist="Grouped artist")
        val metadata=MusicTrackMetadata(track,"song.flac","Music", "audio/flac",10000L,1700000000L,2020,"Rock",
            albumArtistTag="Actual album artist",trackNo=7,discNo=2,addedSeconds=1600000000L)
        rule.setContent {
            ModemadeTheme(SelectedSkin,ThemeMode.Light,dynamicColor=false) { SongMetadataRows(metadata) }
        }
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Actual album artist"))
        rule.onNodeWithText("Actual album artist").assertIsDisplayed()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Date added"))
        rule.onNodeWithText("Date added").assertIsDisplayed()
        rule.onNodeWithText("Grouped artist").assertDoesNotExist()
    }

    @Test fun onlineLyricsOnLeavesNoManualLookupAndSwapsInSyncedLyrics() {
        val request = LyricsRequest(null,"Example","Artist","Album",10000L)
        val result = mutableStateOf(LyricsPresentation(request,LyricsState.Found(
            Lyrics.Plain(listOf("Test line")),LyricsSource.Embedded)))
        rule.setContent {
            ModemadeTheme(SelectedSkin,ThemeMode.Light,dynamicColor=false) {
                MusicLyricsContent(request,result.value,{ 0L },10000L,true,{}, {}, {},Modifier.fillMaxSize(),onlineSettingEnabled=true)
            }
        }
        rule.onNodeWithText("Find synced lyrics").assertDoesNotExist()
        rule.onNodeWithText("Test line").assertIsDisplayed()
        rule.onNodeWithText("From the song file").assertIsDisplayed()
        rule.runOnIdle {
            result.value = LyricsPresentation(request,LyricsState.Found(
                Lyrics.Synced(listOf(LyricLine(0L,"Synced test cue"))),LyricsSource.Online))
        }
        rule.onNodeWithText("Synced test cue").assertIsDisplayed()
    }

    @Test fun heavyStatisticsSubscribeOnlyWhileRouteIsComposed() {
        val flow = MutableStateFlow(MusicStatisticsUiState())
        val actions = recording<MusicPageActions>(mutableListOf())
        val basic = recording<MusicActions>(mutableListOf())
        val host = MusicPagesHost(MusicPagesState(collections=MusicCollectionsUiState(loading=false)),
            actions,LyricsPresentation(),{}, {}, {}, {},null,{}, {},statsFlow=flow)
        rule.setContent {
            ModemadeTheme(SelectedSkin,ThemeMode.Light,dynamicColor=false) {
                CompositionLocalProvider(LocalMusicPages provides host) {
                    MusicScreen(MusicLibraryUiState(permissionGranted=true,onboarded=true,loading=false),
                        PlaybackState(connected=true),basic,{}, {})
                }
            }
        }
        rule.runOnIdle { assertEquals(0,flow.subscriptionCount.value) }
        rule.onNodeWithText("Library").performClick()
        rule.runOnIdle { assertEquals(0,flow.subscriptionCount.value) }
        rule.onNodeWithText(ApplicationProvider.getApplicationContext<android.app.Application>().getString(R.string.ui_listening)).performClick()
        rule.waitUntil { flow.subscriptionCount.value == 1 }
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitUntil { flow.subscriptionCount.value == 0 }
    }

    @Test fun listeningAndRecapRenderActualSummary() {
        rule.mainClock.autoAdvance = false
        val summary = ListeningSummary(
            ListenTotals(3,600000L,2,1,false),
            listOf(TopSong(1L,"Morning Light","Artist",3,600000L,10L,1000L)),emptyList(),emptyList(),
            ListenPatterns(List(24){ if(it==8)600000L else 0L },List(7){ if(it==1)600000L else 0L },
                List(12){ if(it==11)600000L else 0L },1,1,LocalDate.of(2026,12,20),600000L),1)
        val state = MusicStatisticsUiState(period=StatsPeriod.Year,summary=summary,years=listOf(2026),recapYear=2026,recap=summary)
        val calls = mutableListOf<Pair<String,List<Any?>>>()
        val actions = recording<MusicPageActions>(calls)
        val basic = recording<MusicActions>(calls)
        var recap by mutableStateOf(false)
        rule.setContent {
            ModemadeTheme(SelectedSkin,ThemeMode.Light,dynamicColor=false) {
                if (recap) MusicRecapScreen(state,2026,MusicLibraryUiState(),PlaybackState(connected=true),basic,actions,{})
                else MusicStatisticsScreen(state,MusicLibraryUiState(),PlaybackState(connected=true),basic,actions,{}, {},{ recap=true })
            }
        }
        settle()
        rule.onNodeWithText("2026 Recap").assertIsDisplayed()
        capture("listening-light")
        rule.onNodeWithText("2026 Recap").performClick()
        settle()
        rule.onNodeWithText("December 20",substring=true,useUnmergedTree=true).assertExists()
        capture("recap-light")
    }

    @Test fun theEqualizerKeepsItsDistanceFromTheSettingAboveIt() {
        val app = RuntimeEnvironment.getApplication()
        val panel = ComponentName("com.example.equalizer", "Panel")
        shadowOf(app.packageManager).run {
            addOrUpdateActivity(ActivityInfo().apply { packageName = panel.packageName; name = panel.className })
            addIntentFilterForActivity(panel, IntentFilter(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply { addCategory(Intent.CATEGORY_DEFAULT) })
        }
        rule.setContent {
            ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) {
                AppSurface(Modifier.fillMaxSize(), SurfaceTone.Page) {
                    Column { MusicPlaybackPreferences(false, {}, 0, {}, true, {}, audioSessionId = 1) }
                }
            }
        }
        val lyrics = rule.onNode(hasText("Online lyrics") and isToggleable()).fetchSemanticsNode().boundsInRoot
        val equalizer = rule.onNode(hasText("Equalizer") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        // One UI's rows touch, as they share a card.
        assertTrue("$lyrics $equalizer", if (BuildConfig.FLAVOR == "oneui") equalizer.top >= lyrics.bottom else equalizer.top > lyrics.bottom)
        capture("settings-playback")
    }

    private fun likedState(songs: List<MusicTrackUi>) = MusicPagesState(collections = MusicCollectionsUiState(loading = false),
        playlist = MusicPlaylistDetailUiState(SmartList.Liked.id, "Liked songs", loading = false,
            entries = songs.mapIndexed { i, song -> MusicPlaylistEntryUi(i, song) }))

    private inline fun <reified T> recording(calls: MutableList<Pair<String,List<Any?>>>): T =
        Proxy.newProxyInstance(T::class.java.classLoader,arrayOf(T::class.java)) { proxy,method,args ->
            when (method.name) {
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "Test recording actions"
                "artistLikedTracks" -> emptyFlow<Any>()
                "backUp","restore" -> false
                else -> { calls.add(method.name to args.orEmpty().toList()); null }
            }
        } as T

    private fun settle() {
        rule.mainClock.advanceTimeBy(450L)
        rule.waitForIdle()
    }
    private fun capture(name: String) = rule.onRoot().savePicture(name)
}
