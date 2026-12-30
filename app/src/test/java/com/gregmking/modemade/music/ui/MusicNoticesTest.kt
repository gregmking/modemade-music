package com.gregmking.modemade.music.ui

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.lyrics.LyricsPresentation
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.playback.PlaybackTrack
import com.gregmking.modemade.music.presentation.*
import com.gregmking.modemade.music.ui.parity.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h891dp-mdpi")
class MusicNoticesTest {
    @get:Rule val rule = createComposeRule()

    private val calls = mutableListOf<Pair<String, List<Any?>>>()
    @Suppress("UNCHECKED_CAST")
    private inline fun <reified T> recording(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "Recording"
                else -> {
                    calls.add(method.name to args.orEmpty().toList())
                    // The store answers with the song it removed.
                    if (method.name == "removePlaylistTrack") (args!!.last() as (Long?) -> Unit)(100L + (args[1] as Int))
                    null
                }
            }
        } as T

    private val songs = (0..59).map {
        MusicTrackUi(100L + it, "Song $it", "Artist", "Album", 10L, 20L, 60000L, "content://test/$it", null, null, it, 1)
    }
    private val playing = PlaybackState(connected = true, playing = true,
        queue = listOf(PlaybackTrack(100L, "content://test/0", "Song 0", "Artist", "Album", 60000L)),
        currentIndex = 0, playOrder = listOf(0), durationMs = 60000L, positionMs = 0L)
    private var message by mutableStateOf<String?>(null)

    private var library by mutableStateOf(MusicLibraryUiState(permissionGranted = true, onboarded = true, loading = false, tracks = songs, restored = true))
    private var now by mutableStateOf(PlaybackState())

    private fun show(playback: PlaybackState = PlaybackState(connected = true), launch: Boolean = false) {
        val state = MusicParityState(
            collections = MusicCollectionsUiState(loading = false, playlists = listOf(MusicPlaylistSummaryUi(5L, "Road trip", 60, null))),
            playlist = MusicPlaylistDetailUiState(5L, "Road trip", loading = false,
                entries = songs.mapIndexed { i, s -> MusicPlaylistEntryUi(i, s) }, editable = true, slotIds = songs.map { it.id }))
        now = playback
        val parity = recording<MusicParityActions>()
        val basic = recording<MusicActions>()
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) {
                val host = MusicParityHost(state, parity, LyricsPresentation(), {}, {}, {}, {}, message, { message = it }, { message = null })
                CompositionLocalProvider(LocalMusicParity provides host) {
                    MusicScreen(library, now, basic, {}, {}, openPlayerIfPlaying = launch)
                }
            }
        }
        settle()
    }

    /** In steps, so that each change is also laid out while the clock is held. */
    private fun settle() = repeat(10) { rule.mainClock.advanceTimeBy(100); rule.waitForIdle() }

    private fun queueFirstSong() {
        rule.onNodeWithText("Songs").performClick()
        settle()
        val row = rule.onNode(hasText("Song 0") and hasClickAction()).fetchSemanticsNode()
        rule.runOnIdle { row.config[SemanticsActions.CustomActions].first { it.label == "Add to queue" }.action() }
        settle()
    }

    @Test fun queueingSaysSoAndTheMessageGoesAwayByItself() {
        show()
        queueFirstSong()
        rule.onNodeWithText("Added to queue").assertIsDisplayed()
        rule.runOnIdle { assertEquals(listOf<Any?>(100L, false), calls.single { it.first == "enqueue" }.second) }
        rule.mainClock.advanceTimeBy(5_000)
        rule.onNodeWithText("Added to queue").assertDoesNotExist()
    }

    @Test fun undoIsOnScreenHoweverFarDownThePlaylist() {
        show()
        rule.onNodeWithText("Library").performClick()
        settle()
        rule.onNodeWithText("Road trip").performClick()
        settle()
        rule.onNode(hasScrollToKeyAction()).performScrollToKey(50)
        settle()
        val remove = rule.onAllNodes(hasAnyAncestor(hasTestTag("playlist-slot-50")) or hasTestTag("playlist-slot-50")).fetchSemanticsNodes()
            .flatMap { it.config.getOrElse(SemanticsActions.CustomActions) { emptyList() } }.single { it.label == "Remove from playlist" }
        rule.runOnIdle { remove.action() }
        settle()
        rule.onNodeWithText("Removed from playlist").assertIsDisplayed()
        rule.onNodeWithText("Undo").assertIsDisplayed().performClick()
        settle()
        val undone = calls.single { it.first == "undoRemove" }.second
        assertEquals(listOf<Any?>(5L, 50, 150L), undone.take(3))
        assertEquals(59, (undone[3] as List<*>).size)
        rule.onNodeWithText("Removed from playlist").assertDoesNotExist()
    }

    @Test fun aMessageFromOutsideReplacesTheLastOne() {
        show()
        queueFirstSong()
        rule.runOnIdle { message = "Backup saved" }
        settle()
        rule.onNodeWithText("Backup saved").assertIsDisplayed()
        rule.onNodeWithText("Added to queue").assertDoesNotExist()
        assertNull(message)
    }

    @Test fun launchingWhileMusicPlaysOpensThePlayerOnce() {
        show(playing, launch = true)
        rule.onNodeWithContentDescription("Close player").assertIsDisplayed().performClick()
        settle()
        rule.onNodeWithContentDescription("Close player").assertDoesNotExist()
    }

    @Test fun launchingWhilePausedDoesNot() {
        show(playing.copy(playing = false), launch = true)
        rule.onNodeWithContentDescription("Close player").assertDoesNotExist()
    }

    private val searchField = hasSetTextAction() and hasAnyAncestor(isDialog())

    private fun openSearch() {
        // A field with these words, or an icon that goes by them, depending on the skin.
        rule.onNodeWithContentDescription("Search your music").performClick()
        settle()
        rule.onNode(searchField).assertExists()
    }

    @Test fun musicFoundPlayingLeavesASearchAlone() {
        show(PlaybackState(), launch = true)
        openSearch()
        rule.runOnIdle { now = playing }
        settle()
        rule.onNode(searchField).assertExists()
        rule.onNodeWithContentDescription("Close player").assertDoesNotExist()
    }

    @Test fun aSearchWaitsForTheLibraryToBeRead() {
        show()
        openSearch()
        val read = library
        rule.runOnIdle { library = MusicLibraryUiState() }
        settle()
        rule.runOnIdle { library = read }
        settle()
        rule.onNode(searchField).assertExists()
        // Without permission there's nothing to search.
        rule.runOnIdle { library = MusicLibraryUiState(restored = true) }
        settle()
        rule.onNode(searchField).assertDoesNotExist()
    }
}
