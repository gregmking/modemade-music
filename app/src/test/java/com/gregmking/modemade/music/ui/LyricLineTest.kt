package com.gregmking.modemade.music.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.ui.pages.LyricPlace
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w412dp-h915dp-420dpi")
class LyricLineTest {
    @get:Rule val rule = createComposeRule()

    @Test fun `a line is as wide while it's sung as before and after`() {
        val words = "Wandering home, the long way round the mountain"
        var place by mutableStateOf(LyricPlace.Next)
        rule.setContent {
            ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) { PlatformLyricLine(words, "1:00", place, Modifier) }
        }
        fun width(): Float {
            val layout = mutableListOf<TextLayoutResult>()
            rule.onNodeWithText(words).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
            return layout.single().multiParagraph.intrinsics.maxIntrinsicWidth
        }
        val next = width()
        rule.runOnIdle { place = LyricPlace.Current }
        assertEquals(next, width(), 0f)
        rule.runOnIdle { place = LyricPlace.Past }
        assertEquals(next, width(), 0f)
    }
}
