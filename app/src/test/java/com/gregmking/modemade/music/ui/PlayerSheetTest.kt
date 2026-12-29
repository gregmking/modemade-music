package com.gregmking.modemade.music.ui

import android.app.Application
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.playback.PlaybackTrack
import com.gregmking.modemade.music.presentation.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h891dp-mdpi")
class PlayerSheetTest {
    @get:Rule val rule = createComposeRule()

    private var open by mutableStateOf(true)
    private var preview = true
    private var backs = 0
    private lateinit var dispatcher: OnBackPressedDispatcher

    private fun show(tall: Boolean = false) = rule.setContent {
        dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
        AppPlayerSheet(open, onClose = { open = false }, onBack = { backs++; if (preview) open = false },
            previewBack = preview, onCovers = {}) { modifier ->
            Box(modifier.fillMaxSize().testTag("sheet")) {
                if (tall) Column(Modifier.fillMaxSize().testTag("page").verticalScroll(rememberScrollState())) {
                    Box(Modifier.fillMaxWidth().height(2000.dp))
                }
            }
        }
    }

    /** Drags by [fraction] of the sheet, then holds still, so letting go isn't a flick. */
    private fun drag(fraction: Float) = rule.onNodeWithTag("sheet").performTouchInput {
        down(center)
        repeat(20) { moveBy(Offset(0f, height * fraction / 20), delayMillis = 40) }
        repeat(5) { moveBy(Offset.Zero, delayMillis = 40) }
        up()
    }

    private fun top() = rule.onNodeWithTag("sheet").getUnclippedBoundsInRoot().top
    private fun event(progress: Float) = BackEventCompat(0f, 0f, progress, BackEventCompat.EDGE_LEFT)

    @Test fun aLongPullClosesIt() {
        show()
        drag(.4f)
        rule.waitForIdle()
        assertFalse(open)
        rule.onNodeWithTag("sheet").assertDoesNotExist()
    }

    @Test fun aShortPullSettlesBack() {
        show()
        drag(.1f)
        rule.waitForIdle()
        assertTrue(open)
        assertEquals(0.dp, top())
    }

    @Test fun aQuickFlickClosesIt() {
        show()
        rule.onNodeWithTag("sheet").performTouchInput {
            down(center)
            repeat(4) { moveBy(Offset(0f, height * .03f), delayMillis = 10) }
            up()
        }
        rule.waitForIdle()
        assertFalse(open)
    }

    @Test fun aTallPlayerScrollsFirstThenPullsDown() {
        show(tall = true)
        drag(-.3f)
        rule.waitForIdle()
        val scroll = rule.onNodeWithTag("page").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(scroll.value() > 100f)
        assertEquals(0.dp, top())
        rule.onNodeWithTag("page").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -5000f) }
        rule.waitForIdle()
        assertEquals(0f, scroll.value(), 0f)
        drag(.4f)
        rule.waitForIdle()
        assertFalse(open)
    }

    @Test fun aCancelledBackGesturePutsItBack() {
        show()
        rule.runOnIdle {
            dispatcher.dispatchOnBackStarted(event(0f))
            dispatcher.dispatchOnBackProgressed(event(.8f))
        }
        rule.waitForIdle()
        assertTrue(top() > 0.dp)
        rule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        rule.waitForIdle()
        assertTrue(open)
        assertEquals(0, backs)
        assertEquals(0.dp, top())
    }

    @Test fun backClosesWhatsInsideWithoutMovingTheSheet() {
        preview = false
        show()
        rule.runOnIdle {
            dispatcher.dispatchOnBackStarted(event(0f))
            dispatcher.dispatchOnBackProgressed(event(.8f))
        }
        rule.waitForIdle()
        assertEquals(0.dp, top())
        rule.runOnIdle { dispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(1, backs)
        assertTrue(open)
    }

    @Test fun theLibraryKeepsItsPlaceUnderThePlayer() {
        val albums = (1L..60L).map { MusicAlbumUi(it, "Album $it", "Artist", 1L, 1, 60000L, null, null) }
        val playback = PlaybackState(connected = true,
            queue = listOf(PlaybackTrack(1L, "content://test/1", "Playing", "Artist", "Record", 60000L)),
            currentIndex = 0, playOrder = listOf(0), durationMs = 60000L, positionMs = 0L)
        rule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) {
                MusicScreen(MusicLibraryUiState(permissionGranted = true, onboarded = true, loading = false,
                    foldersLoaded = true, albums = albums,
                    tracks = albums.map { MusicTrackUi(it.id, it.title, "Artist", it.title, it.id, 1L, 60000L, "content://test/${it.id}", null, null, 1, 1) }), playback, MusicRenderTest.FakeMusicActions(), {}, {})
            }
        }
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(40)
        rule.onNode(hasTitle("Album 1")).assertDoesNotExist()
        rule.onNode(hasTitle("Album 41")).assertIsDisplayed()
        rule.onNodeWithClickLabel("Open Now Playing for Playing").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Close Now Playing").assertIsDisplayed()
        // Only the player is there for TalkBack.
        rule.onNode(hasTitle("Album 41")).assertDoesNotExist()
        rule.runOnIdle { dispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Close Now Playing").assertDoesNotExist()
        rule.onNode(hasTitle("Album 41")).assertIsDisplayed()
    }
}
