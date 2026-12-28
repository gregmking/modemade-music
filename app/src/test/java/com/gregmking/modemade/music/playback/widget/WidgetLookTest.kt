// Adapted from Refrain (MIT), v1.9.3 commit 711d7d3b56832b8f6f97a116242ef65b163a1960.
// Source: test/playback/widget/WidgetLookTest.kt
package com.gregmking.modemade.music.playback.widget

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class WidgetLookTest {

    @Test
    fun `blurPixels smooths sharp color boundaries while keeping uniform images unchanged`() {
        val size = 16
        val uniform = IntArray(size * size) { 0xFF336699.toInt() }
        val blurredUniform = WidgetLooks.blurPixels(uniform, size, radius = 2, passes = 3)
        assertTrue(blurredUniform.all { it == 0xFF336699.toInt() })

        // Split left half black, right half white -> center column should blend toward grey.
        val split = IntArray(size * size) { i -> if (i % size < size / 2) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val blurredSplit = WidgetLooks.blurPixels(split, size, radius = 3, passes = 3)
        val centerRed = (blurredSplit[(size / 2) * size + (size / 2)] shr 16) and 0xFF
        assertTrue("Expected blended center pixel, got red=$centerRed", centerRed in 90..190)
    }

    @Test
    fun `paletteFromSchemes preserves strong readable contrast for play button and square overlay`() {
        val seed = 0xFFD96B38.toInt() // warm orange cover
        for (dark in listOf(true, false)) {
            val palette = WidgetLooks.widgetPalette(seed, dark)

            val playContrast = ArtColor.contrast(Color(palette.playBg), Color(palette.playFg))
            assertTrue("Play button contrast too low in dark=$dark: $playContrast", playContrast >= 4.5f)

            val squarePlayContrast = ArtColor.contrast(Color(palette.squarePlayBg), Color(palette.squarePlayFg))
            assertTrue("Square play button contrast too low: $squarePlayContrast", squarePlayContrast >= 4.5f)
        }
    }
}
