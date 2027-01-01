package com.gregmking.modemade.music.playback.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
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
import com.gregmking.modemade.music.BuildConfig
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.playback.PlayArgs
import com.gregmking.modemade.music.playback.PlayContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import kotlin.math.pow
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

    @Test fun `three cells wide it's the strip without Next or the progress`() {
        fun shown(tier: WidgetTier, state: WidgetState, id: Int) = draw(tier, state, look()).findViewById<View>(id)?.visibility == View.VISIBLE
        for (tier in listOf(WidgetTier.Row, WidgetTier.LowRow)) for (state in listOf(song, idle)) for (id in listOf(R.id.music_widget_next, R.id.music_widget_progress))
            assertFalse("$tier", shown(tier, state, id))
        // Nothing's strip has neither, and says how far along it is around the cover. One UI's has buttons instead of the progress.
        assertEquals(BuildConfig.FLAVOR != "nothing", shown(WidgetTier.Strip, song, R.id.music_widget_next))
        assertEquals(BuildConfig.FLAVOR == "material", shown(WidgetTier.Strip, song, R.id.music_widget_progress))
    }

    @Test fun `with nothing playing Play shuffles, once there are songs to shuffle`() {
        for (tier in WidgetTier.entries) {
            val ready = draw(tier, idle)
            assertEquals(tier.name, "Shuffle all songs, Nothing playing", ready.findViewById<View>(android.R.id.background).contentDescription)
            assertEquals(tier.name, context.getString(R.string.shuffle_all), ready.findViewById<View>(R.id.music_widget_play_pause).contentDescription)
            val none = draw(tier, idle, canShuffle = false)
            assertFalse(tier.name, "Shuffle all songs" in none.findViewById<View>(android.R.id.background).contentDescription)
            assertEquals(tier.name, context.getString(R.string.music_widget_open), none.findViewById<View>(R.id.music_widget_play_pause).contentDescription)
        }
    }

    private fun View.placeIn(widget: View) = Rect(0, 0, width, height).also { (widget as ViewGroup).offsetDescendantRectToMyCoords(this, it) }

    /** Cells on Nothing's home screen, and some on a Pixel's. */
    private val sizes = listOf(138f, 215f, 293f, 370f).flatMap { w -> listOf(61f, 139f, 216f, 294f, 371f).map { w to it } } +
        listOf(130f to 56f, 176f to 110f, 176f to 224f, 270f to 102f, 368f to 72f, 368f to 110f, 368f to 176f, 368f to 224f, 368f to 340f)

    /** The one Android takes: of those that fit, the closest. */
    private fun tierAt(width: Float, height: Float) = WidgetTier.entries.filter { it.minWidthDp <= width + 1 && it.minHeightDp <= height + 1 }
        .minBy { (width - it.minWidthDp).pow(2) + (height - it.minHeightDp).pow(2) }

    private fun stretched(tier: WidgetTier) = sizes.filter { (width, height) -> tierAt(width, height) == tier } + (tier.minWidthDp to tier.minHeightDp)

    @Test fun `every size on a home screen gets a layout made for it`() {
        for ((width, height) in sizes) {
            val tier = tierAt(width, height)
            if (height > 130f) assertTrue("$width x $height is one row: $tier", tier.minHeightDp >= 130f)
            if (width > 205f) assertTrue("$width x $height has no title: $tier", tier.minWidthDp >= 190f)
        }
        // Each is there for a reason.
        for (tier in WidgetTier.entries) assertEquals(tier, tierAt(tier.minWidthDp, tier.minHeightDp))
    }

    @Test fun `a paused song keeps its time however late it's drawn`() {
        val views = MusicWidget.bindLayout(context, WidgetTier.Tall, song.copy(playing = false), look(), canShuffle = true)
        ShadowSystemClock.advanceBy(Duration.ofMinutes(3))
        assertTrue(views.draw(293f, 294f).findViewById<TextView>(R.id.music_widget_time)?.text.let { it == null || "$it" == "01:48" })
    }

    @Test fun `what a small size changes doesn't stay in the next`() {
        for ((layout, same) in WidgetTier.entries.groupBy { it.drawn }) assertEquals("$layout", 1, same.distinctBy { it.low || it.tight }.size)
    }

    private fun assertButtonsFit(about: String) {
        for (tier in WidgetTier.entries) for ((width, height) in stretched(tier)) for (look in listOf(look(), null)) {
            val view = MusicWidget.bindLayout(context, tier, song, look, canShuffle = true).draw(width, height)
            for (id in buttons) {
                val button = view.findViewById<View>(id)?.takeIf { it.visibility == View.VISIBLE } ?: continue
                val name = "$about ${tier.name} $width x $height ${context.resources.getResourceEntryName(id)}"
                val seen = button.placeIn(view)
                val whole = seen.width()
                assertTrue("$name is cut", (button.parent as View).height >= button.height || button.parent.parent === view)
                assertTrue("$name at $seen of ${view.width} x ${view.height}", seen.intersect(0, 0, view.width, view.height) && seen.width() == whole && seen.height() == button.height)
                assertTrue("$name shows ${seen.width() / density} x ${seen.height() / density}", seen.width() >= 48 * density - 1 && seen.height() >= 48 * density - 1)
            }
        }
    }

    @Test fun `buttons stay on the widget however it's stretched`() = assertButtonsFit("")
    @Test @Config(fontScale = 2f) fun `and with the largest text`() = assertButtonsFit("large")
    @Test @Config(qualifiers = "+ar-ldrtl") fun `and from right to left`() = assertButtonsFit("rtl")

    @Test @Config(qualifiers = "+ar-ldrtl") fun `Next stays right of Play when words run the other way`() {
        for (tier in WidgetTier.entries) {
            val view = draw(tier, song, look())
            val next = view.findViewById<View>(R.id.music_widget_next)?.takeIf { it.visibility == View.VISIBLE } ?: continue
            assertTrue(tier.name, next.placeIn(view).left >= view.findViewById<View>(R.id.music_widget_play_pause).placeIn(view).right)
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
        assertTrue("$used of ${screen * 3 / 2}", used < screen)
    }

    @Test fun `an album's button plays that album from its start`() {
        val args = requireNotNull(MusicWidget.argsFor(Intent(MusicWidget.ACTION_PLAY_ALBUM).putExtra(MusicWidget.EXTRA_ALBUM, 7L)))
        assertEquals(PlayContext.Album(7), PlayArgs.context(args))
        assertNull(PlayArgs.start(args))
        assertFalse(PlayArgs.shuffle(args))
        // Their numbers are hashes, so half of them are below zero.
        for (id in listOf(-1L, Long.MIN_VALUE, -7_233_914L))
            assertEquals(PlayContext.Album(id), PlayArgs.context(requireNotNull(MusicWidget.argsFor(shadowOf(MusicWidget.broadcastIntent(context, MusicWidget.ACTION_PLAY_ALBUM, 20, id)).savedIntent))))
        assertNull(MusicWidget.argsFor(Intent(MusicWidget.ACTION_PLAY_ALBUM)))
        val all = requireNotNull(MusicWidget.argsFor(Intent(MusicWidget.ACTION_SHUFFLE_ALL)))
        assertEquals(PlayContext.AllSongs, PlayArgs.context(all))
        assertTrue(PlayArgs.shuffle(all))
    }

    @Test fun `the song goes from the widget once Music may not read it, however it's drawn again`() {
        val shadow = shadowOf(AppWidgetManager.getInstance(context))
        val id = shadow.createWidget(MusicWidget::class.java, R.layout.music_widget_strip)
        fun shows(song: Boolean) {
            val end = System.nanoTime() + 5_000_000_000L
            while (("Morning Light" in shadow.getViewFor(id).findViewById<View>(android.R.id.background).let { "${it.contentDescription}" }) != song) {
                assertTrue("Still ${if (song) "no" else "the"} song", System.nanoTime() < end)
                Thread.sleep(10)
            }
        }
        shadowOf(context as Application).grantPermissions(android.Manifest.permission.READ_MEDIA_AUDIO)
        MusicWidget.updateAll(context, song.copy(artPath = null))
        shows(true)
        shadowOf(context).denyPermissions(android.Manifest.permission.READ_MEDIA_AUDIO)
        MusicWidget.refresh(context)
        shows(false)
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

    @Test @Config(fontScale = 2f) fun `in the largest text the covers keep their room`() {
        val albums = (1L..3L).map { JumpBackWidget.Album(it, "Northline", null) }
        val view = JumpBackWidget.layout(context, albums, heading = false) { null }.draw(293f, 139f)
        assertTrue(view.findViewById<View>(R.id.jump_back_placeholder_1).height >= 56 * density)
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
