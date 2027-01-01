package com.gregmking.modemade.music.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import com.gregmking.modemade.music.library.model.SongSort
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.playback.PlaybackTrack
import com.gregmking.modemade.music.presentation.MusicCollectionsUiState
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicPlaylistDetailUiState
import com.gregmking.modemade.music.presentation.MusicPlaylistEntryUi
import com.gregmking.modemade.music.presentation.MusicPlaylistSummaryUi
import com.gregmking.modemade.music.presentation.MusicSearchUiState
import com.gregmking.modemade.music.presentation.MusicTrackUi
import com.gregmking.modemade.music.ui.pages.MusicPagesState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What only the One UI version does: lists inside the player, menus over their button, and the player beside a search. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w390dp-h844dp-notnight-xhdpi")
class OneUiMusicTest {
    @get:Rule val rule = createComposeRule()
    private val restoration = StateRestorationTester(rule)
    private val calls = mutableListOf<String>()
    private var playback by mutableStateOf(PlaybackState())
    private var sorted: SongSort? = null
    private val actions = object : MusicRenderTest.FakeMusicActions() {
        override fun setSongSort(sort: SongSort) { sorted = sort }
    }
    private val songs = listOf("Morning Light", "Still Water", "Last Ferry").mapIndexed { i, title ->
        MusicTrackUi(i + 1L, title, "Juniper Vale", "Northline", 10L, 20L, 252_000L, "content://test/${i + 1}", null, null, i + 1, 1, null)
    }

    @Before fun setUp() {
        rule.mainClock.autoAdvance = false
        val library = MusicLibraryUiState(permissionGranted = true, onboarded = true, loading = false, foldersLoaded = true, tracks = songs)
        playback = PlaybackState(connected = true, queue = songs.map { PlaybackTrack(it.id, it.uri, it.title, it.artist, it.album, it.durationMs) },
            playOrder = listOf(0, 1, 2), currentIndex = 0, durationMs = 252_000L, positionMs = 78_000L, playing = true, showPause = true, playWhenReady = true, canNext = true)
        val lists = listOf(MusicPlaylistSummaryUi(7, "Road trip", 40, null))
        val pages = MusicPagesState(collections = MusicCollectionsUiState(loading = false, playlists = lists),
            playlist = MusicPlaylistDetailUiState(7, "Road trip", loading = false, editable = true,
                entries = List(40) { MusicPlaylistEntryUi(it, songs[it % 3].copy(title = "Song $it")) }, slotIds = List(40) { songs[it % 3].id }))
        restoration.setContent { MusicTestTheme(state = pages, calls = calls) { MusicScreen(library, playback, actions, {}, {}, searchState = MusicSearchUiState("water", tracks = songs.subList(1, 2))) } }
        settle()
    }

    private fun settle() = repeat(3) { rule.mainClock.advanceTimeBy(450L); rule.waitForIdle() }
    private fun openPlayer() { rule.onNodeWithClickLabel("Open player, Morning Light").performClick(); settle() }

    @Test fun `Up next opens inside the player and its song can be paused there`() {
        openPlayer()
        rule.onNodeWithContentDescription("Up next").performClick()
        settle()
        rule.onNodeWithText("Last Ferry").assertIsDisplayed()
        rule.onNodeWithText("1/3").assertIsDisplayed()
        rule.onAllNodes(isDialog()).assertCountEquals(0)
        rule.onNodeWithContentDescription("Song position").assertIsDisplayed()
        // The same button puts the cover back.
        rule.onNodeWithContentDescription("Up next").performClick()
        settle()
        rule.onNodeWithText("1/3").assertDoesNotExist()
    }

    @Test fun `the player's menu closes when something is chosen`() {
        openPlayer()
        rule.onNodeWithContentDescription("More options").performClick()
        settle()
        rule.onNodeWithText("Song info").assertIsDisplayed().performClick()
        settle()
        rule.onNodeWithText("Go to album").assertDoesNotExist()
    }

    @Test fun `the order of songs is chosen from a menu`() {
        rule.onNodeWithText("Songs").performClick()
        settle()
        rule.onNodeWithText("Name").performClick()
        settle()
        rule.onAllNodes(isPopup()).assertCountEquals(1)
        rule.onNodeWithText("Recently added").performClick()
        settle()
        rule.onAllNodes(isPopup()).assertCountEquals(0)
        assertEquals(SongSort.DateAdded, sorted)
    }

    @Test fun `what is playing stays beside a search`() {
        rule.onNodeWithContentDescription("Search", substring = true).performClick()
        settle()
        rule.onNode(hasSetTextAction()).performTextInput("water")
        settle()
        rule.onNodeWithText("Still Water").assertIsDisplayed()
        // The one on the page itself is behind the search, which is a window of its own.
        rule.onNode(SemanticsMatcher("opens the player") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open player, Morning Light" } and hasAnyAncestor(isDialog())).assertIsDisplayed()
    }

    @Test fun `a song is added to the playlist you chose it for, even if the next one starts meanwhile`() {
        openPlayer()
        rule.onNodeWithContentDescription("Add to playlist").performClick()
        settle()
        playback = playback.copy(currentIndex = 1)
        settle()
        rule.onNode(hasText("Road trip") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        settle()
        val added = calls.single { it.startsWith("addPlaylistTracks:7:") }
        assertTrue(added, "[1]" in added && "[2]" !in added)
    }

    @Test fun `with buttons for it the player's menu leaves out what they do`() {
        openPlayer()
        rule.onNodeWithContentDescription("More options").performClick()
        settle()
        rule.onNodeWithText("Go to artist").assertIsDisplayed()
        rule.onNodeWithText("Add to playlist").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w844dp-h390dp-land") fun `where the player has no such buttons its menu has all of it`() {
        openPlayer()
        rule.onNodeWithContentDescription("More options").performClick()
        settle()
        rule.onNodeWithText("Add to playlist").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Play next").performScrollTo().assertIsDisplayed()
    }

    @Test fun `a playlist that comes back scrolled still has its menu`() {
        rule.onNodeWithText("Library").performClick()
        settle()
        rule.onNodeWithText("Road trip").performClick()
        settle()
        rule.onNodeWithContentDescription("More options").assertIsDisplayed()
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(30)
        settle()
        restoration.emulateSavedInstanceStateRestore()
        settle()
        rule.onNodeWithText("Song 30").assertIsDisplayed()
        rule.onNodeWithContentDescription("More options").performClick()
        settle()
        rule.onNodeWithText("Rename").assertIsDisplayed()
    }
}
