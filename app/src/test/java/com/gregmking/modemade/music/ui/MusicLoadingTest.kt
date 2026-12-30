package com.gregmking.modemade.music.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.gregmking.modemade.music.BuildConfig
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicAlbumUi
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicScanUi
import com.gregmking.modemade.music.presentation.MusicTrackUi
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** What the app shows while it reads the music on the phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h914dp-notnight-420dpi")
class MusicLoadingTest {
    @get:Rule val rule = createComposeRule()
    private val scan = MutableStateFlow<MusicScanUi>(MusicScanUi.Idle)
    private var library by mutableStateOf(MusicLibraryUiState())

    private val ready = MusicLibraryUiState(permissionGranted = true, onboarded = true, loading = false, foldersLoaded = true,
        tracks = listOf(MusicTrackUi(1L, "Morning Light", "Juniper Vale", "Northline", 10L, 20L, 252000L, "content://test/1", null, null, 1, 1)),
        albums = List(6) { MusicAlbumUi(10L + it, "Northline $it", "Juniper Vale", 20L, 2, 504000L, null, null) })

    private fun show(first: MusicLibraryUiState) {
        rule.mainClock.autoAdvance = false
        library = first
        rule.setContent {
            MusicTestTheme { CompositionLocalProvider(LocalMusicScan provides scan) {
                MusicScreen(library, PlaybackState(connected = true), MusicRenderTest.FakeMusicActions(), {}, {})
            } }
        }
        settle()
    }

    private fun settle(ms: Long = 700) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(ms); rule.waitForIdle() }

    @Test fun theFirstImportFillsThePictureInTheMiddleOfThePage() {
        show(MusicLibraryUiState(permissionGranted = true, loading = false, setupStarted = true, scanning = true))
        rule.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.ui_music_loading)).assertIsDisplayed()
        scan.value = MusicScanUi.Tags(1240, 2000)
        settle()
        rule.onNodeWithText("Reading your songs").assertIsDisplayed()
        rule.onNodeWithText("1,240 of 2,000 songs").assertIsDisplayed()
        val picture = rule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.62f, 0f..1f))).fetchSemanticsNode().boundsInRoot
        val count = rule.onNodeWithText("1,240 of 2,000 songs").fetchSemanticsNode().boundsInRoot
        val page = rule.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(page.center.x, picture.center.x, 2f)
        assertEquals(page.center.y, (picture.top + count.bottom) / 2, page.height * 0.06f)
        capture("loading-import")
        // All read, but not in the library yet: a count that stands still says nothing.
        scan.value = MusicScanUi.Tags(2000, 2000)
        settle()
        rule.onNodeWithText("Setting up your library").assertIsDisplayed()
        library = ready.copy(scanning = true)
        scan.value = MusicScanUi.Artwork(3, 100)
        settle(); settle()
        rule.onNodeWithText("Setting up your library").assertDoesNotExist()
        rule.onNode(hasTitle("Northline 0")).assertIsDisplayed()
    }

    @Test fun coversTakeThePlaceOfTheCountAndNothingMoves() {
        show(ready)
        val before = rule.onNode(hasTitle("Northline 0")).fetchSemanticsNode().boundsInRoot
        rule.onNodeWithText("6 albums").assertIsDisplayed()
        library = ready.copy(scanning = true)
        scan.value = MusicScanUi.Artwork(62, 100)
        settle()
        rule.onNodeWithText("Adding covers · 62 of 100").assertIsDisplayed()
        rule.onNodeWithText("6 albums").assertDoesNotExist()
        assertEquals(before, rule.onNode(hasTitle("Northline 0")).fetchSemanticsNode().boundsInRoot)
        capture("loading-covers")
        library = ready
        scan.value = MusicScanUi.Idle
        settle()
        rule.onNodeWithText("6 albums").assertIsDisplayed()
        assertEquals(before, rule.onNode(hasTitle("Northline 0")).fetchSemanticsNode().boundsInRoot)
    }

    @Test fun aScanOverInAMomentIsNotMentioned() {
        show(ready)
        scan.value = MusicScanUi.Tags(0, 1)
        settle(150)
        scan.value = MusicScanUi.Idle
        settle(100)
        rule.onNodeWithText("Reading song info", substring = true).assertDoesNotExist()
        settle()
        rule.onNodeWithText("Reading song info", substring = true).assertDoesNotExist()
    }

    private fun capture(name: String) {
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val output = File("build/music-renders/${BuildConfig.FLAVOR}/$name.png")
        output.parentFile?.mkdirs()
        output.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
