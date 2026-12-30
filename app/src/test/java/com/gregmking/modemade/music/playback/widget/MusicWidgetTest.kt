package com.gregmking.modemade.music.playback.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.SystemClock
import android.util.SizeF
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.ui.graphics.Color as Ink
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.design.api.WidgetCover
import com.gregmking.modemade.design.api.WidgetInk
import com.gregmking.modemade.design.api.WidgetLook
import com.gregmking.modemade.design.api.widgetLook
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.playback.PlayArgs
import com.gregmking.modemade.music.playback.PlayContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every size of the widgets, as a launcher would draw it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w412dp-h915dp-420dpi")
class MusicWidgetTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val density = context.resources.displayMetrics.density
    private val song = WidgetState("Morning Light", "Juniper Vale", "Northline", "cover", playing = true, liked = true, canLike = true,
        canPrevious = true, canNext = true, positionMs = 108_000, durationMs = 251_000, at = SystemClock.elapsedRealtime(), mediaId = "1")
    private val idle = WidgetState(null, null, artPath = null, playing = false, liked = false, canLike = false)
    private val buttons = listOf(R.id.music_widget_play_pause, R.id.music_widget_previous, R.id.music_widget_next, R.id.music_widget_like,
        R.id.music_widget_shuffle, R.id.music_widget_repeat)

    private fun look() = SelectedSkin.widgetLook(createBitmap(900, 900).apply { eraseColor(Color.rgb(30, 110, 130)) }, WidgetCover.Song, density)

    private fun RemoteViews.draw(width: Float, height: Float): View {
        val view = apply(ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault_DayNight), FrameLayout(context))
        val (w, h) = (width * density).toInt() to (height * density).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        return view
    }

    private fun draw(tier: WidgetTier, state: WidgetState, look: WidgetLook? = null, canShuffle: Boolean = true) =
        MusicWidget.bindLayout(context, tier, state, look, canShuffle).draw(tier.minWidthDp, tier.minHeightDp)

    private fun View.texts(): List<String> = when {
        visibility != View.VISIBLE -> emptyList()
        this is TextView -> listOf(text.toString())
        this is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).texts() }
        else -> emptyList()
    }

    @Test fun `every button can be pressed in the smallest of each size`() {
        for (tier in WidgetTier.entries) {
            val view = draw(tier, song, look())
            for (id in buttons) {
                val button = view.findViewById<View>(id)?.takeIf { it.visibility == View.VISIBLE } ?: continue
                val name = "${tier.name} ${context.resources.getResourceEntryName(id)}"
                assertTrue("$name ${button.width / density} x ${button.height / density}", button.width >= 48 * density - 1 && button.height >= 48 * density - 1)
                assertTrue("$name says what it does", !button.contentDescription.isNullOrBlank())
                val end = IntArray(2).also(button::getLocationInWindow)
                assertTrue("$name stays inside", end[0] >= 0 && end[0] + button.width <= view.width)
            }
        }
    }

    @Test fun `the song and who it's by can be read or heard in every size`() {
        for (tier in WidgetTier.entries) {
            val view = draw(tier, song, look())
            assertEquals(tier.name, "Morning Light, Juniper Vale", view.findViewById<View>(android.R.id.background).contentDescription)
            if (view.findViewById<View>(R.id.music_widget_title) != null) assertTrue(tier.name, view.texts().containsAll(listOf("Morning Light", "Juniper Vale")))
            assertEquals(tier.name, "Pause", view.findViewById<View>(R.id.music_widget_play_pause).contentDescription)
        }
    }

    @Test fun `with nothing playing Play shuffles, once there are songs to shuffle`() {
        for (tier in WidgetTier.entries) {
            val ready = draw(tier, idle)
            assertEquals(tier.name, "Shuffle all songs, Nothing playing", ready.findViewById<View>(android.R.id.background).contentDescription)
            assertEquals(tier.name, context.getString(R.string.shuffle_all), ready.findViewById<View>(R.id.music_widget_play_pause).contentDescription)
            val none = draw(tier, idle, canShuffle = false)
            assertFalse(tier.name, "Shuffle all songs" in none.findViewById<View>(android.R.id.background).contentDescription)
            assertEquals(tier.name, "Play", none.findViewById<View>(R.id.music_widget_play_pause).contentDescription)
        }
    }

    @Test fun `a song with no cover or length still shows`() {
        for (tier in WidgetTier.entries) {
            val view = draw(tier, song.copy(artist = null, artPath = null, durationMs = 0L))
            assertEquals(tier.name, "Morning Light", view.findViewById<View>(android.R.id.background).contentDescription)
            view.findViewById<View>(R.id.music_widget_progress)?.let { assertEquals(tier.name, View.GONE, it.visibility) }
        }
    }

    @Test fun `all sizes together stay well below what Android allows`() {
        val look = look()
        val views = RemoteViews(WidgetTier.entries.associate { SizeF(it.minWidthDp, it.minHeightDp) to MusicWidget.bindLayout(context, it, song, look, true) })
        val screen = context.resources.displayMetrics.let { it.widthPixels.toLong() * it.heightPixels * 4 }
        // Pictures given as icons count from Android 17 on, and each has a light and a dark one.
        val icons = WidgetTier.entries.sumOf { tier ->
            val progress = if (tier.progressDp > 0) (tier.progressDp * density).toLong() * (SelectedSkin.widgetProgressHeight * density).toLong() * 4 else 0L
            val ring = SelectedSkin.widgetRing((tier.ringDp * density).toInt().coerceAtLeast(1), density, 0f, WidgetInk(Ink.Black, Ink.Black, Ink.Black))
            2 * (progress + (ring?.byteCount ?: 0))
        }
        val used = (RemoteViews::class.java.getMethod("estimateMemoryUsage").invoke(views) as Number).toLong() + icons
        assertTrue("$used of ${screen * 3 / 2}", used < screen * 3 / 4)
    }

    @Test fun `an album's button plays that album from its start`() {
        val args = requireNotNull(MusicWidget.argsFor(Intent(MusicWidget.ACTION_PLAY_ALBUM).putExtra(MusicWidget.EXTRA_ALBUM, 7L)))
        assertEquals(PlayContext.Album(7), PlayArgs.context(args))
        assertNull(PlayArgs.start(args))
        assertFalse(PlayArgs.shuffle(args))
        assertNull(MusicWidget.argsFor(Intent(MusicWidget.ACTION_PLAY_ALBUM)))
        val all = requireNotNull(MusicWidget.argsFor(Intent(MusicWidget.ACTION_SHUFFLE_ALL)))
        assertEquals(PlayContext.AllSongs, PlayArgs.context(all))
        assertTrue(PlayArgs.shuffle(all))
    }

    @Test fun `Jump back in shows the albums there are`() {
        val albums = listOf(JumpBackWidget.Album(1, "Northline", null), JumpBackWidget.Album(2, "Low Country", null))
        val two = JumpBackWidget.layout(context, albums) { null }.draw(368f, 176f)
        assertEquals("Play Northline", two.findViewById<View>(R.id.jump_back_album_1).contentDescription)
        assertEquals(View.VISIBLE, two.findViewById<View>(R.id.jump_back_album_2).visibility)
        assertEquals(View.INVISIBLE, two.findViewById<View>(R.id.jump_back_album_3).visibility)
        assertFalse(context.getString(R.string.jump_back_empty) in two.texts())
        val none = JumpBackWidget.layout(context, emptyList()) { null }.draw(368f, 176f)
        assertTrue(context.getString(R.string.jump_back_empty) in none.texts())
    }

    @Test fun `nothing from the library stays on Jump back in once Music may not read it`() {
        val shadow = shadowOf(AppWidgetManager.getInstance(context))
        val id = shadow.createWidget(JumpBackWidget::class.java, R.layout.jump_back_widget)
        val albums = listOf(JumpBackWidget.Album(1, "Northline", null))
        shadowOf(context as Application).grantPermissions(android.Manifest.permission.READ_MEDIA_AUDIO)
        JumpBackWidget.updateAll(context, albums)
        assertTrue("Northline" in shadow.getViewFor(id).texts())
        shadowOf(context).denyPermissions(android.Manifest.permission.READ_MEDIA_AUDIO)
        JumpBackWidget.updateAll(context, albums)
        val said = shadow.getViewFor(id).texts()
        assertTrue("$said", "Northline" !in said && context.getString(R.string.jump_back_empty) in said)
    }
}
