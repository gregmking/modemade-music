package com.gregmking.modemade.music.ui

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.playback.PlaybackTrack
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.ui.parity.MusicParityActions
import com.gregmking.modemade.music.ui.parity.MusicParityQueuePanel
import com.gregmking.modemade.music.ui.parity.savableQueueIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h914dp-420dpi")
class QueuePanelTest {
    @get:Rule val rule = createComposeRule()

    private val calls = mutableListOf<Pair<String, List<Any?>>>()
    private inline fun <reified T> recording(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "Recording"
                else -> { calls.add(method.name to args.orEmpty().toList()); null }
            }
        } as T

    private fun track(id: Long, external: Boolean = false) =
        PlaybackTrack(id = id, uri = null, title = "Song $id", artist = "Artist", album = "Album", durationMs = 60_000, isExternal = external)

    /** Shuffled, with song 1 in it twice. */
    private val playback = PlaybackState(
        connected = true, queue = listOf(track(1), track(2), track(3), track(1)), playOrder = listOf(2, 0, 3, 1), currentIndex = 0,
    )

    @Test fun savingKeepsPlayOrderAndRepeatsAndLeavesOutOpenedFiles() {
        assertEquals(listOf(3L, 1L, 1L, 2L), savableQueueIds(playback))
        assertEquals(emptyList<Long>(), savableQueueIds(PlaybackState(queue = listOf(track(-5, external = true)), playOrder = listOf(0), currentIndex = 0)))
    }

    @Test fun theQueueIsSavedAsItWasWhenAsked() {
        var state by mutableStateOf(playback)
        var closed = false
        rule.setContent {
            ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) {
                if (!closed) MusicParityQueuePanel(state, MusicLibraryUiState(), recording<MusicActions>(), recording<MusicParityActions>(), {}) { closed = true }
            }
        }
        rule.onNodeWithText("Save as playlist").performClick()
        rule.runOnIdle { state = playback.copy(queueRevision = 1, queue = listOf(track(9)), playOrder = listOf(0)) }
        rule.onNode(hasSetTextAction()).performTextInput("Evening")
        rule.onNodeWithText("Save").performClick()
        rule.runOnIdle {
            val saved = calls.single { it.first == "createPlaylist" }.second
            assertEquals("Evening", saved[0])
            assertEquals(listOf(3L, 1L, 1L, 2L), saved[1])
            assertTrue(closed)
        }
    }

    @Test fun moveButtonsKeepTheirLabelsAndEnds() {
        rule.setContent {
            ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) {
                MusicParityQueuePanel(playback, MusicLibraryUiState(), recording<MusicActions>(), recording<MusicParityActions>(), {}) {}
            }
        }
        // Song 1 again, then song 2, come after the current one.
        rule.onAllNodesWithContentDescription("Move earlier")[0].assertIsNotEnabled()
        rule.onAllNodesWithContentDescription("Move later")[0].assertIsEnabled().performClick()
        rule.runOnIdle { assertEquals(listOf<Any?>(2, 3, 1L), calls.single { it.first == "moveQueue" }.second.take(3)) }
    }

    /** Shuffled, so each song keeps its key as it moves: 0 plays, then 1, 2, 3 and so on. */
    private val long = PlaybackState(connected = true, queue = List(40) { track(it.toLong()) }, playOrder = List(40) { it }, currentIndex = 0)
    private fun moved(from: Int, to: Int) = long.playOrder.toMutableList().apply { add(to, removeAt(from)) }

    private fun holdsPlace(panel: @Composable (PlaybackState) -> Unit) {
        var state by mutableStateOf(long)
        rule.setContent { ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) { panel(state) } }
        rule.onNodeWithText("Song 1").assertIsDisplayed()
        // The service reports a move as a new order, with new revisions.
        rule.runOnIdle { state = long.copy(playOrder = moved(1, 2), queueRevision = 1, interactionRevision = 1) }
        rule.onNodeWithText("Song 2").assertIsDisplayed()
        rule.onNodeWithText("Song 1").assertIsDisplayed()
        rule.runOnIdle { state = long.copy(playOrder = moved(1, 39), queueRevision = 2, interactionRevision = 2) }
        rule.onNodeWithText("Song 2").assertIsDisplayed()
    }

    @Test fun movingTheTopSongLaterHoldsTheListsPlace() = holdsPlace {
        MusicParityQueuePanel(it, MusicLibraryUiState(), recording<MusicActions>(), recording<MusicParityActions>(), {}) {}
    }

    @Test fun theBasicQueueHoldsItsPlaceToo() = holdsPlace { MusicQueuePanel(it, MusicLibraryUiState(), recording<MusicActions>()) {} }

    @Test fun draggingTheHandleMovesTheSong() {
        rule.setContent {
            ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) {
                MusicParityQueuePanel(long, MusicLibraryUiState(), recording<MusicActions>(), recording<MusicParityActions>(), {}) {}
            }
        }
        // The handle has no label of its own. It sits just before the first arrow.
        val arrows = rule.onAllNodesWithContentDescription("Move earlier")
        val first = arrows[0].fetchSemanticsNode().boundsInRoot
        val rowHeight = arrows[1].fetchSemanticsNode().boundsInRoot.top - first.top
        val handle = Offset(first.left - first.width / 2, first.center.y)
        // Frames pass between touches, as they do under a finger, so the row redraws mid-drag.
        fun touch(block: TouchInjectionScope.() -> Unit) {
            rule.onAllNodes(isRoot()).onLast().performTouchInput(block)
            rule.waitForIdle()
        }
        touch { down(handle) }
        repeat(20) { touch { moveBy(Offset(0f, rowHeight * 1.2f / 20)) } }
        touch { up() }
        rule.runOnIdle {
            // Song 1, second in the order, lands one place later, where song 2 was.
            assertEquals(listOf<Any?>(1, 2, 1L), calls.single { it.first == "moveQueue" }.second.take(3))
        }
    }
}
