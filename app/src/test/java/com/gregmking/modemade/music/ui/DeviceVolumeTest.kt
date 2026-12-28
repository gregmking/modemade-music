package com.gregmking.modemade.music.ui

import android.app.Application
import android.media.AudioManager
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.ui.parity.MusicDeviceAudioControls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h914dp-420dpi")
class DeviceVolumeTest {
    @get:Rule val rule = createComposeRule()
    private val audio = ApplicationProvider.getApplicationContext<Application>().getSystemService(AudioManager::class.java)
    private val volume get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    private val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    private lateinit var scroll: ScrollState

    @Before fun quiet() = audio.setStreamVolume(AudioManager.STREAM_MUSIC, 2, 0)

    private fun slider(): SemanticsNodeInteraction {
        rule.setContent {
            scroll = rememberScrollState()
            ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) {
                Column(Modifier.height(300.dp).verticalScroll(scroll)) {
                    Spacer(Modifier.height(200.dp))
                    MusicDeviceAudioControls()
                    Spacer(Modifier.height(800.dp))
                }
            }
        }
        return rule.onNodeWithContentDescription("Media volume")
    }

    @Test fun scrollingThePlayerFromTheLoudEndNeverChangesTheVolume() {
        val slider = slider()
        slider.performTouchInput { down(Offset(width * 0.97f, center.y)) }
        rule.runOnIdle { assertEquals("touching down", 2, volume) }
        slider.performTouchInput { repeat(6) { moveBy(Offset(0f, -30f)) } }
        rule.runOnIdle { assertEquals("while scrolling", 2, volume) }
        slider.performTouchInput { up() }
        rule.runOnIdle {
            assertTrue("the page should have scrolled", scroll.value > 0)
            assertEquals("after scrolling", 2, volume)
        }
    }

    @Test fun draggingStillSetsTheVolumeAsItMoves() {
        val slider = slider()
        slider.performTouchInput {
            down(Offset(width * 0.2f, center.y))
            repeat(6) { moveBy(Offset(width * 0.1f, 0f)) }
        }
        rule.runOnIdle { assertTrue("live volume was $volume of $max", volume > max / 2) }
        slider.performTouchInput { up() }
        rule.runOnIdle { assertTrue(volume > max / 2) }
    }

    @Test fun accessibilityCanSetTheVolume() {
        slider().performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        rule.runOnIdle { assertEquals(max, volume) }
    }
}
